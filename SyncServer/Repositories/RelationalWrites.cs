using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using Planner.SyncServer.Auth;
using Planner.SyncServer.Data;

namespace Planner.SyncServer.Repositories;

public sealed class RelationalWrites(PlannerDb db, IHttpContextAccessor requests)
{
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web);

    public async Task<T> RunAsync<T>(Guid spaceId, Func<Task<T>> change,
        string? creationScope = null, Guid? requestId = null)
    {
        await using var transaction = await db.LockSpaceAsync(spaceId);
        if (requests.HttpContext is { } context && DeviceIdentity.From(context) is { } caller)
            await caller.RequireActiveAsync(db);
        if (requestId is { } key && creationScope is not null)
        {
            var existing = await db.CreationRequests.FindAsync(spaceId, creationScope, key);
            if (existing is not null) return JsonSerializer.Deserialize<T>(existing.Response, Json)!;
            if (await db.CreationRequests.CountAsync(x => x.SpaceId == spaceId) >= 10_000)
                throw new SpaceQuotaException();
        }

        var result = await change();
        if (requestId is { } id && creationScope is not null && result is not null)
        {
            var response = JsonSerializer.Serialize(result, Json);
            if (System.Text.Encoding.UTF8.GetByteCount(response) > 256 * 1024)
                throw new CalendarValidationException("생성 응답 크기가 저장 한도를 초과했습니다.");
            db.CreationRequests.Add(new CreationRequest
            {
                SpaceId = spaceId, Scope = creationScope, Key = id, Response = response
            });
        }

        await db.SaveChangesAsync();
        await transaction.CommitAsync();
        return result;
    }

    public static void RequireVersion(int? expectedVersion, int version, object current)
    {
        if (expectedVersion is null)
            throw new CalendarValidationException("expectedVersion 또는 If-Match 헤더를 보내주세요.");
        if (expectedVersion != version)
            throw new VersionConflictException(current);
    }
}

public sealed class VersionConflictException(object current) : Exception
{
    public object Current { get; } = current;
}

public sealed class SpaceQuotaException : Exception;
