using Planner.SyncServer.Dtos;
using Planner.SyncServer.Repositories;
using System.Globalization;

namespace Planner.SyncServer.Endpoints;

public static class CalendarTodoEndpoints
{
    // 큰 할 일과 세부 일정의 조회·생성·수정·완료·삭제 API를 등록합니다.
    public static IEndpointRouteBuilder MapCalendarTodoEndpoints(this IEndpointRouteBuilder routes)
    {
        var todos = routes.MapGroup("/api/calendar-todos");

        // 날짜가 없으면 전체를, 날짜가 있으면 해당 날짜 일정만 반환합니다.
        todos.MapGet("/", async (string? date, ICalendarTodoRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(date))
                return Results.Ok(await repository.GetAllAsync());

            if (!DateOnly.TryParseExact(date, "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out var selectedDate))
                return Results.BadRequest(new { message = "날짜는 yyyy-MM-dd 형식으로 보내주세요." });

            return Results.Ok(await repository.GetByDateAsync(selectedDate));
        });

        // 내용이 있는 새 큰 할 일을 만들고 마감 시간이 비어 있으면 하루 끝으로 설정합니다.
        todos.MapPost("/", async (SaveCalendarTodoRequest request, ICalendarTodoRepository repository) =>
        {
            try
            {
                var todo = await repository.AddAsync(request);
                return Results.Created($"/api/calendar-todos/{todo.Id}", todo);
            }
            catch (CalendarValidationException error) { return Invalid(error); }
        });

        // 큰 할 일을 수정하되 이미 존재하는 세부 일정의 마감보다 부모 마감이 앞서지 않게 합니다.
        todos.MapPut("/{id:guid}", async (Guid id, SaveCalendarTodoRequest request, ICalendarTodoRepository repository) =>
        {
            try
            {
                var todo = await repository.UpdateAsync(id, request);
                return todo is null ? Results.NotFound() : Results.Ok(todo);
            }
            catch (CalendarValidationException error) { return Invalid(error); }
        });

        // 큰 할 일의 완료 여부를 저장합니다.
        todos.MapPut("/{id:guid}/completion", async (
            Guid id,
            SetCompletionRequest request,
            ICalendarTodoRepository repository) =>
        {
            var todo = await repository.SetCompletionAsync(id, request.IsCompleted);
            return todo is null ? Results.NotFound() : Results.Ok(todo);
        });

        // 부모 마감 안에 들어오는 세부 일정을 검증한 뒤 생성합니다.
        todos.MapPost("/{id:guid}/subtasks", async (
            Guid id,
            SaveCalendarSubtaskRequest request,
            ICalendarTodoRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(request.Text))
                return Results.BadRequest(new { message = "세부 할 일을 입력해 주세요." });

            try
            {
                var todo = await repository.AddSubtaskAsync(id, request);
                return todo is null ? Results.NotFound() : Results.Ok(todo);
            }
            catch (CalendarValidationException error) { return Invalid(error); }
        });

        // 특정 부모의 세부 일정 완료 상태를 변경합니다.
        todos.MapPut("/{id:guid}/subtasks/{subtaskId:guid}/completion", async (
            Guid id,
            Guid subtaskId,
            SetCompletionRequest request,
            ICalendarTodoRepository repository) =>
        {
            var todo = await repository.SetSubtaskCompletionAsync(id, subtaskId, request.IsCompleted);
            return todo is null ? Results.NotFound() : Results.Ok(todo);
        });

        // 지정한 세부 일정만 삭제하고 부모가 없거나 항목이 없으면 찾을 수 없음으로 응답합니다.
        todos.MapDelete("/{id:guid}/subtasks/{subtaskId:guid}", async (
            Guid id,
            Guid subtaskId,
            ICalendarTodoRepository repository) =>
            await repository.DeleteSubtaskAsync(id, subtaskId)
                ? Results.NoContent()
                : Results.NotFound());

        // 큰 할 일을 삭제합니다. 하위 세부 일정도 부모 데이터와 함께 제거됩니다.
        todos.MapDelete("/{id:guid}", async (Guid id, ICalendarTodoRepository repository) =>
            await repository.DeleteAsync(id) ? Results.NoContent() : Results.NotFound());

        return routes;
    }

    private static IResult Invalid(CalendarValidationException error) =>
        Results.BadRequest(new { message = error.Message });
}
