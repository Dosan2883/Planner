using System.Security.Cryptography;
using System.Text;
using Microsoft.AspNetCore.WebUtilities;
using Microsoft.EntityFrameworkCore;
using Planner.SyncServer.Data;

namespace Planner.SyncServer.Auth;

public sealed record DeviceIdentity(Guid SpaceId, Guid DeviceId, string Role)
{
    private static readonly object ContextKey = new();

    public static DeviceIdentity? From(HttpContext context) => context.Items[ContextKey] as DeviceIdentity;
    public static Guid Space(HttpContext context) => From(context)?.SpaceId ?? Guid.Empty;

    public async Task RequireActiveAsync(PlannerDb db)
    {
        if (!await (from device in db.Devices
                    join space in db.Spaces on device.SpaceId equals space.Id
                    where device.Id == DeviceId && device.SpaceId == SpaceId &&
                          device.RevokedAt == null && space.Status == "active"
                    select device).AnyAsync())
            throw new UnauthorizedDeviceException();
    }

    public static async Task AuthenticateAsync(HttpContext context, Func<Task> next)
    {
        if (context.GetEndpoint()?.Metadata.GetMetadata<DeviceAccess>() is not { } access)
        {
            await next();
            return;
        }

        var header = context.Request.Headers.Authorization.ToString();
        var token = header.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase) ? header[7..] : "";
        Device? device = null;
        if (token.Length == 51 && token.StartsWith("pln_dev_", StringComparison.Ordinal))
        {
            var db = context.RequestServices.GetRequiredService<PlannerDb>();
            var hash = Secrets.Hash(token);
            device = await (from item in db.Devices.AsNoTracking()
                            join space in db.Spaces on item.SpaceId equals space.Id
                            where item.TokenHash == hash && item.RevokedAt == null && space.Status == "active"
                            select item).SingleOrDefaultAsync(context.RequestAborted);
            var now = DateTimeOffset.UtcNow;
            if (device is not null && device.LastSeenAt < now.AddMinutes(-5))
            {
                var id = device.Id;
                var updated = await db.Devices.Where(x => x.Id == id && x.RevokedAt == null)
                    .ExecuteUpdateAsync(set => set.SetProperty(x => x.LastSeenAt, now));
                if (updated == 0) device = null;
            }
        }
        if (device is null)
        {
            context.Response.Headers.WWWAuthenticate = "Bearer";
            context.Response.StatusCode = StatusCodes.Status401Unauthorized;
            return;
        }

        if (access.Primary && device.Role != "primary")
        {
            context.Response.StatusCode = StatusCodes.Status403Forbidden;
            return;
        }
        context.Items[ContextKey] = new DeviceIdentity(device.SpaceId, device.Id, device.Role);
        await next();
    }
}

public sealed record DeviceAccess(bool Primary = false);
public sealed class UnauthorizedDeviceException : Exception;

internal static class Secrets
{
    public static string New(string prefix, int bytes = 32) =>
        prefix + WebEncoders.Base64UrlEncode(RandomNumberGenerator.GetBytes(bytes));

    public static string Hash(string value) =>
        Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(value)));

    // Manual codes have lower entropy than the device and recovery credentials.
    public static string ManualHash(string value, string pepper) =>
        Convert.ToHexString(HMACSHA256.HashData(Encoding.UTF8.GetBytes(pepper), Encoding.UTF8.GetBytes(value)));

    public const string ManualAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    public static string NewManualCode() =>
        new(Enumerable.Range(0, 8).Select(_ => ManualAlphabet[RandomNumberGenerator.GetInt32(ManualAlphabet.Length)]).ToArray());
}
