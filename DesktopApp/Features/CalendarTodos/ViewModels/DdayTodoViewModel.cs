using System.Collections.ObjectModel;
using Planner.Desktop.Features.CalendarTodos.Models;

namespace Planner.Desktop.Features.CalendarTodos.ViewModels;

public sealed class DdayTodoViewModel
{
    // 큰 할 일을 D-Day 표시용 텍스트와 오늘 이후의 세부 일정으로 변환합니다.
    public DdayTodoViewModel(CalendarTodo todo, DateOnly today)
    {
        Id = todo.Id;
        Date = todo.Date;
        Text = todo.Text;
        DateText = $"{todo.Date:yyyy-MM-dd}";
        DueTimeText = $"{todo.DueTime:HH:mm}";
        DdayText = $"D-{todo.Date.DayNumber - today.DayNumber}";
        IsCompleted = todo.IsCompleted;

        foreach (var subtask in todo.Subtasks.Where(item => item.DueDate >= today)
                                             .OrderBy(item => item.DueDate)
                                             .ThenBy(item => item.DueTime))
            Subtasks.Add(new DdaySubtaskViewModel(todo.Id, subtask, today));
    }

    public Guid Id { get; }
    public DateOnly Date { get; }
    public string Text { get; }
    public string DateText { get; }
    public string DueTimeText { get; }
    public string DdayText { get; }
    public bool IsCompleted { get; }
    public ObservableCollection<DdaySubtaskViewModel> Subtasks { get; } = [];
}
