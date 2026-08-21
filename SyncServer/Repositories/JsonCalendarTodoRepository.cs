using System.Text.Json;
using Planner.SyncServer.Models;

namespace Planner.SyncServer.Repositories;

public sealed class JsonCalendarTodoRepository : ICalendarTodoRepository
{
    private readonly string _filePath;
    private readonly SemaphoreSlim _gate = new(1, 1);
    private readonly JsonSerializerOptions _jsonOptions = new() { WriteIndented = true };

    public JsonCalendarTodoRepository(IWebHostEnvironment environment)
    {
        var dataDirectory = Path.Combine(environment.ContentRootPath, "data");
        Directory.CreateDirectory(dataDirectory);
        _filePath = Path.Combine(dataDirectory, "calendar-todos.json");
    }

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

    private async Task<List<CalendarTodo>> ReadAsync()
    {
        if (!File.Exists(_filePath)) return [];
        await using var stream = File.OpenRead(_filePath);
        var todos = await JsonSerializer.DeserializeAsync<List<CalendarTodo>>(stream, _jsonOptions) ?? [];

        foreach (var todo in todos)
        {
            todo.Subtasks ??= [];
            foreach (var subtask in todo.Subtasks.Where(item => item.DueDate == default))
                subtask.DueDate = todo.Date;
        }

        return todos;
    }

    private async Task WriteAsync(List<CalendarTodo> todos)
    {
        await using var stream = File.Create(_filePath);
        await JsonSerializer.SerializeAsync(stream, todos, _jsonOptions);
    }
}
