using Planner.Desktop.Features.CalendarTodos.ViewModels;

namespace Planner.Desktop.Features.CalendarTodos.DdayWidget;

// D-Day 위젯의 시작 옵션과 위젯 창 표시 기능을 추상화합니다.
public interface IDdayWidgetService
{
    bool OpenOnStartup { get; set; }

    void Show(CalendarTodosViewModel viewModel);
}
