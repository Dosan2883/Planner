using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Input;

namespace Planner.Desktop;

public partial class MainWindow : Window
{
    private readonly BrowserBridge _browserBridge;

    public MainWindow()
    {
        InitializeComponent();
        _browserBridge = new BrowserBridge(this);
        PrototypeBrowser.ObjectForScripting = _browserBridge;
        PrototypeBrowser.Navigate(new Uri(
            System.IO.Path.Combine(AppContext.BaseDirectory, "Assets", "Figma", "index.html")));
    }

    private void MainWindow_KeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Escape)
            ShowHome();
    }

    private void ShowHome()
    {
        SetFrameSize("home");
        InvokeBrowser("showPage", "home", false);
    }

    private void ShowCalendar()
    {
        SetFrameSize("calendar");
        InvokeBrowser("showPage", "calendar", false);
    }

    private void ShowMemo()
    {
        SetFrameSize("memo");
        InvokeBrowser("showPage", "memo", false);
    }

    private void SetFrameSize(string page)
    {
        var (width, height) = page switch
        {
            "calendar" => (1696d, 1112d),
            "memo" => (882d, 1233d),
            _ => (529d, 737d)
        };
        SetWindowSize(width, height);
    }

    private void InvokeBrowser(string method, params object[] args)
    {
        if (PrototypeBrowser.Document is null)
            return;

        try
        {
            PrototypeBrowser.InvokeScript(method, args);
        }
        catch (InvalidOperationException)
        {
            // The initial document may still be loading when Escape is pressed.
        }
    }

    private void SetWindowSize(double width, double height)
    {
        if (WindowState == WindowState.Maximized)
            WindowState = WindowState.Normal;

        var workArea = SystemParameters.WorkArea;
        Width = Math.Min(width, workArea.Width - 24);
        Height = Math.Min(height, workArea.Height - 24);
        Left = workArea.Left + (workArea.Width - Width) / 2;
        Top = workArea.Top + (workArea.Height - Height) / 2;
    }

    private void Minimize() => WindowState = WindowState.Minimized;

    private void ToggleMaximize()
    {
        WindowState = WindowState == WindowState.Maximized
            ? WindowState.Normal
            : WindowState.Maximized;
    }

    private void CloseWindow() => Close();

    [ComVisible(true)]
    public sealed class BrowserBridge(MainWindow owner)
    {
        public void ResizeTo(string page)
        {
            owner.Dispatcher.Invoke(() => owner.SetFrameSize(page));
        }

        public void ShowHome() => owner.Dispatcher.Invoke(owner.ShowHome);
        public void Minimize() => owner.Dispatcher.Invoke(owner.Minimize);
        public void ToggleMaximize() => owner.Dispatcher.Invoke(owner.ToggleMaximize);
        public void CloseWindow() => owner.Dispatcher.Invoke(owner.CloseWindow);
    }
}
