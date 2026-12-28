package com.example.planner.features.calendarTodos.model

// 서버와 주고받는 큰 할 일 및 그 하위 세부 일정의 원본 데이터입니다.
data class CalendarTodo(
    val id: String,
    val date: String,
    val text: String,
    val dueTime: String,
    val isCompleted: Boolean,
    val subtasks: List<CalendarSubtask>,
    val updatedAt: String,
    val version: Int? = null,
    val description: String = "",
    val colorKey: String = "blue",
    val hasTime: Boolean = true,
    val startTime: String? = null
)

