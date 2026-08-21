using Planner.Desktop.Features.CalendarTodos.ViewModels;
using Planner.Desktop.Features.Notes.ViewModels;

namespace Planner.Desktop.Shell;

public sealed class MainWindowViewModel(
    NotesViewModel notes,
    CalendarTodosViewModel calendar)
{
    public NotesViewModel Notes { get; } = notes;
    public CalendarTodosViewModel Calendar { get; } = calendar;
}
