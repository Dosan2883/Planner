using Planner.Desktop.Features.Notes.Models;

namespace Planner.Desktop.Features.Notes.Services;

// 메모 목록 조회·생성·삭제에 필요한 서버 통신 계약을 정의합니다.
public interface INoteApiClient
{
    Task<IReadOnlyList<Note>> GetAllAsync();
    Task<Note> AddAsync(string text);
    Task DeleteAsync(Guid id);
}

