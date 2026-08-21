package com.example.planner.features.calendarTodos.model

data class CalendarSubtask(
    val id: String,
    val text: String,
    val dueDate: String,
    val dueTime: String,
    val isCompleted: Boolean,
    val updatedAt: String
)
