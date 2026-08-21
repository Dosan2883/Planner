package com.example.planner.features.calendarTodos.ui

import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.calendarTodos.dday.model.DdayTodo
import java.time.LocalDate

data class CalendarTodosUiState(
    val selectedDate: LocalDate = LocalDate.now(),
    val todos: List<CalendarTodo> = emptyList(),
    val upcomingTodos: List<DdayTodo> = emptyList(),
    val selectedDdayTodoId: String? = null,
    val status: String = "서버 연결 대기 중",
    val isLoading: Boolean = false
) {
    val selectedDdayTodo: DdayTodo?
        get() = upcomingTodos.firstOrNull { it.id == selectedDdayTodoId }
}
