package com.example.planner.features.calendarTodos.dday.model

import com.example.planner.features.calendarTodos.model.CalendarSubtask

data class DdaySubtask(
    val parentId: String,
    val id: String,
    val text: String,
    val dueDate: String,
    val dueTime: String,
    val isCompleted: Boolean
) {
    companion object {
        fun from(parentId: String, subtask: CalendarSubtask) = DdaySubtask(
            parentId = parentId,
            id = subtask.id,
            text = subtask.text,
            dueDate = subtask.dueDate,
            dueTime = subtask.dueTime.take(5),
            isCompleted = subtask.isCompleted
        )
    }
}
