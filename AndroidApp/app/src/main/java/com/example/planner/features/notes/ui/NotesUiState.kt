package com.example.planner.features.notes.ui

import com.example.planner.features.notes.model.Note

enum class MemoSaveStatus {
    SAVED,
    SAVING,
    FAILED,
    UNSAVED
}

// 메모 화면의 목록, 선택 ID, 편집 저장 상태를 보관합니다.
data class NotesUiState(
    val notes: List<Note> = emptyList(),
    val selectedNoteId: String? = null,
    val saveStatus: MemoSaveStatus = MemoSaveStatus.SAVED,
    val status: String = "서버 연결 대기 중",
    val hasSynced: Boolean = false,
    val isLoading: Boolean = false
)

