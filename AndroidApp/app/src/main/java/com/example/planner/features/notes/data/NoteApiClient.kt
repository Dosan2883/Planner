package com.example.planner.features.notes.data

import com.example.planner.core.network.IncrementalList
import com.example.planner.core.network.NetworkConfig
import com.example.planner.core.network.apiRequest
import com.example.planner.features.notes.model.Note
import org.json.JSONObject

class NoteApiClient(
    private val baseUrlProvider: () -> String = { "${NetworkConfig.SERVER_BASE_URL}/api/notes" }
) {
    private val list = IncrementalList { json -> parseNote(json) }

    fun getAll(): List<Note> = list.load(baseUrlProvider())

    fun add(text: String, idempotencyKey: String? = null): Note =
        apiRequest(baseUrlProvider(), "POST", JSONObject().put("text", text), requestId = idempotencyKey)
            .let { parseNote(JSONObject(it.body)) }

    fun update(id: String, text: String, version: Int? = null): Note =
        apiRequest("${baseUrlProvider()}/$id", "PUT", JSONObject().put("text", text), version)
            .let { parseNote(JSONObject(it.body)) }

    fun delete(id: String, version: Int? = null) {
        apiRequest("${baseUrlProvider()}/$id", "DELETE", version = version)
    }
}

internal fun parseNote(json: JSONObject) = Note(
    id = json.getString("id"),
    text = json.getString("text"),
    updatedAt = json.getString("updatedAt"),
    version = json.optInt("version").takeIf { it > 0 }
)
