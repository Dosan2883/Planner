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

    // 화면을 열 때 선택 날짜 일정과 D-Day 목록을 서버에서 불러옵니다.
    init { refresh() }

    // 달력에서 고른 날짜를 상태에 저장하고 해당 날짜의 일정을 다시 조회합니다.
    fun selectDate(date: LocalDate) {
        if (_state.value.selectedDate == date) return
        _state.value = _state.value.copy(selectedDate = date)
        refresh()
    }

    // 세부 할 일을 추가할 큰 할 일을 선택 상태로 지정합니다.
    fun selectDdayTodo(id: String) {
        _state.value = _state.value.copy(selectedDdayTodoId = id)
    }

    // 선택 날짜의 일정과 오늘 이후의 D-Day 일정을 불러와 날짜·마감 시간 순으로 정렬합니다.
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

    // 입력 형식을 확인한 뒤 선택 날짜에 큰 할 일을 저장하고 화면 목록을 즉시 갱신합니다.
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

    // 선택한 큰 할 일의 마감 이후가 아닌 날짜와 시간에 세부 할 일을 저장합니다.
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

    // 큰 할 일의 완료 여부를 반전합니다.
    fun toggleTodo(id: String, isCompleted: Boolean) = runTask {
        val updated = repository.setCompletion(id, !isCompleted)
        applyUpdatedTodo(updated, "큰 할 일의 체크 상태를 저장했습니다.")
    }

    // 세부 할 일의 완료 여부를 반전합니다.
    fun toggleSubtask(subtask: DdaySubtask) = runTask {
        val updated = repository.setSubtaskCompletion(
            subtask.parentId,
            subtask.id,
            !subtask.isCompleted
        )
        applyUpdatedTodo(updated, "세부 할 일의 체크 상태를 저장했습니다.")
    }

    // 서버에서 세부 할 일을 삭제하고 큰 할 일 및 D-Day 목록에서도 제거합니다.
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

    // 큰 할 일을 삭제하고 선택 항목이 사라지면 다음 D-Day 항목을 선택합니다.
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

    // 변경된 큰 할 일을 날짜별 일정과 D-Day 목록 양쪽에 반영합니다.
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

    // 시·분 문자열을 시간으로 변환하며 잘못된 입력이면 검증 오류를 표시합니다.
    private fun parseTime(value: String): LocalTime? = try {
        LocalTime.parse(value.trim(), DateTimeFormatter.ofPattern("H:mm"))
    } catch (_: DateTimeParseException) {
        null
    }

    // 입력 검증 실패 메시지를 로딩 상태와 함께 화면에 표시합니다.
    private fun showValidationError(message: String) {
        _state.value = _state.value.copy(status = message, isLoading = false)
    }

    // 코루틴에서 서버 작업을 실행하고 진행 상태와 연결 오류를 공통 처리합니다.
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
