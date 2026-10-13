package com.example.planner.features.calendarTodos.model

// 큰 할 일에 포함되는 세부 항목의 마감 시각과 완료 정보를 담습니다.
data class CalendarSubtask(
    val id: String,
    val text: String,
    val dueDate: String,
    val dueTime: String,
    val isCompleted: Boolean,
    val updatedAt: String
)
