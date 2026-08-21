package com.example.planner.features.notes.data

import com.example.planner.features.notes.model.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class NoteRepository(private val api: NoteApiClient = NoteApiClient()) {
    suspend fun getAll(): List<Note> = withContext(Dispatchers.IO) { api.getAll() }
    suspend fun add(text: String): Note = withContext(Dispatchers.IO) { api.add(text) }
    suspend fun delete(id: String) = withContext(Dispatchers.IO) { api.delete(id) }
}

