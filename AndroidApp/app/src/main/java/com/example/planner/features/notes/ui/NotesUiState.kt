package com.example.planner.features.notes.ui

import com.example.planner.features.notes.model.Note

// 메모 화면의 목록과 동기화 메시지·로딩 상태를 보관합니다.
data class NotesUiState(
    val notes: List<Note> = emptyList(),
    val status: String = "서버 연결 대기 중",
    val isLoading: Boolean = false
)
