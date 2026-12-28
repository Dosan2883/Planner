using Planner.SyncServer.Models;
using Planner.SyncServer.Storage;

namespace Planner.SyncServer.Repositories;

// JSON 메모 목록의 읽기·수정·쓰기를 직렬화합니다.
public sealed class JsonNoteRepository : INoteRepository
{
    private readonly JsonListStore<Note> _store;

    public JsonNoteRepository(IObjectStore objectStore) =>
        _store = new JsonListStore<Note>(objectStore, "notes.json");

    // 저장된 메모를 최근 수정 순으로 반환합니다.
    public async Task<Note?> GetAsync(Guid spaceId, Guid id) =>
        (await GetAllAsync(spaceId)).FirstOrDefault(item => item.Id == id);

    public async Task<IReadOnlyList<Note>> GetAllAsync(Guid spaceId, DateTimeOffset? updatedAfter = null)
    {
        return await _store.ExecuteAsync(async () =>
        {
            var notes = await _store.ReadAsync();
            return (IReadOnlyList<Note>)notes.OrderByDescending(note => note.UpdatedAt).ToList();
        });
    }

    // 새 메모에 ID와 UTC 수정 시각을 부여해 저장합니다.
    public async Task<Note> AddAsync(Guid spaceId, string text, Guid? requestId = null)
    {
        return await _store.ExecuteAsync(async () =>
        {
            var notes = await _store.ReadAsync();
            if (requestId is { } id && notes.FirstOrDefault(note => note.Id == id) is { } existing)
                return existing;
            var note = new Note
            {
                Id = requestId ?? Guid.NewGuid(),
                Text = text,
                UpdatedAt = DateTimeOffset.UtcNow
            };
            notes.Add(note);
            await _store.WriteAsync(notes);
            return note;
        });
    }

    // 기존 메모의 내용과 수정 시각을 갱신합니다.
    public async Task<Note?> UpdateAsync(Guid spaceId, Guid id, string text, int? expectedVersion = null)
    {
        return await _store.ExecuteAsync(async () =>
        {
            var notes = await _store.ReadAsync();
            var note = notes.FirstOrDefault(item => item.Id == id);
            if (note is null) return null;

            note.Text = text;
            note.UpdatedAt = DateTimeOffset.UtcNow;
            await _store.WriteAsync(notes);
            return note;
        });
    }

    // 지정 ID의 메모를 제거하고 실제 변경이 있을 때 저장합니다.
    public async Task<bool> DeleteAsync(Guid spaceId, Guid id, int? expectedVersion = null)
    {
        return await _store.ExecuteAsync(async () =>
        {
            var notes = await _store.ReadAsync();
            var removed = notes.RemoveAll(note => note.Id == id) > 0;
            if (removed) await _store.WriteAsync(notes);
            return removed;
        });
    }
}
