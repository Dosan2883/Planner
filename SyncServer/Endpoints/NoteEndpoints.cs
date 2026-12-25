using Planner.SyncServer.Dtos;
using Planner.SyncServer.Repositories;

namespace Planner.SyncServer.Endpoints;

public static class NoteEndpoints
{
    // 메모 목록 조회, 생성, 수정, 삭제 경로를 등록합니다.
    public static IEndpointRouteBuilder MapNoteEndpoints(this IEndpointRouteBuilder routes)
    {
        var notes = routes.MapGroup("/api/notes");

        // 저장된 메모 전체를 최신 수정 순으로 조회합니다.
        notes.MapGet("/", async (INoteRepository repository) =>
            Results.Ok(await repository.GetAllAsync()));

        // 빈 내용은 거부하고 새 메모를 생성합니다.
        notes.MapPost("/", async (SaveNoteRequest request, HttpRequest http, INoteRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(request.Text))
                return Results.BadRequest(new { message = "메모를 입력해 주세요." });

            Guid? requestId = null;
            if (http.Headers.TryGetValue("Idempotency-Key", out var key))
            {
                if (!Guid.TryParseExact(key.ToString(), "D", out var parsed) || parsed == Guid.Empty)
                    return Results.BadRequest(new { message = "메모 저장 요청 식별자가 올바르지 않습니다." });
                requestId = parsed;
            }
            var note = await repository.AddAsync(request.Text, requestId);
            return Results.Created($"/api/notes/{note.Id}", note);
        });

        // 기존 메모의 내용을 갱신하고 ID가 없으면 찾을 수 없음으로 응답합니다.
        notes.MapPut("/{id:guid}", async (Guid id, SaveNoteRequest request, INoteRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(request.Text))
                return Results.BadRequest(new { message = "메모를 입력해 주세요." });

            var note = await repository.UpdateAsync(id, request.Text);
            return note is null ? Results.NotFound() : Results.Ok(note);
        });

        // 지정한 메모를 삭제하고 삭제할 항목이 없으면 찾을 수 없음으로 응답합니다.
        notes.MapDelete("/{id:guid}", async (Guid id, INoteRepository repository) =>
            await repository.DeleteAsync(id) ? Results.NoContent() : Results.NotFound());

        return routes;
    }
}
