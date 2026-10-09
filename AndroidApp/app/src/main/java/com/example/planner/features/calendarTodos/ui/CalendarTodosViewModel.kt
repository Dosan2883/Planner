package com.example.planner.features.calendarTodos.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.planner.features.calendarTodos.data.CalendarTodoRepository
import com.example.planner.features.calendarTodos.dday.model.DdayTodo
import com.example.planner.features.calendarTodos.dday.model.DdaySubtask
import com.example.planner.features.calendarTodos.model.CalendarTodo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

class CalendarTodosViewModel(
    private val repository: CalendarTodoRepository = CalendarTodoRepository()
) : ViewModel() {
    private val _state = MutableStateFlow(CalendarTodosUiState())
    private var loadVersion = 0
    val state: StateFlow<CalendarTodosUiState> = _state.asStateFlow()

    init { refresh() }

    fun selectDate(date: LocalDate) {
        if (_state.value.selectedDate == date) return
        _state.value = _state.value.copy(selectedDate = date)
        refresh()
    }

    fun selectDdayTodo(id: String) {
        _state.value = _state.value.copy(selectedDdayTodoId = id)
    }

    fun refresh() = runTask {
        val version = ++loadVersion
        val selectedDate = _state.value.selectedDate
        val todos = repository.getByDate(selectedDate)
        val upcomingTodos = repository.getAll()
            .mapNotNull { DdayTodo.from(it) }
            .sortedWith(compareBy<DdayTodo> { it.date }.thenBy { it.dueTime })
        val selectedId = _state.value.selectedDdayTodoId
            ?.takeIf { id -> upcomingTodos.any { it.id == id } }
            ?: upcomingTodos.firstOrNull()?.id
        if (version != loadVersion || selectedDate != _state.value.selectedDate) {
            return@runTask _state.value.copy(isLoading = false)
        }
        _state.value.copy(
            todos = todos,
            upcomingTodos = upcomingTodos,
            selectedDdayTodoId = selectedId,
            status = "$selectedDate 할 일 ${todos.size}개",
            isLoading = false
        )
    }

    fun add(text: String, timeText: String, onSaved: () -> Unit = {}) {
        if (text.isBlank()) return
        val dueTime = parseTime(timeText) ?: return showValidationError(
            "큰 할 일 시간은 HH:mm 형식으로 입력해 주세요."
        )
        runTask {
            val version = ++loadVersion
            val selectedDate = _state.value.selectedDate
            val todo = repository.add(selectedDate, text, dueTime)
            onSaved()
            if (version != loadVersion || selectedDate != _state.value.selectedDate) {
                return@runTask _state.value.copy(isLoading = false)
            }
            val newDdayTodo = DdayTodo.from(todo)
            val upcomingTodos = (_state.value.upcomingTodos + listOfNotNull(newDdayTodo))
                .sortedWith(compareBy<DdayTodo> { it.date }.thenBy { it.dueTime })
            _state.value.copy(
                todos = listOf(todo) + _state.value.todos,
                upcomingTodos = upcomingTodos,
                selectedDdayTodoId = newDdayTodo?.id
                    ?: _state.value.selectedDdayTodoId,
                status = "할 일을 저장했습니다.",
                isLoading = false
            )
        }
    }

    fun addSubtask(text: String, dateText: String, timeText: String, onSaved: () -> Unit = {}) {
        if (text.isBlank()) return
        val parent = _state.value.selectedDdayTodo
            ?: return showValidationError("먼저 큰 할 일을 선택해 주세요.")
        val dueDate = try {
            LocalDate.parse(dateText.trim())
        } catch (_: DateTimeParseException) {
            return showValidationError("세부 할 일 날짜는 yyyy-MM-dd 형식으로 입력해 주세요.")
        }
        val dueTime = parseTime(timeText) ?: return showValidationError(
            "세부 할 일 시간은 HH:mm 형식으로 입력해 주세요."
        )
        val parentDate = LocalDate.parse(parent.date)
        val parentTime = LocalTime.parse(parent.dueTime)
        if (dueDate.isAfter(parentDate) ||
            (dueDate == parentDate && dueTime.isAfter(parentTime))) {
            return showValidationError(
                "세부 할 일은 큰 할 일 마감(${parent.date} ${parent.dueTime})을 넘을 수 없습니다."
            )
        }

        runTask {
            val updated = repository.addSubtask(parent.id, text, dueDate, dueTime)
            onSaved()
            applyUpdatedTodo(updated, "세부 할 일을 저장했습니다.")
        }
    }

    fun toggleTodo(id: String, isCompleted: Boolean) = runTask {
        val updated = repository.setCompletion(id, !isCompleted)
        applyUpdatedTodo(updated, "큰 할 일의 체크 상태를 저장했습니다.")
    }

    fun toggleSubtask(subtask: DdaySubtask) = runTask {
        val updated = repository.setSubtaskCompletion(
            subtask.parentId,
            subtask.id,
            !subtask.isCompleted
        )
        applyUpdatedTodo(updated, "세부 할 일의 체크 상태를 저장했습니다.")
    }

    fun deleteSubtask(subtask: DdaySubtask) = runTask {
        repository.deleteSubtask(subtask.parentId, subtask.id)
        val state = _state.value
        val upcomingTodos = state.upcomingTodos.map { todo ->
            if (todo.id == subtask.parentId)
                todo.copy(subtasks = todo.subtasks.filterNot { it.id == subtask.id })
            else todo
        }
        val todos = state.todos.map { todo ->
            if (todo.id == subtask.parentId)
                todo.copy(subtasks = todo.subtasks.filterNot { it.id == subtask.id })
            else todo
        }
        state.copy(
            todos = todos,
            upcomingTodos = upcomingTodos,
            status = "세부 할 일을 삭제했습니다.",
            isLoading = false
        )
    }

    fun delete(todo: CalendarTodo) = runTask {
        repository.delete(todo.id)
        val upcomingTodos = _state.value.upcomingTodos.filterNot { it.id == todo.id }
        _state.value.copy(
            todos = _state.value.todos - todo,
            upcomingTodos = upcomingTodos,
            selectedDdayTodoId = _state.value.selectedDdayTodoId
                ?.takeIf { it != todo.id }
                ?: upcomingTodos.firstOrNull()?.id,
            status = "할 일을 삭제했습니다.",
            isLoading = false
        )
    }

    private fun applyUpdatedTodo(updated: CalendarTodo, message: String): CalendarTodosUiState {
        val state = _state.value
        val updatedDdayTodo = DdayTodo.from(updated)
        val upcomingTodos = state.upcomingTodos
            .filterNot { it.id == updated.id }
            .let { current -> current + listOfNotNull(updatedDdayTodo) }
            .sortedWith(compareBy<DdayTodo> { it.date }.thenBy { it.dueTime })

        return state.copy(
            todos = state.todos.map { if (it.id == updated.id) updated else it },
            upcomingTodos = upcomingTodos,
            selectedDdayTodoId = state.selectedDdayTodoId
                ?.takeIf { id -> upcomingTodos.any { it.id == id } }
                ?: updatedDdayTodo?.id
                ?: upcomingTodos.firstOrNull()?.id,
            status = message,
            isLoading = false
        )
    }

    private fun parseTime(value: String): LocalTime? = try {
        LocalTime.parse(value.trim(), DateTimeFormatter.ofPattern("H:mm"))
    } catch (_: DateTimeParseException) {
        null
    }

    private fun showValidationError(message: String) {
        _state.value = _state.value.copy(status = message, isLoading = false)
    }

    private fun runTask(task: suspend () -> CalendarTodosUiState) {
        viewModelScope.launch {
            _state.value = _state.value.copy(status = "동기화 중...", isLoading = true)
            try {
                _state.value = task()
            } catch (exception: Exception) {
                _state.value = _state.value.copy(
                    status = "서버 연결 실패: ${exception.message}",
                    isLoading = false
                )
            }
        }
    }
}
