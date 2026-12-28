package com.example.planner.features.calendarTodos.dday.model

import com.example.planner.features.calendarTodos.model.CalendarTodo
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// D-Day 목록과 홈 요약 카드에 표시할 일정 정보입니다.
data class DdayTodo(
    val id: String,
    val text: String,
    val description: String,
    val colorKey: String,
    val date: String,
    val hasTime: Boolean,
    val startTime: String?,
    val dueTime: String,
    val remainingDays: Long,
    val ddayText: String,
    val formattedDateTime: String,
    val isUrgent: Boolean,
    val isCompleted: Boolean,
    val subtasks: List<DdaySubtask>,
    val source: CalendarTodo
) {
    companion object {
        fun from(
            todo: CalendarTodo,
            today: LocalDate = LocalDate.now(),
            includePast: Boolean = false
        ): DdayTodo? {
            val todoDate = try {
                LocalDate.parse(todo.date)
            } catch (_: Exception) {
                return null
            }
            if (!includePast && todoDate.isBefore(today)) return null

            val remainingDays = ChronoUnit.DAYS.between(today, todoDate)
            val ddayLabel = when {
                remainingDays > 0L -> "D-$remainingDays"
                remainingDays == 0L -> "D-DAY"
                else -> "D+${-remainingDays}"
            }
            val dueShort = todo.dueTime.take(5)
            val startShort = todo.startTime?.take(5)?.takeIf { it.isNotBlank() }
            val dateLabel = "${todoDate.monthValue}월 ${todoDate.dayOfMonth}일 (${koreanDayOfWeek(todoDate.dayOfWeek)})"
            val formattedDateTime = if (todo.hasTime) {
                val timePart = if (startShort != null && startShort != dueShort) {
                    "$startShort - $dueShort"
                } else {
                    startShort ?: dueShort
                }
                "$dateLabel $timePart"
            } else {
                dateLabel
            }

            return DdayTodo(
                id = todo.id,
                text = todo.text,
                description = todo.description,
                colorKey = todo.colorKey,
                date = todo.date,
                hasTime = todo.hasTime,
                startTime = startShort,
                dueTime = dueShort,
                remainingDays = remainingDays,
                ddayText = ddayLabel,
                formattedDateTime = formattedDateTime,
                isUrgent = remainingDays <= 3L,
                isCompleted = todo.isCompleted,
                subtasks = todo.subtasks
                    .map { DdaySubtask.from(todo.id, todo.version, it) }
                    .filter { subtask ->
                        if (includePast) true
                        else runCatching { !LocalDate.parse(subtask.dueDate).isBefore(today) }.getOrDefault(false)
                    }
                    .sortedWith(compareBy<DdaySubtask> { it.dueDate }.thenBy { it.dueTime }),
                source = todo
            )
        }

        private fun koreanDayOfWeek(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
            DayOfWeek.SUNDAY -> "일"
            DayOfWeek.MONDAY -> "월"
            DayOfWeek.TUESDAY -> "화"
            DayOfWeek.WEDNESDAY -> "수"
            DayOfWeek.THURSDAY -> "목"
            DayOfWeek.FRIDAY -> "금"
            DayOfWeek.SATURDAY -> "토"
        }
    }
}

