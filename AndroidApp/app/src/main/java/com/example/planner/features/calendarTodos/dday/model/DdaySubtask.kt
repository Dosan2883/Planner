package com.example.planner.features.calendarTodos.dday.model

import com.example.planner.features.calendarTodos.model.CalendarSubtask

// D-Day 화면에서 사용할 부모 할 일 ID와 세부 일정 표시 정보를 보관합니다.
data class DdaySubtask(
    val parentId: String,
    val parentVersion: Int?,
    val id: String,
    val text: String,
    val dueDate: String,
    val dueTime: String,
    val isCompleted: Boolean
) {
    companion object {
        // API 모델의 세부 일정을 표시용 D-Day 모델로 변환합니다.
        fun from(parentId: String, parentVersion: Int?, subtask: CalendarSubtask) = DdaySubtask(
            parentId = parentId,
            parentVersion = parentVersion,
            id = subtask.id,
            text = subtask.text,
            dueDate = subtask.dueDate,
            dueTime = subtask.dueTime.take(5),
            isCompleted = subtask.isCompleted
        )
    }
}
