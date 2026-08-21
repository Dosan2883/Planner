package com.example.planner.features.notes.data

import com.example.planner.core.network.NetworkConfig
import com.example.planner.features.notes.model.Note
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class NoteApiClient(
    private val baseUrl: String = "${NetworkConfig.SERVER_BASE_URL}/api/notes"
) {
    fun getAll(): List<Note> {
        val connection = openConnection(baseUrl, "GET")
        return connection.useResponse { body ->
            val json = JSONArray(body)
            List(json.length()) { index -> json.getJSONObject(index).toNote() }
        }
    }

    fun add(text: String): Note {
        val connection = openConnection(baseUrl, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            outputStream.bufferedWriter().use { writer ->
                writer.write(JSONObject().put("text", text).toString())
            }
        }
        return connection.useResponse { body -> JSONObject(body).toNote() }
    }

    fun delete(id: String) {
        openConnection("$baseUrl/$id", "DELETE").useResponse { }
    }

    private fun openConnection(address: String, method: String): HttpURLConnection =
        (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5_000
            readTimeout = 5_000
        }

    private fun JSONObject.toNote() = Note(
        id = getString("id"),
        text = getString("text"),
        updatedAt = getString("updatedAt")
    )

    private inline fun <T> HttpURLConnection.useResponse(block: (String) -> T): T {
        try {
            val body = if (responseCode in 200..299) {
                inputStream.bufferedReader().use { it.readText() }
            } else {
                errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            }
            if (responseCode !in 200..299) error("서버 오류 $responseCode: $body")
            return block(body)
        } catch (exception: Exception) {
            throw IllegalStateException(
                "${NetworkConfig.SERVER_BASE_URL} 연결 실패. PC와 핸드폰이 같은 Wi-Fi인지 확인해 주세요.",
                exception
            )
        } finally {
            disconnect()
        }
    }
}
