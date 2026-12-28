using Planner.SyncServer.Models;

namespace Planner.SyncServer.Repositories;

// 메모 데이터의 조회·저장·수정·삭제 작업 계약을 정의합니다.
public interface INoteRepository
{
    Task<Note?> GetAsync(Guid spaceId, Guid id);
    Task<IReadOnlyList<Note>> GetAllAsync(Guid spaceId, DateTimeOffset? updatedAfter = null);
    Task<Note> AddAsync(Guid spaceId, string text, Guid? requestId = null);
    Task<Note?> UpdateAsync(Guid spaceId, Guid id, string text, int? expectedVersion = null);
    Task<bool> DeleteAsync(Guid spaceId, Guid id, int? expectedVersion = null);
}

