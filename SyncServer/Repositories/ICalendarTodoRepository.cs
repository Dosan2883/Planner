using Planner.SyncServer.Models;
using Planner.SyncServer.Dtos;

namespace Planner.SyncServer.Repositories;

// 달력 할 일과 세부 일정의 영속성 작업 계약을 정의합니다.
public interface ICalendarTodoRepository
{
    Task<IReadOnlyList<CalendarTodo>> GetAllAsync();
    Task<IReadOnlyList<CalendarTodo>> GetByDateAsync(DateOnly date);
    Task<CalendarTodo> AddAsync(SaveCalendarTodoRequest request);
    Task<CalendarTodo?> UpdateAsync(Guid id, SaveCalendarTodoRequest request);
    Task<CalendarTodo?> SetCompletionAsync(Guid id, bool isCompleted);
    Task<CalendarTodo?> AddSubtaskAsync(Guid todoId, SaveCalendarSubtaskRequest request);
    Task<CalendarTodo?> SetSubtaskCompletionAsync(Guid todoId, Guid subtaskId, bool isCompleted);
    Task<bool> DeleteSubtaskAsync(Guid todoId, Guid subtaskId);
    Task<bool> DeleteAsync(Guid id);
}
