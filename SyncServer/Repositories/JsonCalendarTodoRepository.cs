using System.Text.Json;
using Planner.SyncServer.Models;
using Planner.SyncServer.Storage;

namespace Planner.SyncServer.Repositories;

// R2의 JSON 일정 목록을 읽고 쓰며 세마포어로 동시 수정이 겹치지 않게 합니다.
public sealed class JsonCalendarTodoRepository : ICalendarTodoRepository
{
    private const string ObjectKey = "calendar-todos.json";
    private readonly IR2ObjectStore _objectStore;
    private readonly SemaphoreSlim _gate = new(1, 1);
    private readonly JsonSerializerOptions _jsonOptions = new() { WriteIndented = true };

    public JsonCalendarTodoRepository(IR2ObjectStore objectStore) => _objectStore = objectStore;

    // 저장된 일정을 날짜 순, 같은 날짜에서는 최근 수정 순으로 반환합니다.
    public async Task<IReadOnlyList<CalendarTodo>> GetAllAsync()
    {
        await _gate.WaitAsync();
        try
        {
            var todos = await ReadAsync();
            return todos
                .OrderBy(todo => todo.Date)
                .ThenByDescending(todo => todo.UpdatedAt)
                .ToList();
        }
        finally
        {
            _gate.Release();
        }
    }

    // 지정한 날짜의 일정만 최근 수정 순으로 반환합니다.
    public async Task<IReadOnlyList<CalendarTodo>> GetByDateAsync(DateOnly date)
    {
        await _gate.WaitAsync();
        try
        {
            var todos = await ReadAsync();
            return todos
                .Where(todo => todo.Date == date)
                .OrderByDescending(todo => todo.UpdatedAt)
                .ToList();
        }
        finally
        {
            _gate.Release();
        }
    }

    // ID로 큰 할 일을 찾아 반환합니다.
    public async Task<CalendarTodo?> GetByIdAsync(Guid id)
    {
        await _gate.WaitAsync();
        try
        {
            return (await ReadAsync()).FirstOrDefault(todo => todo.Id == id);
        }
        finally
        {
            _gate.Release();
        }
    }

    // 새 ID와 수정 시각을 부여한 큰 할 일을 저장합니다.
    public async Task<CalendarTodo> AddAsync(DateOnly date, string text, TimeOnly dueTime)
    {
        await _gate.WaitAsync();
        try
        {
            var todos = await ReadAsync();
            var todo = new CalendarTodo
            {
                Id = Guid.NewGuid(),
                Date = date,
                Text = text.Trim(),
                DueTime = dueTime,
                UpdatedAt = DateTimeOffset.UtcNow
            };
            todos.Add(todo);
            await WriteAsync(todos);
            return todo;
        }
        finally
        {
            _gate.Release();
        }
    }

    // 기존 큰 할 일의 날짜·내용·마감 정보를 바꾸고 수정 시각을 갱신합니다.
    public async Task<CalendarTodo?> UpdateAsync(Guid id, DateOnly date, string text, TimeOnly dueTime)
    {
        await _gate.WaitAsync();
        try
        {
            var todos = await ReadAsync();
            var todo = todos.FirstOrDefault(item => item.Id == id);
            if (todo is null) return null;

            todo.Date = date;
            todo.Text = text.Trim();
            todo.DueTime = dueTime;
            todo.UpdatedAt = DateTimeOffset.UtcNow;
            await WriteAsync(todos);
            return todo;
        }
        finally
        {
            _gate.Release();
        }
    }

    // 큰 할 일의 완료 상태와 수정 시각을 저장합니다.
    public async Task<CalendarTodo?> SetCompletionAsync(Guid id, bool isCompleted)
    {
        await _gate.WaitAsync();
        try
        {
            var todos = await ReadAsync();
            var todo = todos.FirstOrDefault(item => item.Id == id);
            if (todo is null) return null;

            todo.IsCompleted = isCompleted;
            todo.UpdatedAt = DateTimeOffset.UtcNow;
            await WriteAsync(todos);
            return todo;
        }
        finally
        {
            _gate.Release();
        }
    }

    // 부모 할 일에 새 세부 일정을 추가하고 부모의 수정 시각도 갱신합니다.
    public async Task<CalendarTodo?> AddSubtaskAsync(
        Guid todoId,
        string text,
        DateOnly dueDate,
        TimeOnly dueTime)
    {
        await _gate.WaitAsync();
        try
        {
            var todos = await ReadAsync();
            var todo = todos.FirstOrDefault(item => item.Id == todoId);
            if (todo is null) return null;

            todo.Subtasks.Add(new CalendarSubtask
            {
                Id = Guid.NewGuid(),
                Text = text.Trim(),
                DueDate = dueDate,
                DueTime = dueTime,
                UpdatedAt = DateTimeOffset.UtcNow
            });
            todo.UpdatedAt = DateTimeOffset.UtcNow;
            await WriteAsync(todos);
            return todo;
        }
        finally
        {
            _gate.Release();
        }
    }

    // 부모 ID와 자식 ID가 모두 일치하는 세부 일정의 완료 상태를 바꿉니다.
    public async Task<CalendarTodo?> SetSubtaskCompletionAsync(
        Guid todoId,
        Guid subtaskId,
        bool isCompleted)
    {
        await _gate.WaitAsync();
        try
        {
            var todos = await ReadAsync();
            var todo = todos.FirstOrDefault(item => item.Id == todoId);
            var subtask = todo?.Subtasks.FirstOrDefault(item => item.Id == subtaskId);
            if (todo is null || subtask is null) return null;

            subtask.IsCompleted = isCompleted;
            subtask.UpdatedAt = DateTimeOffset.UtcNow;
            todo.UpdatedAt = DateTimeOffset.UtcNow;
            await WriteAsync(todos);
            return todo;
        }
        finally
        {
            _gate.Release();
        }
    }

    // 세부 일정을 제거하고 실제로 삭제된 경우에만 변경 내용을 기록합니다.
    public async Task<bool> DeleteSubtaskAsync(Guid todoId, Guid subtaskId)
    {
        await _gate.WaitAsync();
        try
        {
            var todos = await ReadAsync();
            var todo = todos.FirstOrDefault(item => item.Id == todoId);
            if (todo is null) return false;

            var removed = todo.Subtasks.RemoveAll(item => item.Id == subtaskId) > 0;
            if (removed)
            {
                todo.UpdatedAt = DateTimeOffset.UtcNow;
                await WriteAsync(todos);
            }
            return removed;
        }
        finally
        {
            _gate.Release();
        }
    }

    // 큰 할 일을 목록에서 제거하고 변경이 있었을 때만 저장합니다.
    public async Task<bool> DeleteAsync(Guid id)
    {
        await _gate.WaitAsync();
        try
        {
            var todos = await ReadAsync();
            var removed = todos.RemoveAll(todo => todo.Id == id) > 0;
            if (removed) await WriteAsync(todos);
            return removed;
        }
        finally
        {
            _gate.Release();
        }
    }

    // R2 JSON을 읽고 구버전 데이터의 누락된 세부 일정 필드를 기본값으로 보정합니다.
    private async Task<List<CalendarTodo>> ReadAsync()
    {
        var content = await _objectStore.GetAsync(ObjectKey);
        if (content is null) return [];
        var todos = JsonSerializer.Deserialize<List<CalendarTodo>>(content, _jsonOptions) ?? [];

        foreach (var todo in todos)
        {
            todo.Subtasks ??= [];
            foreach (var subtask in todo.Subtasks.Where(item => item.DueDate == default))
                subtask.DueDate = todo.Date;
        }

        return todos;
    }

    // 일정 목록 전체를 JSON으로 직렬화해 R2에 저장합니다.
    private async Task WriteAsync(List<CalendarTodo> todos)
    {
        await _objectStore.PutAsync(ObjectKey, JsonSerializer.Serialize(todos, _jsonOptions));
    }
}
