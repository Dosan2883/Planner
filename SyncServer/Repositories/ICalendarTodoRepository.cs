using Planner.SyncServer.Models;

namespace Planner.SyncServer.Repositories;

public interface ICalendarTodoRepository
{
    Task<IReadOnlyList<CalendarTodo>> GetAllAsync();
    Task<IReadOnlyList<CalendarTodo>> GetByDateAsync(DateOnly date);
    Task<CalendarTodo?> GetByIdAsync(Guid id);
    Task<CalendarTodo> AddAsync(DateOnly date, string text, TimeOnly dueTime);
    Task<CalendarTodo?> UpdateAsync(Guid id, DateOnly date, string text, TimeOnly dueTime);
    Task<CalendarTodo?> SetCompletionAsync(Guid id, bool isCompleted);
    Task<CalendarTodo?> AddSubtaskAsync(Guid todoId, string text, DateOnly dueDate, TimeOnly dueTime);
    Task<CalendarTodo?> SetSubtaskCompletionAsync(Guid todoId, Guid subtaskId, bool isCompleted);
    Task<bool> DeleteSubtaskAsync(Guid todoId, Guid subtaskId);
    Task<bool> DeleteAsync(Guid id);
}
