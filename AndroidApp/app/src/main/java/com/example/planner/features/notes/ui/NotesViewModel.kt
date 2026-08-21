package com.example.planner.features.notes.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.planner.features.notes.data.NoteRepository
import com.example.planner.features.notes.model.Note
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class NotesViewModel(
    private val repository: NoteRepository = NoteRepository()
) : ViewModel() {
    private val _state = MutableStateFlow(NotesUiState())
    val state: StateFlow<NotesUiState> = _state.asStateFlow()

    init { refresh() }

    fun refresh() = runTask {
        val notes = repository.getAll()
        _state.value.copy(
            notes = notes,
            status = "동기화 완료 · ${notes.size}개",
            isLoading = false
        )
    }

    fun add(text: String) {
        if (text.isBlank()) return
        runTask {
            val note = repository.add(text)
            _state.value.copy(
                notes = listOf(note) + _state.value.notes,
                status = "메모를 저장했습니다.",
                isLoading = false
            )
        }
    }

    fun delete(note: Note) = runTask {
        repository.delete(note.id)
        _state.value.copy(
            notes = _state.value.notes - note,
            status = "메모를 삭제했습니다.",
            isLoading = false
        )
    }

    private fun runTask(task: suspend () -> NotesUiState) {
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
