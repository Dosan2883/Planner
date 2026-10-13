using Planner.Desktop.Features.CalendarTodos.ViewModels;
using System.Windows;

namespace Planner.Desktop.Features.CalendarTodos.DdayWidget;

public sealed class DdayWidgetService : IDdayWidgetService
{
    private readonly Action? _showPlanner;
    private readonly DdayWidgetSettingsStore _settingsStore;
    private bool _openOnStartup;
    private DdayWidgetWindow? _window;

    // 위젯 표시 설정을 불러와 한 개의 바탕화면 위젯 창을 관리합니다.
    public DdayWidgetService(Action? showPlanner = null)
    {
        _showPlanner = showPlanner;
        _settingsStore = new DdayWidgetSettingsStore();
        _openOnStartup = _settingsStore.Load().OpenOnStartup;
    }

    // 위젯을 Windows 시작 시 열지 여부를 설정 파일에 저장합니다.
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

    // 위젯 창이 없으면 만들고, 이미 있으면 최소화 상태를 해제해 앞으로 가져옵니다.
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
