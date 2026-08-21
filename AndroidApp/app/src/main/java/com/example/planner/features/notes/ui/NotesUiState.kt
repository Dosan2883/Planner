package com.example.planner.features.notes.ui

import com.example.planner.features.notes.model.Note

data class NotesUiState(
    val notes: List<Note> = emptyList(),
    val status: String = "서버 연결 대기 중",
    val isLoading: Boolean = false
)
