using Planner.Desktop.Features.CalendarTodos.Models;

namespace Planner.Desktop.Features.CalendarTodos.Services;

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
