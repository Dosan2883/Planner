using System.Collections.ObjectModel;
using Planner.Desktop.Features.CalendarTodos.DdayWidget;
using Planner.Desktop.Features.CalendarTodos.Models;
using Planner.Desktop.Features.CalendarTodos.Services;
using Planner.Desktop.Features.Startup;
using Planner.Desktop.Infrastructure;

namespace Planner.Desktop.Features.CalendarTodos.ViewModels;

public sealed class CalendarTodosViewModel : ObservableObject
{
    private readonly ICalendarTodoApiClient _apiClient;
    private readonly IDdayWidgetService _ddayWidgetService;
    private readonly IStartupRegistrationService _startupRegistrationService;
    private DateOnly _displayMonth = DateOnly.FromDateTime(DateTime.Today);
    private DateOnly _selectedDate = DateOnly.FromDateTime(DateTime.Today);
    private string _newTodoText = string.Empty;
    private string _newTodoTimeText = "18:00";
    private string _newSubtaskText = string.Empty;
    private string _newSubtaskDateText = $"{DateOnly.FromDateTime(DateTime.Today):yyyy-MM-dd}";
    private string _newSubtaskTimeText = "18:00";
    private CalendarTodo? _selectedTodo;
    private DdayTodoViewModel? _selectedDdayTodo;
    private string _statusMessage = "서버 연결 대기 중";
    private int _selectedDateLoadVersion;
    private readonly List<CalendarTodo> _allTodos = [];

    // 화면의 입력값·명령을 서버 API, 달력, D-Day 목록과 연결합니다.
    public CalendarTodosViewModel(
        ICalendarTodoApiClient apiClient,
        IDdayWidgetService ddayWidgetService,
        IStartupRegistrationService startupRegistrationService)
    {
        _apiClient = apiClient;
        _ddayWidgetService = ddayWidgetService;
        _startupRegistrationService = startupRegistrationService;
        AddCommand = new AsyncRelayCommand(AddAsync, () => !string.IsNullOrWhiteSpace(NewTodoText));
        RefreshCommand = new AsyncRelayCommand(LoadAsync);
        DeleteCommand = new AsyncRelayCommand(DeleteAsync, () => SelectedTodo is not null);
        PreviousMonthCommand = new AsyncRelayCommand(PreviousMonthAsync);
        NextMonthCommand = new AsyncRelayCommand(NextMonthAsync);
        TodayCommand = new AsyncRelayCommand(GoTodayAsync);
        SelectDayCommand = new RelayCommand(SelectDay);
        ShowDdayWidgetCommand = new RelayCommand(_ => _ddayWidgetService.Show(this));
        AddSubtaskCommand = new AsyncRelayCommand(
            AddSubtaskAsync,
            () => SelectedDdayTodo is not null && !string.IsNullOrWhiteSpace(NewSubtaskText));
        ToggleDdayTodoCommand = new RelayCommand(parameter => _ = ToggleDdayTodoAsync(parameter));
        ToggleSubtaskCommand = new RelayCommand(parameter => _ = ToggleSubtaskAsync(parameter));
        DeleteSubtaskCommand = new RelayCommand(parameter => _ = DeleteSubtaskAsync(parameter));
        BuildCalendarDays([]);
    }

    public ObservableCollection<CalendarDayViewModel> CalendarDays { get; } = [];
    public ObservableCollection<CalendarTodo> Todos { get; } = [];
    public ObservableCollection<DdayTodoViewModel> UpcomingTodos { get; } = [];
    public AsyncRelayCommand AddCommand { get; }
    public AsyncRelayCommand RefreshCommand { get; }
    public AsyncRelayCommand DeleteCommand { get; }
    public AsyncRelayCommand PreviousMonthCommand { get; }
    public AsyncRelayCommand NextMonthCommand { get; }
    public AsyncRelayCommand TodayCommand { get; }
    public RelayCommand SelectDayCommand { get; }
    public RelayCommand ShowDdayWidgetCommand { get; }
    public AsyncRelayCommand AddSubtaskCommand { get; }
    public RelayCommand ToggleDdayTodoCommand { get; }
    public RelayCommand ToggleSubtaskCommand { get; }
    public RelayCommand DeleteSubtaskCommand { get; }

    public bool OpenDdayWidgetOnStartup
    {
        get => _ddayWidgetService.OpenOnStartup;
        set
        {
            if (_ddayWidgetService.OpenOnStartup == value) return;

            _ddayWidgetService.OpenOnStartup = value;
            OnPropertyChanged();
        }
    }

    public bool StartWithWindows
    {
        get => _startupRegistrationService.IsEnabled;
        set
        {
            if (_startupRegistrationService.IsEnabled == value) return;

            var succeeded = _startupRegistrationService.SetEnabled(value);
            OnPropertyChanged();
            StatusMessage = succeeded
                ? value ? "Windows 시작 프로그램에 추가했습니다." : "Windows 시작 프로그램에서 제거했습니다."
                : "Windows 시작 프로그램 설정을 변경하지 못했습니다.";
        }
    }

    public string DisplayMonthText => $"{_displayMonth:yyyy.MM}";
    public string SelectedDateText => $"{_selectedDate:yyyy-MM-dd}";
    public DateTime? SelectedDateValue
    {
        get => _selectedDate.ToDateTime(TimeOnly.MinValue);
        set
        {
            if (value is null) return;
            var date = DateOnly.FromDateTime(value.Value);
            if (date == _selectedDate) return;
            ChangeSelectedDate(date);
        }
    }

    public string NewTodoText
    {
        get => _newTodoText;
        set
        {
            if (SetProperty(ref _newTodoText, value))
                AddCommand.RaiseCanExecuteChanged();
        }
    }

    public string NewTodoTimeText
    {
        get => _newTodoTimeText;
        set => SetProperty(ref _newTodoTimeText, value);
    }

    public string NewSubtaskText
    {
        get => _newSubtaskText;
        set
        {
            if (SetProperty(ref _newSubtaskText, value))
                AddSubtaskCommand.RaiseCanExecuteChanged();
        }
    }

    public string NewSubtaskDateText
    {
        get => _newSubtaskDateText;
        set => SetProperty(ref _newSubtaskDateText, value);
    }

    public string NewSubtaskTimeText
    {
        get => _newSubtaskTimeText;
        set => SetProperty(ref _newSubtaskTimeText, value);
    }

    public CalendarTodo? SelectedTodo
    {
        get => _selectedTodo;
        set
        {
            if (SetProperty(ref _selectedTodo, value))
                DeleteCommand.RaiseCanExecuteChanged();
        }
    }

    public DdayTodoViewModel? SelectedDdayTodo
    {
        get => _selectedDdayTodo;
        set
        {
            if (!SetProperty(ref _selectedDdayTodo, value)) return;

            if (value is not null)
            {
                NewSubtaskDateText = value.DateText;
                NewSubtaskTimeText = value.DueTimeText;
            }
            AddSubtaskCommand.RaiseCanExecuteChanged();
        }
    }

    public string StatusMessage
    {
        get => _statusMessage;
        private set => SetProperty(ref _statusMessage, value);
    }

    // 서버의 전체 할 일을 가져와 현재 달력, 선택 날짜, 다가오는 D-Day 목록을 함께 갱신합니다.
    public async Task LoadAsync()
    {
        await RunSafelyAsync(async () =>
        {
            var allTodos = await _apiClient.GetAllAsync();
            _allTodos.Clear();
            _allTodos.AddRange(allTodos);
            BuildCalendarDays(allTodos);
            FillSelectedDateTodos(allTodos);
            FillUpcomingTodos();
            StatusMessage = $"{SelectedDateText} 할 일 {Todos.Count}개";
        });
    }

    // 표시 월과 선택 날짜를 한 달 전으로 옮기고 해당 월의 일정을 다시 불러옵니다.
    private async Task PreviousMonthAsync()
    {
        MoveDisplayMonth(-1);
        OnMonthChanged();
        await LoadAsync();
    }

    // 표시 월과 선택 날짜를 한 달 뒤로 옮기고 해당 월의 일정을 다시 불러옵니다.
    private async Task NextMonthAsync()
    {
        MoveDisplayMonth(1);
        OnMonthChanged();
        await LoadAsync();
    }

    // 달력의 표시 월과 선택 날짜를 오늘로 되돌립니다.
    private async Task GoTodayAsync()
    {
        _displayMonth = DateOnly.FromDateTime(DateTime.Today);
        _selectedDate = _displayMonth;
        OnMonthChanged();
        await LoadAsync();
    }

    // 달력 셀 선택을 선택 날짜 상태에 반영합니다.
    private void SelectDay(object? parameter)
    {
        if (parameter is not CalendarDayViewModel day) return;
        ChangeSelectedDate(day.Date);
    }

    // 선택 날짜와 셀 강조 표시를 바꾸고 해당 날짜의 일정만 다시 조회합니다.
    private void ChangeSelectedDate(DateOnly date)
    {
        _selectedDate = date;
        foreach (var calendarDay in CalendarDays)
            calendarDay.IsSelected = calendarDay.Date == _selectedDate;

        OnPropertyChanged(nameof(SelectedDateText));
        OnPropertyChanged(nameof(SelectedDateValue));
        _ = LoadSelectedDateTodosAsync();
    }

    // 빠르게 날짜를 바꿀 때 늦게 도착한 이전 응답이 화면을 덮지 않도록 요청 버전을 확인합니다.
    private async Task LoadSelectedDateTodosAsync()
    {
        var requestedDate = _selectedDate;
        var requestVersion = ++_selectedDateLoadVersion;
        await RunSafelyAsync(async () =>
        {
            var selectedTodos = await _apiClient.GetByDateAsync(requestedDate);
            if (_selectedDate != requestedDate || requestVersion != _selectedDateLoadVersion) return;
            FillSelectedDateTodos(selectedTodos);
            StatusMessage = $"{SelectedDateText} 할 일 {Todos.Count}개";
        });
    }

    // 입력한 마감 시간으로 선택 날짜에 큰 할 일을 만들고 관련 달력·D-Day 목록을 갱신합니다.
    private async Task AddAsync()
    {
        if (!TimeOnly.TryParse(NewTodoTimeText, out var dueTime))
        {
            StatusMessage = "큰 할 일 시간은 HH:mm 형식으로 입력해 주세요.";
            return;
        }

        var targetDate = _selectedDate;
        _selectedDateLoadVersion++;
        await RunSafelyAsync(async () =>
        {
            var todo = await _apiClient.AddAsync(targetDate, NewTodoText, dueTime);
            _allTodos.Add(todo);
            if (_selectedDate == targetDate)
                Todos.Insert(0, todo);
            AddTodoToCalendarDay(todo);
            FillUpcomingTodos();
            NewTodoText = string.Empty;
            StatusMessage = "할 일을 저장했습니다.";
        });
    }

    // 선택된 큰 할 일의 마감보다 늦지 않은 날짜와 시간에 세부 할 일을 추가합니다.
    private async Task AddSubtaskAsync()
    {
        if (SelectedDdayTodo is null) return;
        if (!DateOnly.TryParse(NewSubtaskDateText, out var dueDate))
        {
            StatusMessage = "세부 할 일 날짜는 yyyy-MM-dd 형식으로 입력해 주세요.";
            return;
        }
        if (!TimeOnly.TryParse(NewSubtaskTimeText, out var dueTime))
        {
            StatusMessage = "세부 할 일 시간은 HH:mm 형식으로 입력해 주세요.";
            return;
        }

        var parent = _allTodos.FirstOrDefault(todo => todo.Id == SelectedDdayTodo.Id);
        if (parent is null) return;
        if (dueDate > parent.Date || (dueDate == parent.Date && dueTime > parent.DueTime))
        {
            StatusMessage = $"세부 할 일은 큰 할 일 마감({parent.Date:yyyy-MM-dd} {parent.DueTime:HH:mm})을 넘을 수 없습니다.";
            return;
        }

        await RunSafelyAsync(async () =>
        {
            var updated = await _apiClient.AddSubtaskAsync(
                parent.Id,
                NewSubtaskText,
                dueDate,
                dueTime);
            ApplyUpdatedTodo(updated);
            NewSubtaskText = string.Empty;
            StatusMessage = "세부 할 일을 저장했습니다.";
        });
    }

    // D-Day 큰 할 일의 완료 상태를 반전하고 서버 응답으로 관련 화면 상태를 동기화합니다.
    private async Task ToggleDdayTodoAsync(object? parameter)
    {
        if (parameter is not DdayTodoViewModel todo) return;

        await RunSafelyAsync(async () =>
        {
            var updated = await _apiClient.SetCompletionAsync(todo.Id, !todo.IsCompleted);
            ApplyUpdatedTodo(updated);
            StatusMessage = updated.IsCompleted
                ? "큰 할 일을 완료로 표시했습니다."
                : "큰 할 일을 미완료로 되돌렸습니다.";
        });
    }

    // 세부 할 일의 완료 상태를 바꾸고 부모 큰 할 일 데이터까지 화면에 반영합니다.
    private async Task ToggleSubtaskAsync(object? parameter)
    {
        if (parameter is not DdaySubtaskViewModel subtask) return;

        await RunSafelyAsync(async () =>
        {
            var updated = await _apiClient.SetSubtaskCompletionAsync(
                subtask.ParentId,
                subtask.Id,
                !subtask.IsCompleted);
            ApplyUpdatedTodo(updated);
            StatusMessage = "세부 할 일의 체크 상태를 저장했습니다.";
        });
    }

    // 서버에서 세부 할 일을 제거한 뒤 전체 일정을 다시 불러옵니다.
    private async Task DeleteSubtaskAsync(object? parameter)
    {
        if (parameter is not DdaySubtaskViewModel subtask) return;

        await RunSafelyAsync(async () =>
        {
            await _apiClient.DeleteSubtaskAsync(subtask.ParentId, subtask.Id);
            await LoadAsync();
            StatusMessage = "세부 할 일을 삭제했습니다.";
        });
    }

    // 선택한 큰 할 일을 서버와 달력·D-Day의 로컬 목록에서 삭제합니다.
    private async Task DeleteAsync()
    {
        if (SelectedTodo is null) return;

        await RunSafelyAsync(async () =>
        {
            var todo = SelectedTodo;
            await _apiClient.DeleteAsync(todo.Id);
            _allTodos.RemoveAll(item => item.Id == todo.Id);
            Todos.Remove(todo);
            RemoveTodoFromCalendarDay(todo);
            FillUpcomingTodos();
            SelectedTodo = null;
            StatusMessage = "할 일을 삭제했습니다.";
        });
    }

    // 표시 월 앞뒤의 날짜를 포함해 6주(42칸) 달력을 만들고 각 날짜에 일정을 배치합니다.
    private void BuildCalendarDays(IReadOnlyList<CalendarTodo> todos)
    {
        CalendarDays.Clear();

        var firstDayOfMonth = new DateOnly(_displayMonth.Year, _displayMonth.Month, 1);
        var startOffset = (int)firstDayOfMonth.DayOfWeek;
        var startDate = firstDayOfMonth.AddDays(-startOffset);
        var today = DateOnly.FromDateTime(DateTime.Today);

        for (var i = 0; i < 42; i++)
        {
            var date = startDate.AddDays(i);
            var day = new CalendarDayViewModel(date, firstDayOfMonth, today)
            {
                IsSelected = date == _selectedDate
            };

            foreach (var todo in todos.Where(todo => todo.Date == date))
                day.Todos.Add(todo);

            CalendarDays.Add(day);
        }
    }

    // 선택 날짜에 해당하는 일정만 최신 수정 순으로 목록에 표시합니다.
    private void FillSelectedDateTodos(IReadOnlyList<CalendarTodo> todos)
    {
        Todos.Clear();
        foreach (var todo in todos.Where(todo => todo.Date == _selectedDate)
                                  .OrderByDescending(todo => todo.UpdatedAt))
        {
            Todos.Add(todo);
        }
    }

    // 오늘 이후의 큰 할 일과 세부 일정을 D-Day 항목으로 바꾸고 기존 선택을 가능한 한 유지합니다.
    private void FillUpcomingTodos()
    {
        var selectedId = SelectedDdayTodo?.Id;
        UpcomingTodos.Clear();
        var today = DateOnly.FromDateTime(DateTime.Today);

        foreach (var todo in _allTodos.Where(todo => todo.Date >= today)
                                      .OrderBy(todo => todo.Date)
                                      .ThenByDescending(todo => todo.UpdatedAt))
        {
            UpcomingTodos.Add(new DdayTodoViewModel(todo, today));
        }

        SelectedDdayTodo = UpcomingTodos.FirstOrDefault(todo => todo.Id == selectedId)
                           ?? UpcomingTodos.FirstOrDefault();
    }

    // 큰 할 일의 최신 서버 응답을 전체·선택 날짜·달력 셀·D-Day 목록에 일관되게 반영합니다.
    private void ApplyUpdatedTodo(CalendarTodo updated)
    {
        var allIndex = _allTodos.FindIndex(todo => todo.Id == updated.Id);
        if (allIndex >= 0) _allTodos[allIndex] = updated;

        var selectedIndex = Todos.ToList().FindIndex(todo => todo.Id == updated.Id);
        if (selectedIndex >= 0) Todos[selectedIndex] = updated;
        if (SelectedTodo?.Id == updated.Id) SelectedTodo = updated;

        var day = CalendarDays.FirstOrDefault(item => item.Date == updated.Date);
        var dayIndex = day?.Todos.ToList().FindIndex(todo => todo.Id == updated.Id) ?? -1;
        if (day is not null && dayIndex >= 0) day.Todos[dayIndex] = updated;

        FillUpcomingTodos();
    }

    // 새 일정의 날짜가 현재 화면의 달력 범위에 포함될 때 해당 셀 맨 앞에 추가합니다.
    private void AddTodoToCalendarDay(CalendarTodo todo)
    {
        var day = CalendarDays.FirstOrDefault(item => item.Date == todo.Date);
        day?.Todos.Insert(0, todo);
    }

    // 삭제한 일정이 달력 셀에 남지 않도록 ID로 찾아 제거합니다.
    private void RemoveTodoFromCalendarDay(CalendarTodo todo)
    {
        var day = CalendarDays.FirstOrDefault(item => item.Date == todo.Date);
        var target = day?.Todos.FirstOrDefault(item => item.Id == todo.Id);
        if (target is not null) day!.Todos.Remove(target);
    }

    // 월·선택 날짜 텍스트에 바인딩된 화면 요소를 다시 그리도록 알립니다.
    private void OnMonthChanged()
    {
        OnPropertyChanged(nameof(DisplayMonthText));
        OnPropertyChanged(nameof(SelectedDateText));
        OnPropertyChanged(nameof(SelectedDateValue));
    }

    // 표시 월을 이동한 뒤 선택 날짜를 새 월의 첫날로 맞춥니다.
    private void MoveDisplayMonth(int months)
    {
        var firstDayOfCurrentMonth = new DateOnly(_displayMonth.Year, _displayMonth.Month, 1);
        var firstDayOfNextMonth = firstDayOfCurrentMonth.AddMonths(months);
        _displayMonth = firstDayOfNextMonth;
        _selectedDate = firstDayOfNextMonth;
    }

    // 서버 요청 중 상태를 표시하고 예외가 발생하면 사용자에게 연결 오류를 전달합니다.
    private async Task RunSafelyAsync(Func<Task> action)
    {
        try
        {
            StatusMessage = "동기화 중...";
            await action();
        }
        catch (Exception exception)
        {
            StatusMessage = $"서버 연결 실패: {exception.Message}";
        }
    }

}
