namespace Planner.SyncServer.Models;

// 부모 할 일에 연결된 세부 일정의 내용·마감·완료 데이터를 나타냅니다.
public sealed class CalendarSubtask
{
    public Guid Id { get; set; }
    public string Text { get; set; } = string.Empty;
    public DateOnly DueDate { get; set; }
    public TimeOnly DueTime { get; set; }
    public bool IsCompleted { get; set; }
    public DateTimeOffset UpdatedAt { get; set; }
}
