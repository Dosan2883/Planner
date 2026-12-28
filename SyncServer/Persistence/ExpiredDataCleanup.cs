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
                await db.Spaces.Where(space => space.LastActivityAt < cutoff &&
                    !db.Devices.Any(d => d.SpaceId == space.Id && d.RevokedAt == null && d.LastSeenAt >= cutoff) &&
                    !db.Notes.Any(note => note.SpaceId == space.Id) && !db.Todos.Any(todo => todo.SpaceId == space.Id))
                    .ExecuteDeleteAsync(stoppingToken);
            }
            catch (Exception ex) when (!stoppingToken.IsCancellationRequested)
            {
                logger.LogWarning("Periodic cleanup failed ({ErrorType}).", ex.GetType().Name);
            }
        } while (await timer.WaitForNextTickAsync(stoppingToken));
    }
}
