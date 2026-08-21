using Planner.SyncServer.Dtos;
using Planner.SyncServer.Repositories;

namespace Planner.SyncServer.Endpoints;

public static class CalendarTodoEndpoints
{
    public static IEndpointRouteBuilder MapCalendarTodoEndpoints(this IEndpointRouteBuilder routes)
    {
        var todos = routes.MapGroup("/api/calendar-todos");

        todos.MapGet("/", async (string? date, ICalendarTodoRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(date))
                return Results.Ok(await repository.GetAllAsync());

            if (!DateOnly.TryParse(date, out var selectedDate))
                return Results.BadRequest(new { message = "날짜는 yyyy-MM-dd 형식으로 보내주세요." });

            return Results.Ok(await repository.GetByDateAsync(selectedDate));
        });

        todos.MapPost("/", async (SaveCalendarTodoRequest request, ICalendarTodoRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(request.Text))
                return Results.BadRequest(new { message = "할 일을 입력해 주세요." });

            var todo = await repository.AddAsync(
                request.Date,
                request.Text,
                request.DueTime ?? new TimeOnly(23, 59));
            return Results.Created($"/api/calendar-todos/{todo.Id}", todo);
        });

        todos.MapPut("/{id:guid}", async (Guid id, SaveCalendarTodoRequest request, ICalendarTodoRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(request.Text))
                return Results.BadRequest(new { message = "할 일을 입력해 주세요." });

            var current = await repository.GetByIdAsync(id);
            if (current is null) return Results.NotFound();

            var dueTime = request.DueTime ?? current.DueTime;
            if (current.Subtasks.Any(subtask => IsAfterParent(
                    subtask.DueDate,
                    subtask.DueTime,
                    request.Date,
                    dueTime)))
                return Results.BadRequest(new { message = "큰 할 일 마감은 세부 할 일보다 빠를 수 없습니다." });

            var todo = await repository.UpdateAsync(id, request.Date, request.Text, dueTime);
            return todo is null ? Results.NotFound() : Results.Ok(todo);
        });

        todos.MapPut("/{id:guid}/completion", async (
            Guid id,
            SetCompletionRequest request,
            ICalendarTodoRepository repository) =>
        {
            var todo = await repository.SetCompletionAsync(id, request.IsCompleted);
            return todo is null ? Results.NotFound() : Results.Ok(todo);
        });

        todos.MapPost("/{id:guid}/subtasks", async (
            Guid id,
            SaveCalendarSubtaskRequest request,
            ICalendarTodoRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(request.Text))
                return Results.BadRequest(new { message = "세부 할 일을 입력해 주세요." });

            var parent = await repository.GetByIdAsync(id);
            if (parent is null) return Results.NotFound();
            var dueDate = request.DueDate ?? parent.Date;
            if (IsAfterParent(dueDate, request.DueTime, parent.Date, parent.DueTime))
                return Results.BadRequest(new { message = "세부 할 일 날짜와 시간은 큰 할 일 마감을 넘을 수 없습니다." });

            var todo = await repository.AddSubtaskAsync(
                id,
                request.Text,
                dueDate,
                request.DueTime);
            return Results.Ok(todo);
        });

        todos.MapPut("/{id:guid}/subtasks/{subtaskId:guid}/completion", async (
            Guid id,
            Guid subtaskId,
            SetCompletionRequest request,
            ICalendarTodoRepository repository) =>
        {
            var todo = await repository.SetSubtaskCompletionAsync(id, subtaskId, request.IsCompleted);
            return todo is null ? Results.NotFound() : Results.Ok(todo);
        });

        todos.MapDelete("/{id:guid}/subtasks/{subtaskId:guid}", async (
            Guid id,
            Guid subtaskId,
            ICalendarTodoRepository repository) =>
            await repository.DeleteSubtaskAsync(id, subtaskId)
                ? Results.NoContent()
                : Results.NotFound());

        todos.MapDelete("/{id:guid}", async (Guid id, ICalendarTodoRepository repository) =>
            await repository.DeleteAsync(id) ? Results.NoContent() : Results.NotFound());

        return routes;
    }

    private static bool IsAfterParent(
        DateOnly childDate,
        TimeOnly childTime,
        DateOnly parentDate,
        TimeOnly parentTime) =>
        childDate > parentDate || (childDate == parentDate && childTime > parentTime);
}
