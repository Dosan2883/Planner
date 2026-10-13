using System.Windows;
using System.Windows.Input;

namespace Planner.Desktop.Features.CalendarTodos.DdayWidget;

public partial class DdayWidgetWindow : Window
{
    private readonly Action? _showPlanner;

    // 위젯을 화면 오른쪽 위 작업 영역 안에 배치합니다.
    public DdayWidgetWindow(Action? showPlanner = null)
    {
        _showPlanner = showPlanner;
        InitializeComponent();
        var workArea = SystemParameters.WorkArea;
        Left = Math.Max(workArea.Left, workArea.Right - Width - 20);
        Top = workArea.Top + 20;
    }

    // 제목 영역을 끌어 위젯 창 위치를 이동합니다.
    private void Title_MouseLeftButtonDown(object sender, MouseButtonEventArgs e)
    {
        if (e.LeftButton == MouseButtonState.Pressed)
            DragMove();
    }

    // 위젯에서 메인 플래너 창을 여는 동작을 호출합니다.
    private void OpenPlannerButton_Click(object sender, RoutedEventArgs e) => _showPlanner?.Invoke();

    // 현재 위젯 창을 닫습니다.
    private void CloseButton_Click(object sender, RoutedEventArgs e) => Close();
}
