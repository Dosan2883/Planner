using Planner.Desktop.Features.CalendarTodos.Models;

namespace Planner.Desktop.Features.CalendarTodos.ViewModels;

public sealed class DdaySubtaskViewModel(
    Guid parentId,
    CalendarSubtask subtask,
    DateOnly today)
{
    public Guid ParentId { get; } = parentId;
    public Guid Id { get; } = subtask.Id;
    public string Text { get; } = subtask.Text;
    public string DdayText { get; } = $"D-{subtask.DueDate.DayNumber - today.DayNumber}";
    public string DueDateText { get; } = $"{subtask.DueDate:yyyy-MM-dd}";
    public string DueTimeText { get; } = $"{subtask.DueTime:HH:mm}";
    public bool IsCompleted { get; } = subtask.IsCompleted;
}
