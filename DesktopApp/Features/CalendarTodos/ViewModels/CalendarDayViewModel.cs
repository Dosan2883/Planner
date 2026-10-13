using System.Collections.ObjectModel;
using Planner.Desktop.Features.CalendarTodos.Models;
using Planner.Desktop.Infrastructure;

namespace Planner.Desktop.Features.CalendarTodos.ViewModels;

public sealed class CalendarDayViewModel : ObservableObject
{
    private bool _isSelected;

    // 날짜가 이번 달·오늘·주말 중 어디에 해당하는지 계산해 달력 셀 상태로 제공합니다.
    public CalendarDayViewModel(DateOnly date, DateOnly displayMonth, DateOnly today)
    {
        Date = date;
        IsCurrentMonth = date.Year == displayMonth.Year && date.Month == displayMonth.Month;
        IsToday = date == today;
        IsSunday = date.DayOfWeek == DayOfWeek.Sunday;
        IsSaturday = date.DayOfWeek == DayOfWeek.Saturday;
    }

    public DateOnly Date { get; }
    public string DayText => Date.Day.ToString();
    public bool IsCurrentMonth { get; }
    public bool IsToday { get; }
    public bool IsSunday { get; }
    public bool IsSaturday { get; }
    public ObservableCollection<CalendarTodo> Todos { get; } = [];

    public bool IsSelected
    {
        get => _isSelected;
        set => SetProperty(ref _isSelected, value);
    }
}
