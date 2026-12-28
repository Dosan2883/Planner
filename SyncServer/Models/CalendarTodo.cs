namespace Planner.SyncServer.Models;

// 서버가 보관하는 큰 할 일과 그 아래 세부 일정 데이터입니다.
public sealed class CalendarTodo
{
    [System.Text.Json.Serialization.JsonIgnore]
    public Guid SpaceId { get; set; }
    public int Version { get; set; } = 1;
    public DateTimeOffset? DeletedAt { get; set; }
    public Guid Id { get; set; }
    public DateOnly Date { get; set; }
    public string Text { get; set; } = string.Empty;
    public string Description { get; set; } = string.Empty;
    public string ColorKey { get; set; } = "blue";
    public bool HasTime { get; set; } = true;
    public TimeOnly? StartTime { get; set; }
    public TimeOnly DueTime { get; set; } = new(23, 59);
    public bool IsCompleted { get; set; }
    public List<CalendarSubtask> Subtasks { get; set; } = [];
    public DateTimeOffset UpdatedAt { get; set; }
}
