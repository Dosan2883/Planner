using System.Windows.Input;

namespace Planner.Desktop.Infrastructure;

public sealed class RelayCommand : ICommand
{
    private readonly Action<object?> _execute;
    private readonly Predicate<object?>? _canExecute;

    public RelayCommand(Action<object?> execute, Predicate<object?>? canExecute = null)
    {
        _execute = execute;
        _canExecute = canExecute;
    }

    public event EventHandler? CanExecuteChanged;

    // 조건이 전달되지 않았다면 명령을 항상 사용할 수 있는 것으로 처리합니다.
    public bool CanExecute(object? parameter) => _canExecute?.Invoke(parameter) ?? true;

    // 버튼 등에서 전달한 매개변수로 동기 작업을 실행합니다.
    public void Execute(object? parameter) => _execute(parameter);

    public void RaiseCanExecuteChanged() => CanExecuteChanged?.Invoke(this, EventArgs.Empty);
}
