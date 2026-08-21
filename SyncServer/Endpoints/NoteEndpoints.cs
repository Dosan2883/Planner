using Planner.SyncServer.Dtos;
using Planner.SyncServer.Repositories;

namespace Planner.SyncServer.Endpoints;

public static class NoteEndpoints
{
    public static IEndpointRouteBuilder MapNoteEndpoints(this IEndpointRouteBuilder routes)
    {
        var notes = routes.MapGroup("/api/notes");

        notes.MapGet("/", async (INoteRepository repository) =>
            Results.Ok(await repository.GetAllAsync()));

        notes.MapPost("/", async (SaveNoteRequest request, INoteRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(request.Text))
                return Results.BadRequest(new { message = "메모를 입력해 주세요." });

            var note = await repository.AddAsync(request.Text);
            return Results.Created($"/api/notes/{note.Id}", note);
        });

        notes.MapPut("/{id:guid}", async (Guid id, SaveNoteRequest request, INoteRepository repository) =>
        {
            if (string.IsNullOrWhiteSpace(request.Text))
                return Results.BadRequest(new { message = "메모를 입력해 주세요." });

            var note = await repository.UpdateAsync(id, request.Text);
            return note is null ? Results.NotFound() : Results.Ok(note);
        });

        notes.MapDelete("/{id:guid}", async (Guid id, INoteRepository repository) =>
            await repository.DeleteAsync(id) ? Results.NoContent() : Results.NotFound());

        return routes;
    }
}
