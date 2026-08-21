using Planner.SyncServer.Models;

namespace Planner.SyncServer.Repositories;

public interface INoteRepository
{
    Task<IReadOnlyList<Note>> GetAllAsync();
    Task<Note> AddAsync(string text);
    Task<Note?> UpdateAsync(Guid id, string text);
    Task<bool> DeleteAsync(Guid id);
}

