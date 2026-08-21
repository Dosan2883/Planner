using System.Net.Http;
using System.Net.Http.Json;
using Planner.Desktop.Features.Notes.Models;

namespace Planner.Desktop.Features.Notes.Services;

public sealed class NoteApiClient(HttpClient httpClient) : INoteApiClient
{
    public async Task<IReadOnlyList<Note>> GetAllAsync() =>
        await httpClient.GetFromJsonAsync<List<Note>>("api/notes") ?? [];

    public async Task<Note> AddAsync(string text)
    {
        var response = await httpClient.PostAsJsonAsync("api/notes", new { text });
        response.EnsureSuccessStatusCode();
        return (await response.Content.ReadFromJsonAsync<Note>())!;
    }

    public async Task DeleteAsync(Guid id)
    {
        var response = await httpClient.DeleteAsync($"api/notes/{id}");
        response.EnsureSuccessStatusCode();
    }
}
