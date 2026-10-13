namespace Planner.Desktop.Features.Notes.Models;

// 서버와 데스크톱 메모 화면에서 함께 사용하는 메모 데이터 모델입니다.
public sealed class Note
{
    public Guid Id { get; set; }
    public string Text { get; set; } = string.Empty;
    public DateTimeOffset UpdatedAt { get; set; }
}

