using System.Windows;
using System.Windows.Input;

namespace Planner.Desktop.Features.CalendarTodos.DdayWidget;

public partial class DdayWidgetWindow : Window
{
    private readonly Action? _showPlanner;

    public DdayWidgetWindow(Action? showPlanner = null)
    {
        _showPlanner = showPlanner;
        InitializeComponent();
        var workArea = SystemParameters.WorkArea;
        Left = Math.Max(workArea.Left, workArea.Right - Width - 20);
        Top = workArea.Top + 20;
    }

    private void Title_MouseLeftButtonDown(object sender, MouseButtonEventArgs e)
    {
        if (e.LeftButton == MouseButtonState.Pressed)
            DragMove();
    }

    private void OpenPlannerButton_Click(object sender, RoutedEventArgs e) => _showPlanner?.Invoke();

    private void CloseButton_Click(object sender, RoutedEventArgs e) => Close();
}
