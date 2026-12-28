package com.example.planner.features.notes.data

import com.example.planner.features.notes.model.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// 메모 API 호출을 IO 디스패처로 옮겨 ViewModel에서 안전하게 사용할 수 있게 합니다.
class NoteRepository(private val api: NoteApiClient = NoteApiClient()) {
    suspend fun getAll(): List<Note> = withContext(Dispatchers.IO) { api.getAll() }
    suspend fun add(text: String, idempotencyKey: String? = null): Note =
        withContext(Dispatchers.IO) { api.add(text, idempotencyKey) }
    suspend fun update(id: String, text: String, version: Int? = null): Note =
        withContext(Dispatchers.IO) { api.update(id, text, version) }
    suspend fun delete(id: String, version: Int? = null) = withContext(Dispatchers.IO) { api.delete(id, version) }
}


