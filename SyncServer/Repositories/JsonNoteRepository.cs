using System.Text.Json;
using Planner.SyncServer.Models;
using Planner.SyncServer.Storage;

namespace Planner.SyncServer.Repositories;

// R2의 JSON 메모 목록을 관리하고 세마포어로 읽기·수정·쓰기를 직렬화합니다.
public sealed class JsonNoteRepository : INoteRepository
{
    private const string ObjectKey = "notes.json";
    private readonly IR2ObjectStore _objectStore;
    private readonly SemaphoreSlim _gate = new(1, 1);
    private readonly JsonSerializerOptions _jsonOptions = new() { WriteIndented = true };

    public JsonNoteRepository(IR2ObjectStore objectStore) => _objectStore = objectStore;

    // 저장된 메모를 최근 수정 순으로 반환합니다.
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

    // 새 메모에 ID와 UTC 수정 시각을 부여해 저장합니다.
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

    // 기존 메모의 내용과 수정 시각을 갱신합니다.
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

    // 지정 ID의 메모를 제거하고 실제 변경이 있을 때 저장합니다.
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

    // R2에서 메모 JSON을 읽고 객체가 없으면 빈 목록을 돌려줍니다.
    private async Task<List<Note>> ReadAsync()
    {
        var content = await _objectStore.GetAsync(ObjectKey);
        return content is null
            ? []
            : JsonSerializer.Deserialize<List<Note>>(content, _jsonOptions) ?? [];
    }

    // 메모 목록 전체를 JSON으로 직렬화해 R2에 기록합니다.
    private async Task WriteAsync(List<Note> notes)
    {
        await _objectStore.PutAsync(ObjectKey, JsonSerializer.Serialize(notes, _jsonOptions));
    }
}
