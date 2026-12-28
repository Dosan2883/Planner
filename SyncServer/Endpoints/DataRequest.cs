using System.Globalization;
using Planner.SyncServer.Auth;
using Planner.SyncServer.Data;

namespace Planner.SyncServer.Endpoints;

internal static class DataRequest
{
    public static async Task<IResult> ReadSnapshotAsync<T>(HttpContext context, Func<Task<T>> read, bool notFoundIfNull = false)
    {
        if (DeviceIdentity.From(context) is not { } device) return AsResult(await read(), notFoundIfNull);
        var db = context.RequestServices.GetRequiredService<PlannerDb>();
        await using var transaction = await db.LockSpaceAsync(device.SpaceId);
        await device.RequireActiveAsync(db);
        var cursor = DateTimeOffset.UtcNow.AddTicks(-1);
        var result = await read();
        await transaction.CommitAsync();
        context.Response.Headers["X-Planner-Sync-At"] = cursor.ToString("O", CultureInfo.InvariantCulture);
        return AsResult(result, notFoundIfNull);
    }

    private static IResult AsResult<T>(T value, bool notFoundIfNull) =>
        value is null && notFoundIfNull ? Results.NotFound() : Results.Ok(value);

    public static int? Version(HttpRequest request, int? body = null)
    {
        if (body is not null) return body;
        return int.TryParse(request.Headers.IfMatch.ToString().Trim('"'), NumberStyles.None,
            CultureInfo.InvariantCulture, out var version) ? version : null;
    }

    public static bool TryCreationKey(HttpRequest request, out Guid? id)
    {
        id = null;
        if (!request.Headers.TryGetValue("Idempotency-Key", out var raw)) return true;
        if (!Guid.TryParseExact(raw.ToString(), "D", out var parsed) || parsed == Guid.Empty) return false;
        id = parsed;
        return true;
    }

    public static IResult InvalidKey() => Results.BadRequest(new { message = "저장 요청 식별자가 올바르지 않습니다." });
}
