using Planner.Desktop.Features.CalendarTodos.Models;

namespace Planner.Desktop.Features.CalendarTodos.Services;

// 달력 할 일과 D-Day 세부 일정의 서버 통신 계약을 정의합니다.
public interface ICalendarTodoApiClient
{
    Task<IReadOnlyList<CalendarTodo>> GetAllAsync();
    Task<IReadOnlyList<CalendarTodo>> GetByDateAsync(DateOnly date);
    Task<CalendarTodo> AddAsync(DateOnly date, string text, TimeOnly dueTime);
    Task<CalendarTodo> SetCompletionAsync(Guid id, bool isCompleted);
    Task<CalendarTodo> AddSubtaskAsync(Guid todoId, string text, DateOnly dueDate, TimeOnly dueTime);
    Task<CalendarTodo> SetSubtaskCompletionAsync(Guid todoId, Guid subtaskId, bool isCompleted);
    Task DeleteSubtaskAsync(Guid todoId, Guid subtaskId);
    Task DeleteAsync(Guid id);
}
