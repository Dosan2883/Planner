using System.Text;
using Planner.SyncServer.Auth;
using Planner.SyncServer.Dtos;
using Planner.SyncServer.Repositories;

namespace Planner.SyncServer.Endpoints;

public static class NoteEndpoints
{
    // 메모 목록 조회, 생성, 수정, 삭제 경로를 등록합니다.
    public static IEndpointRouteBuilder MapNoteEndpoints(this IEndpointRouteBuilder routes, bool multiUser)
    {
        var notes = routes.MapGroup("/api/notes");
        if (multiUser) notes.WithMetadata(new DeviceAccess());

        notes.MapGet("/{id:guid}", (Guid id, HttpContext context, INoteRepository repository) =>
            DataRequest.ReadSnapshotAsync(context, () => repository.GetAsync(DeviceIdentity.Space(context), id), notFoundIfNull: true));

        // 저장된 메모 전체를 최신 수정 순으로 조회합니다.
        notes.MapGet("/", (HttpContext context, DateTimeOffset? updatedAfter, INoteRepository repository) =>
            DataRequest.ReadSnapshotAsync(context, () => repository.GetAllAsync(DeviceIdentity.Space(context), updatedAfter)));

        // 빈 내용은 거부하고 새 메모를 생성합니다.
        notes.MapPost("/", async (SaveNoteRequest request, HttpContext context, INoteRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(request.Text))
                return Results.BadRequest(new { message = "메모를 입력해 주세요." });
            if (multiUser && Encoding.UTF8.GetByteCount(request.Text) > 100 * 1024)
                return Results.BadRequest(new { message = "공용 서버에서는 메모를 최대 100KB까지 저장할 수 있습니다." });

            if (!DataRequest.TryCreationKey(context.Request, out var requestId)) return DataRequest.InvalidKey();
            var note = await repository.AddAsync(DeviceIdentity.Space(context), request.Text, requestId);
            return Results.Created($"/api/notes/{note.Id}", note);
        });

        // 기존 메모의 내용을 갱신하고 ID가 없으면 찾을 수 없음으로 응답합니다.
        notes.MapPut("/{id:guid}", async (Guid id, SaveNoteRequest request, HttpContext context, INoteRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(request.Text))
                return Results.BadRequest(new { message = "메모를 입력해 주세요." });
            if (multiUser && Encoding.UTF8.GetByteCount(request.Text) > 100 * 1024)
                return Results.BadRequest(new { message = "공용 서버에서는 메모를 최대 100KB까지 저장할 수 있습니다." });

            var note = await repository.UpdateAsync(DeviceIdentity.Space(context), id, request.Text,
                DataRequest.Version(context.Request, request.ExpectedVersion));
            return note is null ? Results.NotFound() : Results.Ok(note);
        });

        // 지정한 메모를 삭제하고 삭제할 항목이 없으면 찾을 수 없음으로 응답합니다.
        notes.MapDelete("/{id:guid}", async (Guid id, HttpContext context, INoteRepository repository) =>
            await repository.DeleteAsync(DeviceIdentity.Space(context), id, DataRequest.Version(context.Request)) ? Results.NoContent() : Results.NotFound());

        return routes;
    }
}
