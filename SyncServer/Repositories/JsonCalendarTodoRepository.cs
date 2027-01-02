using Planner.SyncServer.Models;
using Planner.SyncServer.Dtos;
using Planner.SyncServer.Storage;

namespace Planner.SyncServer.Repositories;

// 일정 목록의 조회·수정을 잠금으로 보호합니다.
public sealed class JsonCalendarTodoRepository : ICalendarTodoRepository
{
    private static readonly TimeOnly AllDayEnd = new(23, 59);
    private readonly JsonListStore<CalendarTodo> _store;

    public JsonCalendarTodoRepository(IObjectStore objectStore) =>
        _store = new JsonListStore<CalendarTodo>(objectStore, "calendar-todos.json");

    // 날짜 순, 같은 날짜에서는 최근 수정 순으로 반환합니다.
    public async Task<CalendarTodo?> GetAsync(Guid spaceId, Guid id) =>
        (await GetAllAsync(spaceId)).FirstOrDefault(item => item.Id == id);

    public async Task<IReadOnlyList<CalendarTodo>> GetAllAsync(Guid spaceId, DateTimeOffset? updatedAfter = null) =>
        await _store.ExecuteAsync(async () =>
        {
            var todos = await ReadAsync();
            return (IReadOnlyList<CalendarTodo>)todos
                .OrderBy(todo => todo.Date)
                .ThenByDescending(todo => todo.UpdatedAt)
                .ToList();
        });

    // 지정한 날짜의 일정을 최근 수정 순으로 반환합니다.
    public async Task<IReadOnlyList<CalendarTodo>> GetByDateAsync(Guid spaceId, DateOnly date, DateTimeOffset? updatedAfter = null) =>
        await _store.ExecuteAsync(async () =>
        {
            var todos = await ReadAsync();
            return (IReadOnlyList<CalendarTodo>)todos
                .Where(todo => todo.Date == date)
                .OrderByDescending(todo => todo.UpdatedAt)
                .ToList();
        });

    // 새 ID와 수정 시각을 부여한 큰 할 일을 저장합니다.
    public async Task<CalendarTodo> AddAsync(Guid spaceId, SaveCalendarTodoRequest request, Guid? requestId = null) =>
        await _store.ExecuteAsync(async () =>
        {
            var todos = await ReadAsync();
            var todo = new CalendarTodo { Id = Guid.NewGuid() };
            ApplySchedule(todo, request);
            todos.Add(todo);
            await _store.WriteAsync(todos);
            return todo;
        });

    // 기존 큰 할 일의 날짜·내용·마감 정보를 바꾸고 수정 시각을 갱신합니다.
    public async Task<CalendarTodo?> UpdateAsync(Guid spaceId, Guid id, SaveCalendarTodoRequest request, int? expectedVersion = null) =>
        await _store.ExecuteAsync(async () =>
        {
            var todos = await ReadAsync();
            var todo = todos.FirstOrDefault(item => item.Id == id);
            if (todo is null) return null;

            ApplySchedule(todo, request);
            await _store.WriteAsync(todos);
            return todo;
        });

    // 큰 할 일의 완료 상태와 수정 시각을 저장합니다.
    public async Task<CalendarTodo?> SetCompletionAsync(Guid spaceId, Guid id, bool isCompleted, int? expectedVersion = null) =>
        await _store.ExecuteAsync(async () =>
        {
            var todos = await ReadAsync();
            var todo = todos.FirstOrDefault(item => item.Id == id);
            if (todo is null) return null;

            todo.IsCompleted = isCompleted;
            todo.UpdatedAt = DateTimeOffset.UtcNow;
            await _store.WriteAsync(todos);
            return todo;
        });

    // 부모 할 일에 세부 일정을 추가하고 수정 시각을 갱신합니다.
    public async Task<CalendarTodo?> AddSubtaskAsync(Guid spaceId, Guid todoId, SaveCalendarSubtaskRequest request, Guid? requestId = null) =>
        await _store.ExecuteAsync(async () =>
        {
            var todos = await ReadAsync();
            var todo = todos.FirstOrDefault(item => item.Id == todoId);
            if (todo is null) return null;
            if (todo.Subtasks.Count >= 100 || todos.Sum(item => item.Subtasks.Count) >= 20_000)
                throw new CalendarValidationException("세부 할 일 저장 한도에 도달했습니다.");
            var dueDate = request.DueDate ?? todo.Date;
            if (IsAfterParent(dueDate, request.DueTime, todo.Date, todo.DueTime))
                throw new CalendarValidationException("세부 할 일 날짜와 시간은 큰 할 일 마감을 넘을 수 없습니다.");

            todo.Subtasks.Add(new CalendarSubtask
            {
                Id = Guid.NewGuid(),
                Text = request.Text.Trim(),
                DueDate = dueDate,
                DueTime = request.DueTime,
                UpdatedAt = DateTimeOffset.UtcNow
            });
            todo.UpdatedAt = DateTimeOffset.UtcNow;
            await _store.WriteAsync(todos);
            return todo;
        });

    // 부모 ID와 자식 ID가 일치하는 세부 일정의 완료 상태를 바꿉니다.
    public async Task<CalendarTodo?> SetSubtaskCompletionAsync(Guid spaceId, Guid todoId,
        Guid subtaskId,
        bool isCompleted, int? expectedVersion = null) =>
        await _store.ExecuteAsync(async () =>
        {
            var todos = await ReadAsync();
            var todo = todos.FirstOrDefault(item => item.Id == todoId);
            var subtask = todo?.Subtasks.FirstOrDefault(item => item.Id == subtaskId);
            if (todo is null || subtask is null) return null;

            subtask.IsCompleted = isCompleted;
            subtask.UpdatedAt = DateTimeOffset.UtcNow;
            todo.UpdatedAt = DateTimeOffset.UtcNow;
            await _store.WriteAsync(todos);
            return todo;
        });

    // 세부 일정이 실제로 삭제된 경우에만 변경 내용을 기록합니다.
    public async Task<bool> DeleteSubtaskAsync(Guid spaceId, Guid todoId, Guid subtaskId, int? expectedVersion = null) =>
        await _store.ExecuteAsync(async () =>
        {
            var todos = await ReadAsync();
            var todo = todos.FirstOrDefault(item => item.Id == todoId);
            if (todo is null) return false;

            var removed = todo.Subtasks.RemoveAll(item => item.Id == subtaskId) > 0;
            if (removed)
            {
                todo.UpdatedAt = DateTimeOffset.UtcNow;
                await _store.WriteAsync(todos);
            }
            return removed;
        });

    // 큰 할 일을 제거하고 실제 변경이 있을 때만 저장합니다.
    public async Task<bool> DeleteAsync(Guid spaceId, Guid id, int? expectedVersion = null) =>
        await _store.ExecuteAsync(async () =>
        {
            var todos = await ReadAsync();
            var removed = todos.RemoveAll(todo => todo.Id == id) > 0;
            if (removed) await _store.WriteAsync(todos);
            return removed;
        });

    internal static void ApplySchedule(CalendarTodo todo, SaveCalendarTodoRequest request)
    {
        if (request.Date == default || string.IsNullOrWhiteSpace(request.Text))
            throw new CalendarValidationException("일정 날짜와 제목을 입력해 주세요.");
        if (System.Text.Encoding.UTF8.GetByteCount(request.Text) > 1024 ||
            System.Text.Encoding.UTF8.GetByteCount(request.Description ?? "") > 16 * 1024)
            throw new CalendarValidationException("일정 제목은 1KB, 설명은 16KB를 넘을 수 없습니다.");
        if (request.ColorKey is not null and not ("blue" or "orange" or "green" or "purple" or "pink"))
            throw new CalendarValidationException("지원하지 않는 일정 색상입니다.");

        var hasTime = request.HasTime ?? todo.HasTime;
        var dueTime = hasTime ? request.DueTime ?? todo.DueTime : AllDayEnd;
        var startTime = hasTime ? (request.HasStartTimeField ? request.StartTime : todo.StartTime) : null;
        if (startTime is { } start && start > dueTime)
            throw new CalendarValidationException("시작 시간은 종료 시간보다 늦을 수 없습니다.");
        if (todo.Subtasks.Any(child => IsAfterParent(child.DueDate, child.DueTime, request.Date, dueTime)))
            throw new CalendarValidationException("큰 할 일 마감은 세부 할 일보다 빠를 수 없습니다.");

        todo.Date = request.Date;
        todo.Text = request.Text.Trim();
        todo.Description = request.Description ?? todo.Description;
        todo.ColorKey = request.ColorKey ?? todo.ColorKey;
        todo.HasTime = hasTime;
        todo.StartTime = startTime;
        todo.DueTime = dueTime;
        todo.UpdatedAt = DateTimeOffset.UtcNow;
    }

    internal static bool IsAfterParent(DateOnly childDate, TimeOnly childTime, DateOnly date, TimeOnly time) =>
        childDate > date || (childDate == date && childTime > time);

    // 구버전 JSON에서 누락된 세부 일정 필드를 기본값으로 보정합니다.
    private async Task<List<CalendarTodo>> ReadAsync()
    {
        var todos = await _store.ReadAsync();
        foreach (var todo in todos)
        {
            todo.Subtasks ??= [];
            foreach (var subtask in todo.Subtasks.Where(item => item.DueDate == default))
                subtask.DueDate = todo.Date;
        }
        return todos;
    }
}
