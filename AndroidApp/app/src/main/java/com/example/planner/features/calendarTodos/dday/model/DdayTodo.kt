package com.example.planner.features.calendarTodos.dday.model

import com.example.planner.features.calendarTodos.model.CalendarTodo
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// 오늘 이후에 마감되는 큰 할 일을 남은 일수와 화면용 세부 일정으로 표현합니다.
data class DdayTodo(
    val id: String,
    val text: String,
    val date: String,
    val dueTime: String,
    val ddayText: String,
    val isCompleted: Boolean,
    val subtasks: List<DdaySubtask>
) {
    companion object {
        // 지난 할 일은 제외하고 D-Day 문구와 오늘 이후 세부 일정 목록을 계산합니다.
        fun from(todo: CalendarTodo, today: LocalDate = LocalDate.now()): DdayTodo? {
            val todoDate = LocalDate.parse(todo.date)
            if (todoDate.isBefore(today)) return null

            val remainingDays = ChronoUnit.DAYS.between(today, todoDate)
            return DdayTodo(
                id = todo.id,
                text = todo.text,
                date = todo.date,
                dueTime = todo.dueTime.take(5),
                ddayText = "D-$remainingDays",
                isCompleted = todo.isCompleted,
                subtasks = todo.subtasks
                    .map { DdaySubtask.from(todo.id, it) }
                    .filter { !LocalDate.parse(it.dueDate).isBefore(today) }
                    .sortedWith(compareBy<DdaySubtask> { it.dueDate }.thenBy { it.dueTime })
            )
        }
    }
}
