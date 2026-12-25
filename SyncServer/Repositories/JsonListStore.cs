using System.Text.Json;
using Planner.SyncServer.Storage;

namespace Planner.SyncServer.Repositories;

// JSON 배열 저장소의 잠금과 R2 읽기·쓰기를 공통 처리합니다.
internal sealed class JsonListStore<T>(IObjectStore objectStore, string objectKey)
{
    private readonly SemaphoreSlim _gate = new(1, 1);
    private readonly JsonSerializerOptions _jsonOptions = new() { WriteIndented = true };

    public async Task<TResult> ExecuteAsync<TResult>(Func<Task<TResult>> operation)
    {
        await _gate.WaitAsync();
        try
        {
            return await operation();
        }
        finally
        {
            _gate.Release();
        }
    }

    public async Task<List<T>> ReadAsync()
    {
        var content = await objectStore.GetAsync(objectKey);
        return content is null
            ? []
            : JsonSerializer.Deserialize<List<T>>(content, _jsonOptions) ?? [];
    }

    public Task WriteAsync(List<T> items) =>
        objectStore.PutAsync(objectKey, JsonSerializer.Serialize(items, _jsonOptions));
}
