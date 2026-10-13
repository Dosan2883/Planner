namespace Planner.SyncServer.Dtos;

// 세부 일정 생성 요청에서 받을 내용과 선택적 날짜·필수 마감 시각입니다.
public sealed class SaveCalendarSubtaskRequest
{
    public string Text { get; set; } = string.Empty;
    public DateOnly? DueDate { get; set; }
    public TimeOnly DueTime { get; set; }
}
