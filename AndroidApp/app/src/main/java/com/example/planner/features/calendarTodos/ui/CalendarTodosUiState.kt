package com.example.planner.features.calendarTodos.ui

import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.calendarTodos.dday.model.DdayTodo
import java.time.LocalDate

// 날짜별 목록, D-Day 선택, 동기화 상태를 한 번에 보관하는 불변 화면 상태입니다.
data class CalendarTodosUiState(
    val selectedDate: LocalDate = LocalDate.now(),
    val todos: List<CalendarTodo> = emptyList(),
    val upcomingTodos: List<DdayTodo> = emptyList(),
    val selectedDdayTodoId: String? = null,
    val status: String = "서버 연결 대기 중",
    val isLoading: Boolean = false
) {
    // 선택 ID에 해당하는 큰 할 일을 찾아 세부 일정 입력 화면에 제공합니다.
    val selectedDdayTodo: DdayTodo?
        get() = upcomingTodos.firstOrNull { it.id == selectedDdayTodoId }
}
