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

    // 화면 진입 시 메모 목록을 동기화합니다.
    init { refresh() }

    // 서버에서 메모를 가져와 목록과 동기화 상태를 갱신합니다.
    fun refresh() = runTask {
        val notes = repository.getAll()
        _state.value.copy(
            notes = notes,
            status = "동기화 완료 · ${notes.size}개",
            isLoading = false
        )
    }

    // 빈 입력은 건너뛰고 메모를 서버에 저장한 뒤 목록 맨 앞에 표시합니다.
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

    // 선택한 메모를 서버에서 삭제하고 화면 상태에서 제거합니다.
    fun delete(note: Note) = runTask {
        repository.delete(note.id)
        _state.value.copy(
            notes = _state.value.notes - note,
            status = "메모를 삭제했습니다.",
            isLoading = false
        )
    }

    // 비동기 메모 작업의 진행 표시와 서버 오류 메시지를 공통 처리합니다.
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
