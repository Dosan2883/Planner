using Microsoft.EntityFrameworkCore;

namespace Planner.SyncServer.Data;

public sealed class ExpiredDataCleanup(IServiceScopeFactory scopes, ILogger<ExpiredDataCleanup> logger) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        using var timer = new PeriodicTimer(TimeSpan.FromHours(24));
        do
        {
            try
            {
                using var scope = scopes.CreateScope();
                var db = scope.ServiceProvider.GetRequiredService<PlannerDb>();
                var cutoff = DateTimeOffset.UtcNow.AddDays(-30);
                await db.Notes.Where(x => x.DeletedAt <= cutoff).ExecuteDeleteAsync(stoppingToken);
                await db.Todos.Where(x => x.DeletedAt <= cutoff).ExecuteDeleteAsync(stoppingToken);
                await db.CreationRequests.Where(x => x.CreatedAt <= cutoff).ExecuteDeleteAsync(stoppingToken);
                await db.PairingSessions.Where(x => x.ExpiresAt <= cutoff).ExecuteDeleteAsync(stoppingToken);
                await db.ServerInvites.Where(x => x.ExpiresAt <= DateTimeOffset.UtcNow || x.UsedCount >= x.MaxUses).ExecuteDeleteAsync(stoppingToken);
                var inactive = db.Spaces.Where(space => space.LastActivityAt < cutoff &&
                    !db.Devices.Any(d => d.SpaceId == space.Id && d.RevokedAt == null && d.LastSeenAt >= cutoff) &&
                    !db.Notes.Any(note => note.SpaceId == space.Id) && !db.Todos.Any(todo => todo.SpaceId == space.Id));
                await using var transaction = await db.Database.BeginTransactionAsync(System.Data.IsolationLevel.Serializable, stoppingToken);
                await db.PairingSessions.Where(x => inactive.Any(space => space.Id == x.SpaceId)).ExecuteDeleteAsync(stoppingToken);
                await inactive.ExecuteDeleteAsync(stoppingToken);
                await transaction.CommitAsync(stoppingToken);
            }
            catch (Exception ex) when (!stoppingToken.IsCancellationRequested)
            {
                logger.LogWarning(ex, "Periodic cleanup failed.");
            }
        } while (await timer.WaitForNextTickAsync(stoppingToken));
    }
}
