using Planner.Desktop.Features.CalendarTodos.ViewModels;

namespace Planner.Desktop.Features.CalendarTodos.DdayWidget;

public interface IDdayWidgetService
{
    bool OpenOnStartup { get; set; }

    void Show(CalendarTodosViewModel viewModel);
}
