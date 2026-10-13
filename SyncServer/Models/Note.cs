namespace Planner.SyncServer.Models;

// 서버에 저장되는 메모 내용과 고유 ID·수정 시각을 나타냅니다.
public sealed class Note
{
    public Guid Id { get; init; }
    public string Text { get; set; } = string.Empty;
    public DateTimeOffset UpdatedAt { get; set; }
}

