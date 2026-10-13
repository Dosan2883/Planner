namespace Planner.Desktop.Features.CalendarTodos.Models;

// 날짜와 마감 시간, 완료 여부 및 하위 세부 일정을 담는 큰 할 일 모델입니다.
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
