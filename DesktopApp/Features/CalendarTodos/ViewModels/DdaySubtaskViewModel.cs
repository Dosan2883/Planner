using Planner.Desktop.Features.CalendarTodos.Models;

namespace Planner.Desktop.Features.CalendarTodos.ViewModels;

// 세부 일정의 부모 ID, 마감 정보, 남은 일수를 위젯 바인딩 형태로 제공합니다.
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
