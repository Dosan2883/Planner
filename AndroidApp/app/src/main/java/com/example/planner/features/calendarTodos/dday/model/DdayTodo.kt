package com.example.planner.features.calendarTodos.dday.model

import com.example.planner.features.calendarTodos.model.CalendarTodo
import java.time.LocalDate
import java.time.temporal.ChronoUnit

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
