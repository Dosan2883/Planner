package com.example.planner.features.calendarTodos.ui

import com.example.planner.features.calendarTodos.dday.model.DdayTodo
import com.example.planner.features.calendarTodos.model.CalendarTodo
import java.time.LocalDate
import java.time.YearMonth

// 전체 일정, 선택 날짜, 표시 월, D-Day 목록과 동기화 상태를 보관합니다.
data class CalendarTodosUiState(
    val displayedMonth: YearMonth = YearMonth.now(),
    val selectedDate: LocalDate = LocalDate.now(),
    val allTodos: List<CalendarTodo> = emptyList(),
    val todos: List<CalendarTodo> = emptyList(),
    val upcomingTodos: List<DdayTodo> = emptyList(),
    val showPastDday: Boolean = true,
    val selectedDdayTodoId: String? = null,
    val status: String = "서버 연결 대기 중",
    val isLoading: Boolean = false,
    val lastSyncedAt: String? = null
) {
    val selectedDdayTodo: DdayTodo?
        get() = upcomingTodos.firstOrNull { it.id == selectedDdayTodoId }

    // 홈 요약 카드에 표시할 가장 가까운 미완료 D-DAY입니다.
    val primaryUpcomingDday: DdayTodo?
        get() = upcomingTodos.firstOrNull { !it.isCompleted && it.remainingDays >= 0L }
            ?: upcomingTodos.firstOrNull { !it.isCompleted }
}

