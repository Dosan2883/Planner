using System.Text.Json;
using Planner.SyncServer.Models;
using Planner.SyncServer.Storage;

namespace Planner.SyncServer.Repositories;

public sealed class JsonNoteRepository : INoteRepository
{
    private const string ObjectKey = "notes.json";
    private readonly IR2ObjectStore _objectStore;
    private readonly SemaphoreSlim _gate = new(1, 1);
    private readonly JsonSerializerOptions _jsonOptions = new() { WriteIndented = true };

    public JsonNoteRepository(IR2ObjectStore objectStore) => _objectStore = objectStore;

    public async Task<IReadOnlyList<Note>> GetAllAsync()
    {
        await _gate.WaitAsync();
        try
        {
            var notes = await ReadAsync();
            return notes.OrderByDescending(note => note.UpdatedAt).ToList();
        }
        finally
        {
            _gate.Release();
        }
    }

    public async Task<Note> AddAsync(string text)
    {
        await _gate.WaitAsync();
        try
        {
            var notes = await ReadAsync();
            var note = new Note
            {
                Id = Guid.NewGuid(),
                Text = text.Trim(),
                UpdatedAt = DateTimeOffset.UtcNow
            };
            notes.Add(note);
            await WriteAsync(notes);
            return note;
        }
        finally
        {
            _gate.Release();
        }
    }

    public async Task<Note?> UpdateAsync(Guid id, string text)
    {
        await _gate.WaitAsync();
        try
        {
            var notes = await ReadAsync();
            var note = notes.FirstOrDefault(item => item.Id == id);
            if (note is null) return null;

            note.Text = text.Trim();
            note.UpdatedAt = DateTimeOffset.UtcNow;
            await WriteAsync(notes);
            return note;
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
            var notes = await ReadAsync();
            var removed = notes.RemoveAll(note => note.Id == id) > 0;
            if (removed) await WriteAsync(notes);
            return removed;
        }
        finally
        {
            _gate.Release();
        }
    }

    private async Task<List<Note>> ReadAsync()
    {
        var content = await _objectStore.GetAsync(ObjectKey);
        return content is null
            ? []
            : JsonSerializer.Deserialize<List<Note>>(content, _jsonOptions) ?? [];
    }

    private async Task WriteAsync(List<Note> notes)
    {
        await _objectStore.PutAsync(ObjectKey, JsonSerializer.Serialize(notes, _jsonOptions));
    }
}
