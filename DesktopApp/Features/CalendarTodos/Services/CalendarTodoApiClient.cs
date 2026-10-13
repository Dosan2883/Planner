using System.Net.Http;
using System.Net.Http.Json;
using Planner.Desktop.Features.CalendarTodos.Models;

namespace Planner.Desktop.Features.CalendarTodos.Services;

public sealed class CalendarTodoApiClient(HttpClient httpClient) : ICalendarTodoApiClient
{
    // 전체 할 일과 날짜별 할 일을 조회하고 JSON 응답을 모델로 변환합니다.
    public async Task<IReadOnlyList<CalendarTodo>> GetAllAsync() =>
        await httpClient.GetFromJsonAsync<List<CalendarTodo>>("api/calendar-todos") ?? [];

    public async Task<IReadOnlyList<CalendarTodo>> GetByDateAsync(DateOnly date) =>
        await httpClient.GetFromJsonAsync<List<CalendarTodo>>($"api/calendar-todos?date={date:yyyy-MM-dd}") ?? [];

    // 큰 할 일 생성 및 완료 상태 변경 요청을 보냅니다.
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

    // 큰 할 일에 세부 할 일을 추가하거나 해당 항목의 완료 상태를 변경합니다.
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

    // 세부 할 일 또는 큰 할 일을 서버에서 삭제합니다.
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
