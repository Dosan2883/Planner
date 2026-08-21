namespace Planner.Desktop.Features.CalendarTodos.Models;

public sealed class CalendarSubtask
{
    public Guid Id { get; set; }
    public string Text { get; set; } = string.Empty;
    public DateOnly DueDate { get; set; }
    public TimeOnly DueTime { get; set; }
    public bool IsCompleted { get; set; }
    public DateTimeOffset UpdatedAt { get; set; }
}
