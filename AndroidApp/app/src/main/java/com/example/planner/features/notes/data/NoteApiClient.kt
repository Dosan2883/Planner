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
    // 메모 목록을 조회하고 서버 JSON 배열을 Note 모델로 변환합니다.
    fun getAll(): List<Note> {
        val connection = openConnection(baseUrl, "GET")
        return connection.useResponse { body ->
            val json = JSONArray(body)
            List(json.length()) { index -> json.getJSONObject(index).toNote() }
        }
    }

    // 메모 내용을 JSON으로 보내 새 메모를 저장합니다.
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

    // ID에 해당하는 메모를 서버에서 삭제합니다.
    fun delete(id: String) {
        openConnection("$baseUrl/$id", "DELETE").useResponse { }
    }

    // 요청 주소와 메서드, 연결·응답 대기 제한 시간을 설정합니다.
    private fun openConnection(address: String, method: String): HttpURLConnection =
        (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5_000
            readTimeout = 5_000
        }

    // 서버 응답 JSON을 앱 메모 모델로 바꿉니다.
    private fun JSONObject.toNote() = Note(
        id = getString("id"),
        text = getString("text"),
        updatedAt = getString("updatedAt")
    )

    // HTTP 응답을 확인하고 서버 오류 본문을 예외에 포함한 뒤 연결을 정리합니다.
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
