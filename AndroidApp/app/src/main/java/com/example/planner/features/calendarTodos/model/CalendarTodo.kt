package com.example.planner.features.calendarTodos.model

data class CalendarTodo(
    val id: String,
    val date: String,
    val text: String,
    val dueTime: String,
    val isCompleted: Boolean,
    val subtasks: List<CalendarSubtask>,
    val updatedAt: String
)
