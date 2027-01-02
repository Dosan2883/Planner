package com.example.planner.features.notes.ui

import com.example.planner.core.auth.DeviceConnection
import com.example.planner.core.network.ApiFailure
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.planner.features.notes.data.NoteRepository
import com.example.planner.features.notes.model.Note
import com.example.planner.features.notes.data.parseNote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

class NotesViewModel(
    private val repository: NoteRepository = NoteRepository()
) : ViewModel() {
    private val _state = MutableStateFlow(NotesUiState())
    private var refreshJob: Job? = null
    val state: StateFlow<NotesUiState> = _state.asStateFlow()

    fun clearConnection(message: String?) {
        _state.value = NotesUiState(status = message ?: "서버 연결 대기 중")
    }

    fun selectNote(id: String?) {
        _state.value = _state.value.copy(selectedNoteId = id)
    }

    fun setSaveStatus(saveStatus: MemoSaveStatus) {
        _state.value = _state.value.copy(saveStatus = saveStatus)
    }

    fun refresh(onComplete: ((Boolean) -> Unit)? = null) {
        refreshJob?.cancel()
        val generation = DeviceConnection.generation
        refreshJob = viewModelScope.launch {
            _state.value = _state.value.copy(status = "동기화 중...", isLoading = true)
            try {
                val notes = repository.getAll().sortedByDescending { it.updatedAt }
                if (generation != DeviceConnection.generation) return@launch
                val selected = _state.value.selectedNoteId
                    ?.takeIf { id -> notes.any { it.id == id } }
                    ?: notes.firstOrNull()?.id
                _state.value = _state.value.copy(
                    notes = notes,
                    hasSynced = true,
                    selectedNoteId = selected,
                    status = "동기화 완료 · ${notes.size}개",
                    isLoading = false
                )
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

    fun saveNote(
        id: String?,
        text: String,
        idempotencyKey: String,
        onSaved: (Note) -> Unit = {},
        onError: (String) -> Unit = {},
        version: Int? = null,
        onConflict: (Note) -> Unit = {}
    ) {
        if (text.isBlank()) {
            _state.value = _state.value.copy(saveStatus = MemoSaveStatus.UNSAVED)
            return
        }
        val generation = DeviceConnection.generation
        viewModelScope.launch {
            _state.value = _state.value.copy(
                saveStatus = MemoSaveStatus.SAVING,
                status = "저장 중…",
                isLoading = true
            )
            try {
                val saved = if (id == null) {
                    repository.add(text, idempotencyKey)
                } else {
                    repository.update(id, text, version)
                }
                if (generation != DeviceConnection.generation) return@launch
                val updatedList = (listOf(saved) + _state.value.notes.filterNot { it.id == saved.id })
                    .sortedByDescending { it.updatedAt }
                _state.value = _state.value.copy(
                    notes = updatedList,
                    selectedNoteId = saved.id,
                    saveStatus = MemoSaveStatus.SAVED,
                    status = "저장됨",
                    isLoading = false
                )
                onSaved(saved)
            } catch (exception: Exception) {
                if (exception is CancellationException) throw exception
                if (generation != DeviceConnection.generation) return@launch
                val message = exception.message ?: "메모를 저장하지 못했습니다."
                _state.value = _state.value.copy(
                    saveStatus = MemoSaveStatus.FAILED,
                    status = message,
                    isLoading = false
                )
                onError(message)
                if (exception is ApiFailure && exception.status == 409) exception.current?.let { onConflict(parseNote(it)) }
            }
        }
    }

    fun deleteById(id: String, onDeleted: () -> Unit = {}, onError: (String) -> Unit = {}, version: Int? = null) {
        val generation = DeviceConnection.generation
        viewModelScope.launch {
            _state.value = _state.value.copy(status = "삭제 중...", isLoading = true)
            try {
                repository.delete(id, version)
                if (generation != DeviceConnection.generation) return@launch
                val remaining = _state.value.notes.filterNot { it.id == id }
                _state.value = _state.value.copy(
                    notes = remaining,
                    selectedNoteId = remaining.firstOrNull()?.id,
                    saveStatus = MemoSaveStatus.SAVED,
                    status = "메모를 삭제했습니다.",
                    isLoading = false
                )
                onDeleted()
            } catch (exception: Exception) {
                if (exception is CancellationException) throw exception
                if (generation != DeviceConnection.generation) return@launch
                val message = exception.message ?: "메모를 삭제하지 못했습니다."
                _state.value = _state.value.copy(
                    status = message,
                    isLoading = false
                )
                onError(message)
            }
        }
    }

    fun deleteAll(onComplete: (Boolean) -> Unit = {}) {
        val generation = DeviceConnection.generation
        viewModelScope.launch {
            _state.value = _state.value.copy(status = "초기화 중...", isLoading = true)
            try {
                val existing = _state.value.notes
                existing.forEach { note ->
                    if (generation != DeviceConnection.generation) return@launch
                    repository.delete(note.id, note.version)
                }
                if (generation != DeviceConnection.generation) return@launch
                _state.value = _state.value.copy(
                    notes = emptyList(),
                    selectedNoteId = null,
                    saveStatus = MemoSaveStatus.SAVED,
                    status = "모든 메모를 초기화했습니다.",
                    isLoading = false
                )
                onComplete(true)
            } catch (exception: Exception) {
                if (exception is CancellationException) throw exception
                if (generation != DeviceConnection.generation) return@launch
                _state.value = _state.value.copy(
                    status = "서버 연결 실패: ${exception.message}",
                    isLoading = false
                )
                onComplete(false)
            }
        }
    }
}

