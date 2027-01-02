using Microsoft.EntityFrameworkCore;
using Planner.SyncServer.Data;
using static Planner.SyncServer.Auth.DeviceService;

namespace Planner.SyncServer.Auth;

public sealed class PairingService(PlannerDb db, PublicServerOptions options)
{
    public async Task<IResult> StartAsync(DeviceIdentity caller, StartPairing request)
    {
        if (request.Mode is not ("qr" or "manual")) return Invalid("페어링 방식을 선택해 주세요.");
        await using var transaction = await db.LockSpaceAsync(caller.SpaceId);
        if (!await IsPrimary(caller)) return Forbidden();
        var now = DateTimeOffset.UtcNow;
        if (await db.PairingSessions.CountAsync(x => x.SpaceId == caller.SpaceId && x.ExpiresAt > now) >= 20)
            return Results.StatusCode(429);
        var manual = request.Mode == "manual";
        var code = Secrets.New("pln_pair_", 24);
        string? locator = null;
        if (manual)
        {
            await db.PairingSessions.Where(x => x.ManualLocatorHash != null &&
                (x.ExpiresAt <= now || x.Status == "completed" || x.Status == "cancelled"))
                .ExecuteUpdateAsync(setters => setters.SetProperty(x => x.ManualLocatorHash, (string?)null));
            do
            {
                code = Secrets.NewManualCode();
                locator = ManualLocator(code);
            } while (await db.PairingSessions.AnyAsync(x => x.ManualLocatorHash == locator));
        }
        var session = new PairingSession
        {
            SpaceId = caller.SpaceId, CreatedByDeviceId = caller.DeviceId, Mode = request.Mode,
            ManualLocatorHash = locator,
            CodeHash = manual ? Secrets.ManualHash(code, options.Pepper) : Secrets.Hash(code),
            ExpiresAt = now.AddMinutes(manual ? 3 : 5)
        };
        db.PairingSessions.Add(session);
        await db.SaveChangesAsync();
        await transaction.CommitAsync();
        return Results.Ok(new
        {
            pairingId = session.Id,
            qrPayload = manual ? null : $"planner-pair://v1?server={Uri.EscapeDataString(options.PublicOrigin)}&code={code}",
            manualCode = manual ? code.Insert(4, "-") : null, session.ExpiresAt
        });
    }

    public async Task<IResult> ClaimAsync(ClaimPairing request)
    {
        if (request.Code?.Trim().Length is not (> 0 and <= 80)) return Results.NotFound();
        var code = request.Code.Trim();
        var manual = !code.StartsWith("pln_pair_", StringComparison.Ordinal);
        var normalized = code.Replace("-", "").ToUpperInvariant();
        if (manual && (normalized.Length != 8 || normalized.Any(c => !Secrets.ManualAlphabet.Contains(c))))
            return Results.NotFound();

        var hash = manual ? Secrets.ManualHash(normalized, options.Pepper) : Secrets.Hash(code);
        var locator = manual ? ManualLocator(normalized) : null;
        var match = await db.PairingSessions.AsNoTracking()
            .Where(x => manual ? x.ManualLocatorHash == locator && x.Mode == "manual" : x.CodeHash == hash)
            .Select(x => new { x.Id, x.SpaceId }).SingleOrDefaultAsync();
        if (match is null) return Results.NotFound();
        await using var transaction = await db.LockSpaceAsync(match.SpaceId);
        var session = await db.PairingSessions.SingleOrDefaultAsync(x => x.Id == match.Id);
        if (session is null || !await IssuerStillPrimary(session)) return Results.NotFound();
        if (session.ExpiresAt <= DateTimeOffset.UtcNow) return Results.NotFound();
        if (session.CodeHash != hash || session.Status != "pending" || !ValidDevice(request.DeviceName, request.Platform))
        {
            if (manual && session.CodeHash != hash && session.Status is ("pending" or "awaiting_approval"))
            {
                session.FailedAttempts++;
                if (session.FailedAttempts >= 3) { session.Status = "cancelled"; session.ManualLocatorHash = null; }
                await db.SaveChangesAsync();
                await transaction.CommitAsync();
            }
            return Results.NotFound();
        }
        if (!manual)
        {
            var credentials = IssueDevice(db, session.SpaceId, request.DeviceName!, request.Platform!, "secondary");
            session.Status = "completed";
            session.UsedAt = DateTimeOffset.UtcNow;
            await db.SaveChangesAsync();
            await transaction.CommitAsync();
            return Results.Ok(credentials);
        }

        var claimToken = Secrets.New("pln_claim_");
        session.Status = "awaiting_approval";
        session.ClaimHash = Secrets.Hash(claimToken);
        session.PendingDeviceName = request.DeviceName!.Trim();
        session.PendingPlatform = request.Platform;
        await db.SaveChangesAsync();
        await transaction.CommitAsync();
        return Results.Ok(new { session.Status, claimToken, session.ExpiresAt });
    }

    public async Task<IResult> PollAsync(PollPairing request)
    {
        if (request.ClaimToken?.Length != 53) return Results.NotFound();
        var hash = Secrets.Hash(request.ClaimToken);
        var match = await db.PairingSessions.AsNoTracking().Where(x => x.ClaimHash == hash)
            .Select(x => new { x.Id, x.SpaceId }).SingleOrDefaultAsync();
        if (match is null) return Results.NotFound();
        await using var transaction = await db.LockSpaceAsync(match.SpaceId);
        var session = await db.PairingSessions.SingleOrDefaultAsync(x => x.Id == match.Id);
        if (session is null || session.ExpiresAt <= DateTimeOffset.UtcNow || !await IssuerStillPrimary(session))
            return Results.NotFound();
        if (session.Status == "awaiting_approval") return Results.Ok(new { session.Status });
        if (session.Status != "approved") return Results.NotFound();
        var credentials = IssueDevice(db, session.SpaceId, session.PendingDeviceName!, session.PendingPlatform!, "secondary");
        session.Status = "completed";
        session.UsedAt = DateTimeOffset.UtcNow;
        session.ClaimHash = null;
        session.ManualLocatorHash = null;
        await db.SaveChangesAsync();
        await transaction.CommitAsync();
        return Results.Ok(credentials);
    }

    public async Task<IResult> GetAsync(DeviceIdentity caller, Guid id)
    {
        var session = await db.PairingSessions.AsNoTracking().SingleOrDefaultAsync(x => x.SpaceId == caller.SpaceId && x.Id == id);
        if (session is null) return Results.NotFound();
        var status = session.ExpiresAt <= DateTimeOffset.UtcNow &&
            session.Status is "pending" or "awaiting_approval" or "approved" ? "expired" : session.Status;
        return Results.Ok(new { pairingId = session.Id, status, session.PendingDeviceName, session.PendingPlatform, session.ExpiresAt });
    }

    public async Task<IResult> ChangeAsync(DeviceIdentity caller, Guid id, bool approve)
    {
        await using var transaction = await db.LockSpaceAsync(caller.SpaceId);
        if (!await IsPrimary(caller)) return Forbidden();
        var session = await db.PairingSessions.SingleOrDefaultAsync(x => x.SpaceId == caller.SpaceId && x.Id == id);
        if (session is null || session.ExpiresAt <= DateTimeOffset.UtcNow) return Results.NotFound();
        if (approve ? session.Status != "awaiting_approval" : session.Status is not ("pending" or "awaiting_approval" or "approved"))
            return Results.Conflict();
        session.Status = approve ? "approved" : "cancelled";
        if (!approve) session.ManualLocatorHash = null;
        await db.SaveChangesAsync();
        await transaction.CommitAsync();
        return approve ? Results.Ok(new { session.Status }) : Results.NoContent();
    }

    // The prefix identifies a session so bad suffix guesses can consume its attempt budget.
    private string ManualLocator(string code) => Secrets.ManualHash("locator:" + code[..4], options.Pepper);

    private Task<bool> IsPrimary(DeviceIdentity caller) => db.Devices.AnyAsync(x =>
        x.Id == caller.DeviceId && x.SpaceId == caller.SpaceId && x.Role == "primary" && x.RevokedAt == null);

    private Task<bool> IssuerStillPrimary(PairingSession session) =>
        (from device in db.Devices
         join space in db.Spaces on device.SpaceId equals space.Id
         where space.Id == session.SpaceId && space.Status == "active" && device.Id == session.CreatedByDeviceId &&
             device.Role == "primary" && device.RevokedAt == null
         select device).AnyAsync();
}
