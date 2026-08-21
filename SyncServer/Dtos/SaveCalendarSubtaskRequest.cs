namespace Planner.SyncServer.Dtos;

public sealed class SaveCalendarSubtaskRequest
{
    public string Text { get; set; } = string.Empty;
    public DateOnly? DueDate { get; set; }
    public TimeOnly DueTime { get; set; }
}
