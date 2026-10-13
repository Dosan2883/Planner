using System.Collections.ObjectModel;
using Planner.Desktop.Features.Notes.Models;
using Planner.Desktop.Features.Notes.Services;
using Planner.Desktop.Infrastructure;

namespace Planner.Desktop.Features.Notes.ViewModels;

public sealed class NotesViewModel : ObservableObject
{
    private readonly INoteApiClient _apiClient;
    private string _newNoteText = string.Empty;
    private Note? _selectedNote;
    private string _statusMessage = "서버 연결 대기 중";

    public NotesViewModel(INoteApiClient apiClient)
    {
        _apiClient = apiClient;
        AddCommand = new AsyncRelayCommand(AddAsync, () => !string.IsNullOrWhiteSpace(NewNoteText));
        RefreshCommand = new AsyncRelayCommand(LoadAsync);
        DeleteCommand = new AsyncRelayCommand(DeleteAsync, () => SelectedNote is not null);
    }

    public ObservableCollection<Note> Notes { get; } = [];
    public AsyncRelayCommand AddCommand { get; }
    public AsyncRelayCommand RefreshCommand { get; }
    public AsyncRelayCommand DeleteCommand { get; }

    public string NewNoteText
    {
        get => _newNoteText;
        set
        {
            if (SetProperty(ref _newNoteText, value)) AddCommand.RaiseCanExecuteChanged();
        }
    }

    public Note? SelectedNote
    {
        get => _selectedNote;
        set
        {
            if (SetProperty(ref _selectedNote, value)) DeleteCommand.RaiseCanExecuteChanged();
        }
    }

    public string StatusMessage
    {
        get => _statusMessage;
        private set => SetProperty(ref _statusMessage, value);
    }

    // 서버 메모를 최신 수정 순으로 읽어 바인딩 목록에 교체합니다.
    public async Task LoadAsync()
    {
        await RunSafelyAsync(async () =>
        {
            var notes = await _apiClient.GetAllAsync();
            Notes.Clear();
            foreach (var note in notes) Notes.Add(note);
            StatusMessage = $"동기화 완료 · {Notes.Count}개";
        });
    }

    // 입력 메모를 저장한 뒤 목록 맨 앞에 표시하고 입력란을 비웁니다.
    private async Task AddAsync()
    {
        await RunSafelyAsync(async () =>
        {
            var note = await _apiClient.AddAsync(NewNoteText);
            Notes.Insert(0, note);
            NewNoteText = string.Empty;
            StatusMessage = "메모를 저장했습니다.";
        });
    }

    // 선택한 메모를 서버와 현재 화면 목록에서 삭제합니다.
    private async Task DeleteAsync()
    {
        if (SelectedNote is null) return;
        await RunSafelyAsync(async () =>
        {
            var note = SelectedNote;
            await _apiClient.DeleteAsync(note.Id);
            Notes.Remove(note);
            SelectedNote = null;
            StatusMessage = "메모를 삭제했습니다.";
        });
    }

    // 동기화 중 상태를 표시하고 통신 오류를 상태 메시지로 바꿉니다.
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
