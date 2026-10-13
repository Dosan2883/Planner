namespace Planner.SyncServer.Dtos;

// 할 일 또는 세부 일정의 완료 상태 변경 요청입니다.
public sealed class SetCompletionRequest
{
    public bool IsCompleted { get; set; }
}
