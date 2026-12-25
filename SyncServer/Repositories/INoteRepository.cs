using Planner.SyncServer.Models;

namespace Planner.SyncServer.Repositories;

// 메모 데이터의 조회·저장·수정·삭제 작업 계약을 정의합니다.
public interface INoteRepository
{
    Task<IReadOnlyList<Note>> GetAllAsync();
    Task<Note> AddAsync(string text, Guid? requestId = null);
    Task<Note?> UpdateAsync(Guid id, string text);
    Task<bool> DeleteAsync(Guid id);
}

