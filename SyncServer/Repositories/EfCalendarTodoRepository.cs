using Microsoft.EntityFrameworkCore;
using Planner.SyncServer.Data;
using Planner.SyncServer.Dtos;
using Planner.SyncServer.Models;

namespace Planner.SyncServer.Repositories;

public sealed class EfCalendarTodoRepository(PlannerDb db, RelationalWrites writes) : ICalendarTodoRepository
{
    public Task<CalendarTodo?> GetAsync(Guid spaceId, Guid id) =>
        db.Todos.AsNoTracking().Include(x => x.Subtasks)
            .SingleOrDefaultAsync(x => x.SpaceId == spaceId && x.Id == id && x.DeletedAt == null);

    public Task<IReadOnlyList<CalendarTodo>> GetAllAsync(Guid spaceId, DateTimeOffset? updatedAfter = null) =>
        ListAsync(spaceId, null, updatedAfter);

    public Task<IReadOnlyList<CalendarTodo>> GetByDateAsync(Guid spaceId, DateOnly date, DateTimeOffset? updatedAfter = null) =>
        ListAsync(spaceId, date, updatedAfter);

    private async Task<IReadOnlyList<CalendarTodo>> ListAsync(Guid spaceId, DateOnly? date, DateTimeOffset? updatedAfter)
    {
        var todos = db.Todos.AsNoTracking().Where(x => x.SpaceId == spaceId);
        if (date is { } day) todos = todos.Where(x => x.Date == day);
        todos = updatedAfter is { } since ? todos.Where(x => x.UpdatedAt > since) : todos.Where(x => x.DeletedAt == null);
        return await todos.Include(x => x.Subtasks).AsSplitQuery().OrderBy(x => x.Date)
            .ThenByDescending(x => x.UpdatedAt).ThenBy(x => x.Id).ToListAsync();
    }

    public Task<CalendarTodo> AddAsync(Guid spaceId, SaveCalendarTodoRequest request, Guid? requestId = null) =>
        writes.RunAsync(spaceId, async () =>
        {
            if (await db.Todos.CountAsync(x => x.SpaceId == spaceId && x.DeletedAt == null) >= 5_000)
                throw new SpaceQuotaException();
            var todo = new CalendarTodo { Id = Guid.NewGuid(), SpaceId = spaceId };
            JsonCalendarTodoRepository.ApplySchedule(todo, request);
            db.Todos.Add(todo);
            return todo;
        }, "todos", requestId);

    public Task<CalendarTodo?> UpdateAsync(Guid spaceId, Guid id, SaveCalendarTodoRequest request, int? expectedVersion = null) =>
        ChangeAsync(spaceId, id, expectedVersion, todo =>
        {
            JsonCalendarTodoRepository.ApplySchedule(todo, request);
            return true;
        });

    public Task<CalendarTodo?> SetCompletionAsync(Guid spaceId, Guid id, bool isCompleted, int? expectedVersion = null) =>
        ChangeAsync(spaceId, id, expectedVersion, todo =>
        {
            todo.IsCompleted = isCompleted;
            return true;
        });

    public Task<CalendarTodo?> AddSubtaskAsync(Guid spaceId, Guid todoId, SaveCalendarSubtaskRequest request, Guid? requestId = null) =>
        ChangeAsync(spaceId, todoId, null, todo =>
        {
            if (todo.Subtasks.Count >= 100)
                throw new CalendarValidationException("일정당 세부 할 일은 100개까지 저장할 수 있습니다.");
            var date = request.DueDate ?? todo.Date;
            if (JsonCalendarTodoRepository.IsAfterParent(date, request.DueTime, todo.Date, todo.DueTime))
                throw new CalendarValidationException("세부 할 일 날짜와 시간은 큰 할 일 마감을 넘을 수 없습니다.");
            todo.Subtasks.Add(new CalendarSubtask
            {
                Id = Guid.NewGuid(), SpaceId = spaceId, TodoId = todoId, Text = request.Text.Trim(),
                DueDate = date, DueTime = request.DueTime, UpdatedAt = DateTimeOffset.UtcNow
            });
            return true;
        }, creatingSubtask: true, requestId);

    public Task<CalendarTodo?> SetSubtaskCompletionAsync(Guid spaceId, Guid todoId, Guid subtaskId,
        bool isCompleted, int? expectedVersion = null) =>
        ChangeAsync(spaceId, todoId, expectedVersion, todo =>
        {
            var subtask = todo.Subtasks.Find(x => x.Id == subtaskId);
            if (subtask is null) return false;
            subtask.IsCompleted = isCompleted;
            subtask.UpdatedAt = DateTimeOffset.UtcNow;
            return true;
        }, subtaskId: subtaskId);

    public async Task<bool> DeleteSubtaskAsync(Guid spaceId, Guid todoId, Guid subtaskId, int? expectedVersion = null) =>
        await ChangeAsync(spaceId, todoId, expectedVersion, todo => todo.Subtasks.RemoveAll(x => x.Id == subtaskId) > 0,
            subtaskId: subtaskId) is not null;

    public async Task<bool> DeleteAsync(Guid spaceId, Guid id, int? expectedVersion = null) =>
        await ChangeAsync(spaceId, id, expectedVersion, todo =>
        {
            todo.DeletedAt = DateTimeOffset.UtcNow;
            todo.Text = "";
            todo.Description = "";
            todo.Subtasks.Clear();
            return true;
        }) is not null;

    private Task<CalendarTodo?> ChangeAsync(Guid spaceId, Guid id, int? expectedVersion, Func<CalendarTodo, bool> change,
        bool creatingSubtask = false, Guid? requestId = null, Guid? subtaskId = null) =>
        writes.RunAsync<CalendarTodo?>(spaceId, async () =>
        {
            var todo = await db.Todos.Include(x => x.Subtasks)
                .SingleOrDefaultAsync(x => x.SpaceId == spaceId && x.Id == id && x.DeletedAt == null);
            if (todo is null || (subtaskId is { } child && !todo.Subtasks.Exists(x => x.Id == child))) return null;
            if (creatingSubtask && await db.Set<CalendarSubtask>().CountAsync(x => x.SpaceId == spaceId) >= 20_000)
                throw new CalendarValidationException("공간의 세부 할 일 저장 한도에 도달했습니다.");
            if (!creatingSubtask) RelationalWrites.RequireVersion(expectedVersion, todo.Version, todo);
            if (!change(todo)) return null;
            todo.Version++;
            todo.UpdatedAt = DateTimeOffset.UtcNow;
            return todo;
        }, creatingSubtask ? $"subtasks/{id:D}" : null, requestId);
}
