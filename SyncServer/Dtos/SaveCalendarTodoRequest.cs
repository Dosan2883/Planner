namespace Planner.SyncServer.Dtos;

public sealed class SaveCalendarTodoRequest
{
    public DateOnly Date { get; set; }
    public string Text { get; set; } = string.Empty;
    public TimeOnly? DueTime { get; set; }
}
