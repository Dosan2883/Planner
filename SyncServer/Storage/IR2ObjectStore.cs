namespace Planner.SyncServer.Storage;

public interface IR2ObjectStore
{
    Task<string?> GetAsync(string key, CancellationToken cancellationToken = default);
    Task PutAsync(string key, string content, CancellationToken cancellationToken = default);
}
