using Planner.Desktop.Features.CalendarTodos.ViewModels;
using Planner.Desktop.Features.Notes.ViewModels;

namespace Planner.Desktop.Shell;

// 메인 창에서 메모와 달력 화면의 ViewModel을 각각 바인딩할 수 있게 묶습니다.
public sealed class MainWindowViewModel(
    NotesViewModel notes,
    CalendarTodosViewModel calendar)
{
    public NotesViewModel Notes { get; } = notes;
    public CalendarTodosViewModel Calendar { get; } = calendar;
}
