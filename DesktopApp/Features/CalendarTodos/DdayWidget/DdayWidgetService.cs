using Planner.Desktop.Features.CalendarTodos.ViewModels;
using System.Windows;

namespace Planner.Desktop.Features.CalendarTodos.DdayWidget;

public sealed class DdayWidgetService : IDdayWidgetService
{
    private readonly Action? _showPlanner;
    private readonly DdayWidgetSettingsStore _settingsStore;
    private bool _openOnStartup;
    private DdayWidgetWindow? _window;

    public DdayWidgetService(Action? showPlanner = null)
    {
        _showPlanner = showPlanner;
        _settingsStore = new DdayWidgetSettingsStore();
        _openOnStartup = _settingsStore.Load().OpenOnStartup;
    }

    public bool OpenOnStartup
    {
        get => _openOnStartup;
        set
        {
            if (_openOnStartup == value) return;

            if (_settingsStore.Save(new DdayWidgetSettings { OpenOnStartup = value }))
                _openOnStartup = value;
        }
    }

    public void Show(CalendarTodosViewModel viewModel)
    {
        if (_window is null)
        {
            try
            {
                _window = new DdayWidgetWindow(_showPlanner)
                {
                    DataContext = viewModel
                };
                _window.Closed += (_, _) => _window = null;
                _window.Show();
            }
            catch (Exception exception)
            {
                _window = null;
                MessageBox.Show(
                    $"바탕화면 메모를 열 수 없습니다.\n{exception.Message}",
                    "메모 열기 오류",
                    MessageBoxButton.OK,
                    MessageBoxImage.Error);
            }
            return;
        }

        if (_window.WindowState == System.Windows.WindowState.Minimized)
            _window.WindowState = System.Windows.WindowState.Normal;

        _window.Activate();
    }
}
