using System.ComponentModel;
using System.Runtime.CompilerServices;

namespace Planner.Desktop.Infrastructure;

public abstract class ObservableObject : INotifyPropertyChanged
{
    public event PropertyChangedEventHandler? PropertyChanged;

    // ViewModel 속성 변경을 WPF 바인딩 화면에 알립니다.
    protected void OnPropertyChanged([CallerMemberName] string? name = null) =>
        PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(name));

    // 값이 달라졌을 때만 필드를 바꾸고 변경 알림을 발생시킵니다.
    protected bool SetProperty<T>(ref T field, T value, [CallerMemberName] string? name = null)
    {
        if (EqualityComparer<T>.Default.Equals(field, value)) return false;
        field = value;
        OnPropertyChanged(name);
        return true;
    }
}
