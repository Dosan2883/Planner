using Planner.Desktop.Features.Notes.Models;

namespace Planner.Desktop.Features.Notes.Services;

public interface INoteApiClient
{
    Task<IReadOnlyList<Note>> GetAllAsync();
    Task<Note> AddAsync(string text);
    Task DeleteAsync(Guid id);
}

