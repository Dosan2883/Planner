namespace Planner.SyncServer.Dtos;

// 메모 생성·수정 API에서 전달받는 메모 내용입니다.
public sealed record SaveNoteRequest(string Text, int? ExpectedVersion = null);

