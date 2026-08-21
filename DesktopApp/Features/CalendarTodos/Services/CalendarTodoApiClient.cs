using System.Net.Http;
using System.Net.Http.Json;
using Planner.Desktop.Features.CalendarTodos.Models;

namespace Planner.Desktop.Features.CalendarTodos.Services;

public sealed class CalendarTodoApiClient(HttpClient httpClient) : ICalendarTodoApiClient
{
    public async Task<IReadOnlyList<CalendarTodo>> GetAllAsync() =>
        await httpClient.GetFromJsonAsync<List<CalendarTodo>>("api/calendar-todos") ?? [];

    public async Task<IReadOnlyList<CalendarTodo>> GetByDateAsync(DateOnly date) =>
        await httpClient.GetFromJsonAsync<List<CalendarTodo>>($"api/calendar-todos?date={date:yyyy-MM-dd}") ?? [];

    public async Task<CalendarTodo> AddAsync(DateOnly date, string text, TimeOnly dueTime)
    {
        var response = await httpClient.PostAsJsonAsync("api/calendar-todos", new { date, text, dueTime });
        response.EnsureSuccessStatusCode();
        return (await response.Content.ReadFromJsonAsync<CalendarTodo>())!;
    }

    public async Task<CalendarTodo> SetCompletionAsync(Guid id, bool isCompleted)
    {
        var response = await httpClient.PutAsJsonAsync(
            $"api/calendar-todos/{id}/completion",
            new { isCompleted });
        response.EnsureSuccessStatusCode();
        return (await response.Content.ReadFromJsonAsync<CalendarTodo>())!;
    }

    public async Task<CalendarTodo> AddSubtaskAsync(
        Guid todoId,
        string text,
        DateOnly dueDate,
        TimeOnly dueTime)
    {
        var response = await httpClient.PostAsJsonAsync(
            $"api/calendar-todos/{todoId}/subtasks",
            new { text, dueDate, dueTime });
        response.EnsureSuccessStatusCode();
        return (await response.Content.ReadFromJsonAsync<CalendarTodo>())!;
    }

    public async Task<CalendarTodo> SetSubtaskCompletionAsync(
        Guid todoId,
        Guid subtaskId,
        bool isCompleted)
    {
        var response = await httpClient.PutAsJsonAsync(
            $"api/calendar-todos/{todoId}/subtasks/{subtaskId}/completion",
            new { isCompleted });
        response.EnsureSuccessStatusCode();
        return (await response.Content.ReadFromJsonAsync<CalendarTodo>())!;
    }

    public async Task DeleteSubtaskAsync(Guid todoId, Guid subtaskId)
    {
        var response = await httpClient.DeleteAsync(
            $"api/calendar-todos/{todoId}/subtasks/{subtaskId}");
        response.EnsureSuccessStatusCode();
    }

    public async Task DeleteAsync(Guid id)
    {
        var response = await httpClient.DeleteAsync($"api/calendar-todos/{id}");
        response.EnsureSuccessStatusCode();
    }
}
