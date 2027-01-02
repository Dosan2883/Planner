using Microsoft.EntityFrameworkCore;
using Planner.SyncServer.Data;

namespace Planner.SyncServer.Auth;

public sealed record RegisterSpace(string? DeviceName, string? Platform, string? ServerInviteCode);
public sealed record RecoverSpace(string? RecoveryKey, string? DeviceName, string? Platform, bool RevokeOldPrimary = true);
public sealed record StartPairing(string? Mode);
public sealed record ClaimPairing(string? Code, string? DeviceName, string? Platform);
public sealed record PollPairing(string? ClaimToken);
public sealed record DeviceCredentials(Guid SpaceId, Guid DeviceId, string DeviceName, string Role,
    string DeviceToken, string? RecoveryKey = null);

public sealed class DeviceService(PlannerDb db, IConfiguration config)
{
    public static bool ValidDevice(string? name, string? platform) =>
        name?.Trim().Length is > 0 and <= 100 && platform is "electron" or "android" or "wpf";

    public static DeviceCredentials IssueDevice(PlannerDb db, Guid spaceId, string name, string platform,
        string role, string? recoveryKey = null)
    {
        var token = Secrets.New("pln_dev_");
        var device = new Device
        {
            SpaceId = spaceId, Name = name.Trim(), Platform = platform, Role = role, TokenHash = Secrets.Hash(token)
        };
        db.Devices.Add(device);
        return new DeviceCredentials(spaceId, device.Id, device.Name, device.Role, token, recoveryKey);
    }

    public async Task<IResult> RegisterAsync(RegisterSpace request)
    {
        if (!ValidDevice(request.DeviceName, request.Platform)) return Invalid("기기 이름과 플랫폼을 확인해 주세요.");
        await using var transaction = await db.Database.BeginTransactionAsync();
        if (!string.Equals(config["PLANNER_SPACE_CREATE_MODE"], "open", StringComparison.Ordinal))
        {
            if (request.ServerInviteCode?.Length is not (> 0 and <= 256)) return Forbidden();
            var hash = Secrets.Hash(request.ServerInviteCode);
            var now = DateTimeOffset.UtcNow;
            var used = await db.ServerInvites
                .Where(x => x.CodeHash == hash && x.RevokedAt == null && x.ExpiresAt > now && x.UsedCount < x.MaxUses)
                .ExecuteUpdateAsync(set => set.SetProperty(x => x.UsedCount, x => x.UsedCount + 1));
            if (used == 0) return Forbidden();
        }
        var recovery = Secrets.New("pln_rec_");
        var space = new Space { RecoveryKeyHash = Secrets.Hash(recovery) };
        db.Spaces.Add(space);
        var credentials = IssueDevice(db, space.Id, request.DeviceName!, request.Platform!, "primary", recovery);
        await db.SaveChangesAsync();
        await transaction.CommitAsync();
        return Results.Json(credentials, statusCode: StatusCodes.Status201Created);
    }

    public async Task<IResult> RecoverAsync(RecoverSpace request)
    {
        if (!ValidDevice(request.DeviceName, request.Platform) || request.RecoveryKey?.Length != 51)
            return Invalid("복구 키와 기기 정보를 확인해 주세요.");
        var hash = Secrets.Hash(request.RecoveryKey);
        var spaceId = await db.Spaces.Where(x => x.RecoveryKeyHash == hash && x.Status == "active")
            .Select(x => x.Id).SingleOrDefaultAsync();
        if (spaceId == Guid.Empty) return Forbidden();
        await using var transaction = await db.LockSpaceAsync(spaceId);
        var space = await db.Spaces.SingleOrDefaultAsync(x => x.Id == spaceId && x.RecoveryKeyHash == hash && x.Status == "active");
        if (space is null) return Forbidden();
        var old = await db.Devices.SingleOrDefaultAsync(x => x.SpaceId == spaceId && x.Role == "primary" && x.RevokedAt == null);
        if (old is not null)
        {
            old.Role = "secondary";
            if (request.RevokeOldPrimary) old.RevokedAt = DateTimeOffset.UtcNow;
        }
        var recovery = Secrets.New("pln_rec_");
        space.RecoveryKeyHash = Secrets.Hash(recovery);
        await CancelPairingsAsync(spaceId);
        await db.SaveChangesAsync();
        var credentials = IssueDevice(db, spaceId, request.DeviceName!, request.Platform!, "primary", recovery);
        await db.SaveChangesAsync();
        await transaction.CommitAsync();
        return Results.Ok(credentials);
    }

    public async Task<IResult> ListAsync(DeviceIdentity identity) => Results.Ok(await db.Devices.AsNoTracking()
        .Where(x => x.SpaceId == identity.SpaceId && x.RevokedAt == null)
        .OrderBy(x => x.Role).ThenBy(x => x.CreatedAt)
        .Select(x => new { deviceId = x.Id, deviceName = x.Name, x.Platform, x.Role, x.CreatedAt, x.LastSeenAt })
        .ToListAsync());

    public async Task<IResult> RevokeAsync(DeviceIdentity identity, Guid id)
    {
        await using var transaction = await db.LockSpaceAsync(identity.SpaceId);
        var caller = await ActiveDevice(identity.SpaceId, identity.DeviceId);
        if (caller is null) return Results.Unauthorized();
        if (caller.Role != "primary" && id != caller.Id) return Forbidden();
        var target = await ActiveDevice(identity.SpaceId, id);
        if (target is null) return Results.NotFound();
        if (target.Role == "primary") return Forbidden();
        target.RevokedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync();
        await transaction.CommitAsync();
        return Results.NoContent();
    }

    public async Task<IResult> PromoteAsync(DeviceIdentity identity, Guid id)
    {
        await using var transaction = await db.LockSpaceAsync(identity.SpaceId);
        var caller = await ActiveDevice(identity.SpaceId, identity.DeviceId);
        if (caller?.Role != "primary") return Forbidden();
        var target = await ActiveDevice(identity.SpaceId, id);
        if (target is null) return Results.NotFound();
        if (target.Role != "secondary") return Invalid("활성 보조 기기를 선택해 주세요.");
        caller.Role = "secondary";
        await CancelPairingsAsync(identity.SpaceId);
        await db.SaveChangesAsync();
        target.Role = "primary";
        await db.SaveChangesAsync();
        await transaction.CommitAsync();
        return Results.Ok(new { deviceId = target.Id, target.Role });
    }

    private Task<Device?> ActiveDevice(Guid spaceId, Guid id) =>
        db.Devices.SingleOrDefaultAsync(x => x.SpaceId == spaceId && x.Id == id && x.RevokedAt == null);

    private Task<int> CancelPairingsAsync(Guid spaceId) =>
        db.PairingSessions.Where(x => x.SpaceId == spaceId &&
                (x.Status == "pending" || x.Status == "awaiting_approval" || x.Status == "approved"))
            .ExecuteUpdateAsync(set => set.SetProperty(x => x.Status, "cancelled")
                .SetProperty(x => x.ManualLocatorHash, (string?)null));

    internal static IResult Invalid(string message) => Results.BadRequest(new { message });
    internal static IResult Forbidden() => Results.StatusCode(StatusCodes.Status403Forbidden);
}
