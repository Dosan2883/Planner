using System.Net.Http;
using System.Windows;
using Planner.Desktop.Features.CalendarTodos.DdayWidget;
using Planner.Desktop.Features.CalendarTodos.Services;
using Planner.Desktop.Features.CalendarTodos.ViewModels;
using Planner.Desktop.Features.Notes.Services;
using Planner.Desktop.Features.Notes.ViewModels;
using Planner.Desktop.Shell;

namespace Planner.Desktop;

public partial class App : Application
{
    protected override void OnStartup(StartupEventArgs e)
    {
        base.OnStartup(e);

        var httpClient = new HttpClient
        {
            BaseAddress = new Uri("http://localhost:5050/")
        };
        var notesViewModel = new NotesViewModel(new NoteApiClient(httpClient));
        MainWindow? window = null;
        MainWindowViewModel? viewModel = null;

        void ShowPlanner()
        {
            if (viewModel is null) return;

            window ??= new MainWindow(viewModel);
            MainWindow = window;

            if (!window.IsVisible)
                window.Show();

            if (window.WindowState == WindowState.Minimized)
                window.WindowState = WindowState.Normal;

            window.Activate();
        }

        var ddayWidgetService = new DdayWidgetService(ShowPlanner);
        var calendarViewModel = new CalendarTodosViewModel(
            new CalendarTodoApiClient(httpClient),
            ddayWidgetService);
        viewModel = new MainWindowViewModel(notesViewModel, calendarViewModel);

        if (ddayWidgetService.OpenOnStartup)
        {
            ddayWidgetService.Show(calendarViewModel);
            if (Windows.Count == 0)
                ShowPlanner();
        }
        else
        {
            ShowPlanner();
        }

        _ = notesViewModel.LoadAsync();
        _ = calendarViewModel.LoadAsync();
    }
}
