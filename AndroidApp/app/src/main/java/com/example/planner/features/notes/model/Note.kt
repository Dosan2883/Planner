package com.example.planner.features.notes.model

// 서버 메모의 고유 ID, 내용, 마지막 수정 시각을 담습니다.
data class Note(
    val id: String,
    val text: String,
    val updatedAt: String,
    val version: Int? = null
)

