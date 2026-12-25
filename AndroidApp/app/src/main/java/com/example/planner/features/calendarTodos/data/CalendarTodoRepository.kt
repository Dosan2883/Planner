package com.example.planner.features.calendarTodos.data

import com.example.planner.features.calendarTodos.model.CalendarTodo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

// API 호출을 IO 디스패처에서 실행해 네트워크 작업이 화면 스레드를 막지 않게 합니다.
class CalendarTodoRepository(private val api: CalendarTodoApiClient = CalendarTodoApiClient()) {
    suspend fun getAll(): List<CalendarTodo> =
        withContext(Dispatchers.IO) { api.getAll() }

    suspend fun add(
        date: LocalDate,
        text: String,
        dueTime: LocalTime,
        description: String = "",
        colorKey: String = "blue",
        hasTime: Boolean = true,
        startTime: LocalTime? = null
    ): CalendarTodo = withContext(Dispatchers.IO) {
        api.add(date, text, dueTime, description, colorKey, hasTime, startTime)
    }

    suspend fun update(
        id: String,
        date: LocalDate,
        text: String,
        dueTime: LocalTime,
        description: String,
        colorKey: String,
        hasTime: Boolean,
        startTime: LocalTime?
    ): CalendarTodo = withContext(Dispatchers.IO) {
        api.update(id, date, text, dueTime, description, colorKey, hasTime, startTime)
    }

    suspend fun setCompletion(id: String, isCompleted: Boolean): CalendarTodo =
        withContext(Dispatchers.IO) { api.setCompletion(id, isCompleted) }

    suspend fun addSubtask(
        todoId: String,
        text: String,
        dueDate: LocalDate,
        dueTime: LocalTime
    ): CalendarTodo = withContext(Dispatchers.IO) {
        api.addSubtask(todoId, text, dueDate, dueTime)
    }

    suspend fun setSubtaskCompletion(
        todoId: String,
        subtaskId: String,
        isCompleted: Boolean
    ): CalendarTodo = withContext(Dispatchers.IO) {
        api.setSubtaskCompletion(todoId, subtaskId, isCompleted)
    }

    suspend fun deleteSubtask(todoId: String, subtaskId: String) =
        withContext(Dispatchers.IO) { api.deleteSubtask(todoId, subtaskId) }

    suspend fun delete(id: String) =
        withContext(Dispatchers.IO) { api.delete(id) }
}

