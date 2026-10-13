namespace Planner.SyncServer.Storage;

// JSON 저장소에서 사용하는 R2 문자열 객체 읽기·쓰기 계약입니다.
public interface IR2ObjectStore
{
    Task<string?> GetAsync(string key, CancellationToken cancellationToken = default);
    Task PutAsync(string key, string content, CancellationToken cancellationToken = default);
}
