namespace Planner.Desktop.Features.CalendarTodos.Models;

public sealed class CalendarTodo
{
    public Guid Id { get; set; }
    public DateOnly Date { get; set; }
    public string Text { get; set; } = string.Empty;
    public TimeOnly DueTime { get; set; } = new(23, 59);
    public bool IsCompleted { get; set; }
    public List<CalendarSubtask> Subtasks { get; set; } = [];
    public DateTimeOffset UpdatedAt { get; set; }
}
