package com.example.planner.features.calendarTodos.ui

import com.example.planner.core.auth.DeviceConnection
import com.example.planner.core.network.ApiFailure
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.planner.features.calendarTodos.data.CalendarTodoRepository
import com.example.planner.features.calendarTodos.dday.model.DdaySubtask
import com.example.planner.features.calendarTodos.dday.model.DdayTodo
import com.example.planner.features.calendarTodos.model.CalendarTodo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import java.time.LocalDate
import java.util.UUID
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

class CalendarTodosViewModel(
    private val repository: CalendarTodoRepository = CalendarTodoRepository()
) : ViewModel() {
    private val _state = MutableStateFlow(CalendarTodosUiState())
    private var refreshJob: Job? = null
    val state: StateFlow<CalendarTodosUiState> = _state.asStateFlow()

    fun clearConnection(message: String?) {
        _state.value = CalendarTodosUiState(status = message ?: "서버 연결 대기 중")
    }

    fun selectDate(date: LocalDate) {
        val current = _state.value
        val month = YearMonth.from(date)
        _state.value = rebuildDerived(
            current.copy(
                selectedDate = date,
                displayedMonth = month
            ),
            current.allTodos,
            "$date 할 일"
        )
    }

    fun previousMonth() {
        val next = _state.value.displayedMonth.minusMonths(1)
        _state.value = _state.value.copy(displayedMonth = next)
    }

    fun nextMonth() {
        val next = _state.value.displayedMonth.plusMonths(1)
        _state.value = _state.value.copy(displayedMonth = next)
    }

    fun setShowPastDday(showPast: Boolean) {
        val current = _state.value
        if (current.showPastDday == showPast) return
        _state.value = rebuildDerived(
            current.copy(showPastDday = showPast),
            current.allTodos,
            current.status
        )
    }

    fun selectDdayTodo(id: String) {
        _state.value = _state.value.copy(selectedDdayTodoId = id)
    }

    fun refresh(onComplete: ((Boolean) -> Unit)? = null) {
        refreshJob?.cancel()
        val generation = DeviceConnection.generation
        refreshJob = viewModelScope.launch {
            _state.value = _state.value.copy(status = "동기화 중...", isLoading = true)
            try {
                val allTodos = repository.getAll()
                if (generation != DeviceConnection.generation) return@launch
                val current = _state.value
                val synced = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm"))
                _state.value = rebuildDerived(current.copy(lastSyncedAt = synced), allTodos,
                    "${current.selectedDate} 할 일 ${allTodos.count { it.date == current.selectedDate.toString() }}개")
                onComplete?.invoke(true)
            } catch (exception: Exception) {
                if (exception is CancellationException) throw exception
                if (generation != DeviceConnection.generation) return@launch
                _state.value = _state.value.copy(status = "서버 연결 실패: ${exception.message}", isLoading = false)
                onComplete?.invoke(false)
            }
        }
    }

    fun saveSchedule(
        editingId: String?,
        date: LocalDate,
        text: String,
        description: String,
        colorKey: String,
        hasTime: Boolean,
        startTimeText: String,
        endTimeText: String,
        onSaved: () -> Unit = {},
        onError: (String) -> Unit = {},
        version: Int? = null,
        requestId: String = UUID.randomUUID().toString(),
        onConflict: () -> Unit = {}
    ) {
        val trimmedText = text.trim()
        if (trimmedText.isBlank()) {
            val message = "일정 제목을 입력해 주세요."
            showValidationError(message)
            onError(message)
            return
        }

        val parsedStart: LocalTime?
        val parsedDue: LocalTime
        if (!hasTime) {
            parsedStart = null
            parsedDue = LocalTime.of(23, 59)
        } else {
            val cleanStart = startTimeText.trim().takeIf { it.isNotBlank() && it != "--:--" }
            val cleanEnd = endTimeText.trim().takeIf { it.isNotBlank() && it != "--:--" }
            parsedStart = if (cleanStart != null) {
                parseTime(cleanStart) ?: run {
                    val msg = "시작 시간은 HH:mm 형식으로 입력해 주세요."
                    showValidationError(msg)
                    onError(msg)
                    return
                }
            } else null

            parsedDue = if (cleanEnd != null) {
                parseTime(cleanEnd) ?: run {
                    val msg = "종료 시간은 HH:mm 형식으로 입력해 주세요."
                    showValidationError(msg)
                    onError(msg)
                    return
                }
            } else {
                parsedStart ?: LocalTime.of(23, 59)
            }

            if (parsedStart != null && parsedStart.isAfter(parsedDue)) {
                val msg = "시작 시간은 종료 시간보다 늦을 수 없습니다."
                showValidationError(msg)
                onError(msg)
                return
            }
        }

        val generation = DeviceConnection.generation
        viewModelScope.launch {
            _state.value = _state.value.copy(status = "동기화 중...", isLoading = true)
            try {
                val saved = if (editingId == null) {
                    repository.add(date, trimmedText, parsedDue, description.trim(), colorKey, hasTime, parsedStart, requestId)
                } else {
                    repository.update(editingId, date, trimmedText, parsedDue, description.trim(), colorKey, hasTime, parsedStart, version)
                }
                if (generation != DeviceConnection.generation) return@launch
                val current = _state.value
                val updatedAll = current.allTodos.filterNot { it.id == saved.id } + saved
                val synced = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm"))
                _state.value = rebuildDerived(
                    current.copy(
                        selectedDate = date,
                        displayedMonth = YearMonth.from(date),
                        selectedDdayTodoId = saved.id,
                        lastSyncedAt = synced
                    ),
                    updatedAll,
                    if (editingId == null) "일정을 추가했습니다." else "일정을 수정했습니다."
                )
                onSaved()
            } catch (exception: Exception) {
                if (exception is CancellationException) throw exception
                if (generation != DeviceConnection.generation) return@launch
                val message = exception.message ?: "일정을 저장하지 못했습니다."
                _state.value = _state.value.copy(status = message, isLoading = false)
                onError(message)
                if (exception is ApiFailure && exception.status == 409 && exception.current != null) onConflict()
            }
        }
    }

    fun toggleTodo(id: String, isCompleted: Boolean, version: Int?) = runTask {
        val updated = repository.setCompletion(id, !isCompleted, version)
        val current = _state.value
        val updatedAll = current.allTodos.map { if (it.id == updated.id) updated else it }
        rebuildDerived(current, updatedAll, "완료 상태를 저장했습니다.")
    }

    fun toggleSubtask(subtask: DdaySubtask) = runTask {
        val updated = repository.setSubtaskCompletion(
            subtask.parentId,
            subtask.id,
            !subtask.isCompleted,
            subtask.parentVersion
        )
        val current = _state.value
        val updatedAll = current.allTodos.map { if (it.id == updated.id) updated else it }
        rebuildDerived(current, updatedAll, "세부 할 일의 체크 상태를 저장했습니다.")
    }

    fun deleteSubtask(subtask: DdaySubtask) = runTask {
        repository.deleteSubtask(subtask.parentId, subtask.id, subtask.parentVersion)
        val updatedAll = repository.getAll()
        rebuildDerived(_state.value, updatedAll, "세부 할 일을 삭제했습니다.")
    }

    fun delete(
        todo: CalendarTodo,
        onDone: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val generation = DeviceConnection.generation
        viewModelScope.launch {
            _state.value = _state.value.copy(status = "삭제 중...", isLoading = true)
            try {
                repository.delete(todo.id, todo.version)
                if (generation != DeviceConnection.generation) return@launch
                val current = _state.value
                val updatedAll = current.allTodos.filterNot { it.id == todo.id }
                _state.value = rebuildDerived(current, updatedAll, "일정을 삭제했습니다.")
                onDone()
            } catch (exception: Exception) {
                if (exception is CancellationException) throw exception
                if (generation != DeviceConnection.generation) return@launch
                val message = exception.message ?: "일정을 삭제하지 못했습니다."
                _state.value = _state.value.copy(status = message, isLoading = false)
                onError(message)
            }
        }
    }

    fun deleteAll(onComplete: (Boolean) -> Unit = {}) = runTask(onComplete) {
        val existing = _state.value.allTodos
        try { existing.forEach { todo -> repository.delete(todo.id, todo.version) } }
        catch (exception: Exception) {
            if (exception is CancellationException) throw exception
            refresh()
            throw exception
        }
        rebuildDerived(_state.value, emptyList(), "모든 일정을 초기화했습니다.")
    }

    private fun rebuildDerived(
        base: CalendarTodosUiState,
        allTodos: List<CalendarTodo>,
        status: String
    ): CalendarTodosUiState {
        val sortedAll = allTodos.sortedWith(
            compareBy<CalendarTodo> { it.date }
                .thenBy { if (it.hasTime) it.startTime ?: it.dueTime else "23:59:59" }
        )
        val selectedDayKey = base.selectedDate.toString()
        val dayTodos = sortedAll.filter { it.date == selectedDayKey }
        val ddays = sortedAll
            .mapNotNull { DdayTodo.from(it, includePast = base.showPastDday) }
            .sortedWith(
                compareBy<DdayTodo> { it.isCompleted }
                    .thenBy { it.date }
                    .thenBy { it.dueTime }
            )
        val selectedId = base.selectedDdayTodoId
            ?.takeIf { id -> ddays.any { it.id == id } }
            ?: ddays.firstOrNull()?.id

        return base.copy(
            allTodos = sortedAll,
            todos = dayTodos,
            upcomingTodos = ddays,
            selectedDdayTodoId = selectedId,
            status = status,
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

    private fun runTask(
        onComplete: ((Boolean) -> Unit)? = null,
        task: suspend () -> CalendarTodosUiState
    ) {
        val generation = DeviceConnection.generation
        viewModelScope.launch {
            _state.value = _state.value.copy(status = "동기화 중...", isLoading = true)
            try {
                val next = task()
                if (generation != DeviceConnection.generation) return@launch
                _state.value = next
                onComplete?.invoke(true)
            } catch (exception: Exception) {
                if (exception is CancellationException) throw exception
                if (generation != DeviceConnection.generation) return@launch
                _state.value = _state.value.copy(
                    status = "서버 연결 실패: ${exception.message}",
                    isLoading = false
                )
                onComplete?.invoke(false)
            }
        }
    }
}

