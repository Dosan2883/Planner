using Planner.SyncServer.Models;
using Planner.SyncServer.Dtos;

namespace Planner.SyncServer.Repositories;

// 달력 할 일과 세부 일정의 영속성 작업 계약을 정의합니다.
public interface ICalendarTodoRepository
{
    Task<CalendarTodo?> GetAsync(Guid spaceId, Guid id);
    Task<IReadOnlyList<CalendarTodo>> GetAllAsync(Guid spaceId, DateTimeOffset? updatedAfter = null);
    Task<IReadOnlyList<CalendarTodo>> GetByDateAsync(Guid spaceId, DateOnly date, DateTimeOffset? updatedAfter = null);
    Task<CalendarTodo> AddAsync(Guid spaceId, SaveCalendarTodoRequest request, Guid? requestId = null);
    Task<CalendarTodo?> UpdateAsync(Guid spaceId, Guid id, SaveCalendarTodoRequest request, int? expectedVersion = null);
    Task<CalendarTodo?> SetCompletionAsync(Guid spaceId, Guid id, bool isCompleted, int? expectedVersion = null);
    Task<CalendarTodo?> AddSubtaskAsync(Guid spaceId, Guid todoId, SaveCalendarSubtaskRequest request, Guid? requestId = null);
    Task<CalendarTodo?> SetSubtaskCompletionAsync(Guid spaceId, Guid todoId, Guid subtaskId, bool isCompleted, int? expectedVersion = null);
    Task<bool> DeleteSubtaskAsync(Guid spaceId, Guid todoId, Guid subtaskId, int? expectedVersion = null);
    Task<bool> DeleteAsync(Guid spaceId, Guid id, int? expectedVersion = null);
}
