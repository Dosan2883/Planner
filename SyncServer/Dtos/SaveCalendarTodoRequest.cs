namespace Planner.SyncServer.Dtos;

// 달력 큰 할 일 생성·수정 요청에서 받을 날짜, 내용, 마감 데이터입니다.
public sealed class SaveCalendarTodoRequest
{
    public int? ExpectedVersion { get; set; }
    public DateOnly Date { get; set; }
    public string Text { get; set; } = string.Empty;
    public TimeOnly? DueTime { get; set; }
    public string? Description { get; set; }
    public string? ColorKey { get; set; }
    public bool? HasTime { get; set; }

    private TimeOnly? _startTime;
    public TimeOnly? StartTime
    {
        get => _startTime;
        init
        {
            _startTime = value;
            HasStartTimeField = true;
        }
    }

    [System.Text.Json.Serialization.JsonIgnore]
    public bool HasStartTimeField { get; private set; }
}
