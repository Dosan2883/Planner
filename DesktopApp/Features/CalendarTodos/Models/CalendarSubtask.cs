namespace Planner.Desktop.Features.CalendarTodos.Models;

// 큰 할 일에 속하는 세부 일정의 내용과 마감·완료 정보를 담습니다.
public sealed class CalendarSubtask
{
    public Guid Id { get; set; }
    public string Text { get; set; } = string.Empty;
    public DateOnly DueDate { get; set; }
    public TimeOnly DueTime { get; set; }
    public bool IsCompleted { get; set; }
    public DateTimeOffset UpdatedAt { get; set; }
}
