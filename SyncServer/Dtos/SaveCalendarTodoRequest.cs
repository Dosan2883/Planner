namespace Planner.SyncServer.Dtos;

// 달력 큰 할 일 생성·수정 요청에서 받을 날짜, 내용, 마감 데이터입니다.
public sealed class SaveCalendarTodoRequest
{
    public DateOnly Date { get; set; }
    public string Text { get; set; } = string.Empty;
    public TimeOnly? DueTime { get; set; }
}
