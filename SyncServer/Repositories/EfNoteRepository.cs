using Microsoft.EntityFrameworkCore;
using Planner.SyncServer.Data;
using Planner.SyncServer.Models;

namespace Planner.SyncServer.Repositories;

public sealed class EfNoteRepository(PlannerDb db, RelationalWrites writes) : INoteRepository
{
    public Task<Note?> GetAsync(Guid spaceId, Guid id) =>
        db.Notes.AsNoTracking()
            .SingleOrDefaultAsync(x => x.SpaceId == spaceId && x.Id == id && x.DeletedAt == null);

    public async Task<IReadOnlyList<Note>> GetAllAsync(Guid spaceId, DateTimeOffset? updatedAfter = null)
    {
        var notes = db.Notes.AsNoTracking().Where(note => note.SpaceId == spaceId);
        notes = updatedAfter is { } since
            ? notes.Where(note => note.UpdatedAt > since)
            : notes.Where(note => note.DeletedAt == null);
        return await notes.OrderByDescending(note => note.UpdatedAt).ThenBy(note => note.Id).ToListAsync();
    }

    public Task<Note> AddAsync(Guid spaceId, string text, Guid? requestId = null) =>
        writes.RunAsync(spaceId, async () =>
        {
            if (await db.Notes.CountAsync(x => x.SpaceId == spaceId && x.DeletedAt == null) >= 2_000)
                throw new SpaceQuotaException();
            var note = new Note { Id = Guid.NewGuid(), SpaceId = spaceId, Text = text, UpdatedAt = DateTimeOffset.UtcNow };
            db.Notes.Add(note);
            return note;
        }, "notes", requestId);

    public Task<Note?> UpdateAsync(Guid spaceId, Guid id, string text, int? expectedVersion = null) =>
        ChangeAsync(spaceId, id, expectedVersion, note => note.Text = text);

    public async Task<bool> DeleteAsync(Guid spaceId, Guid id, int? expectedVersion = null) =>
        await ChangeAsync(spaceId, id, expectedVersion, note => note.DeletedAt = DateTimeOffset.UtcNow) is not null;

    private Task<Note?> ChangeAsync(Guid spaceId, Guid id, int? expectedVersion, Action<Note> change) =>
        writes.RunAsync<Note?>(spaceId, async () =>
        {
            var note = await db.Notes.SingleOrDefaultAsync(x => x.SpaceId == spaceId && x.Id == id && x.DeletedAt == null);
            if (note is null) return null;
            RelationalWrites.RequireVersion(expectedVersion, note.Version, note);
            change(note);
            note.Version++;
            note.UpdatedAt = DateTimeOffset.UtcNow;
            if (note.DeletedAt is not null) note.Text = "";
            return note;
        });
}
