package com.example.planner.features.notes.data

import com.example.planner.core.network.NetworkConfig
import com.example.planner.core.network.openApiConnection
import com.example.planner.core.network.useApiResponse
import com.example.planner.features.notes.model.Note
import org.json.JSONArray
import org.json.JSONObject

class NoteApiClient(
    private val baseUrlProvider: () -> String = { "${NetworkConfig.SERVER_BASE_URL}/api/notes" }
) {
    private val baseUrl: String
        get() = baseUrlProvider()

    // 메모 목록을 조회하고 서버 JSON 배열을 Note 모델로 변환합니다.
    fun getAll(): List<Note> {
        val connection = openApiConnection(baseUrl, "GET")
        return connection.useApiResponse { body ->
            val json = JSONArray(body)
            List(json.length()) { index -> json.getJSONObject(index).toNote() }
        }
    }

    // 메모 내용을 JSON으로 보내 새 메모를 저장합니다.
    fun add(text: String, idempotencyKey: String? = null): Note {
        val connection = openApiConnection(baseUrl, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            if (!idempotencyKey.isNullOrBlank()) {
                setRequestProperty("Idempotency-Key", idempotencyKey)
            }
            outputStream.bufferedWriter().use { writer ->
                writer.write(JSONObject().put("text", text).toString())
            }
        }
        return connection.useApiResponse { body -> JSONObject(body).toNote() }
    }

    // 기존 메모를 수정합니다.
    fun update(id: String, text: String): Note {
        val connection = openApiConnection("$baseUrl/$id", "PUT").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            outputStream.bufferedWriter().use { writer ->
                writer.write(JSONObject().put("text", text).toString())
            }
        }
        return connection.useApiResponse { body -> JSONObject(body).toNote() }
    }

    // ID에 해당하는 메모를 서버에서 삭제합니다.
    fun delete(id: String) {
        openApiConnection("$baseUrl/$id", "DELETE").useApiResponse { }
    }

    // 서버 응답 JSON을 앱 메모 모델로 바꿉니다.
    private fun JSONObject.toNote() = Note(
        id = getString("id"),
        text = getString("text"),
        updatedAt = getString("updatedAt")
    )
}

