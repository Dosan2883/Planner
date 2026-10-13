package com.example.planner.features.calendarTodos.data

import com.example.planner.core.network.NetworkConfig
import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.calendarTodos.model.CalendarSubtask
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class CalendarTodoApiClient(
    private val baseUrl: String = "${NetworkConfig.SERVER_BASE_URL}/api/calendar-todos"
) {
    // 서버의 모든 큰 할 일 또는 지정 날짜의 할 일을 조회합니다.
    fun getAll(): List<CalendarTodo> {
        val connection = openConnection(baseUrl, "GET")
        return connection.useResponse { body -> body.toCalendarTodos() }
    }

    fun getByDate(date: LocalDate): List<CalendarTodo> {
        val connection = openConnection("$baseUrl?date=$date", "GET")
        return connection.useResponse { body -> body.toCalendarTodos() }
    }

    // 날짜·내용·마감 시간을 JSON으로 전송해 새 큰 할 일을 저장합니다.
    fun add(date: LocalDate, text: String, dueTime: LocalTime): CalendarTodo {
        val connection = openConnection(baseUrl, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            outputStream.bufferedWriter().use { writer ->
                writer.write(
                    JSONObject()
                        .put("date", date.toString())
                        .put("text", text)
                        .put("dueTime", dueTime.toApiTime())
                        .toString()
                )
            }
        }
        return connection.useResponse { body -> JSONObject(body).toCalendarTodo() }
    }

    // 큰 할 일의 완료 여부를 갱신합니다.
    fun setCompletion(id: String, isCompleted: Boolean): CalendarTodo =
        sendJson("$baseUrl/$id/completion", "PUT", JSONObject().put("isCompleted", isCompleted))

    // 큰 할 일에 세부 일정 하나를 추가합니다.
    fun addSubtask(
        todoId: String,
        text: String,
        dueDate: LocalDate,
        dueTime: LocalTime
    ): CalendarTodo =
        sendJson(
            "$baseUrl/$todoId/subtasks",
            "POST",
            JSONObject()
                .put("text", text)
                .put("dueDate", dueDate.toString())
                .put("dueTime", dueTime.toApiTime())
        )

    // 부모 ID와 세부 일정 ID를 지정해 세부 일정의 완료 여부를 갱신합니다.
    fun setSubtaskCompletion(
        todoId: String,
        subtaskId: String,
        isCompleted: Boolean
    ): CalendarTodo = sendJson(
        "$baseUrl/$todoId/subtasks/$subtaskId/completion",
        "PUT",
        JSONObject().put("isCompleted", isCompleted)
    )

    // 지정한 큰 할 일 아래의 세부 일정을 삭제합니다.
    fun deleteSubtask(todoId: String, subtaskId: String) {
        openConnection("$baseUrl/$todoId/subtasks/$subtaskId", "DELETE").useResponse { }
    }

    // 큰 할 일과 그 하위 일정 전체를 삭제합니다.
    fun delete(id: String) {
        openConnection("$baseUrl/$id", "DELETE").useResponse { }
    }

    // JSON 요청 전송과 큰 할 일 응답 변환을 공통 처리합니다.
    private fun sendJson(address: String, method: String, json: JSONObject): CalendarTodo {
        val connection = openConnection(address, method).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            outputStream.bufferedWriter().use { it.write(json.toString()) }
        }
        return connection.useResponse { body -> JSONObject(body).toCalendarTodo() }
    }

    // 지정한 주소와 HTTP 메서드로 제한 시간 5초의 연결을 만듭니다.
    private fun openConnection(address: String, method: String): HttpURLConnection =
        (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5_000
            readTimeout = 5_000
        }

    // 서버 JSON을 Android 달력 할 일 모델로 변환합니다.
    private fun JSONObject.toCalendarTodo() = CalendarTodo(
        id = getString("id"),
        date = getString("date"),
        text = getString("text"),
        dueTime = optString("dueTime", "23:59:00"),
        isCompleted = optBoolean("isCompleted", false),
        subtasks = optJSONArray("subtasks")?.let { array ->
            List(array.length()) { index -> array.getJSONObject(index).toCalendarSubtask(getString("date")) }
        }.orEmpty(),
        updatedAt = getString("updatedAt")
    )

    // 세부 일정 JSON을 모델로 변환하고 날짜가 비어 있으면 부모 날짜를 사용합니다.
    private fun JSONObject.toCalendarSubtask(parentDate: String) = CalendarSubtask(
        id = getString("id"),
        text = getString("text"),
        dueDate = optString("dueDate").ifBlank { parentDate },
        dueTime = getString("dueTime"),
        isCompleted = optBoolean("isCompleted", false),
        updatedAt = getString("updatedAt")
    )

    // 시간을 API가 받는 시:분:초 형식으로 직렬화합니다.
    private fun LocalTime.toApiTime(): String =
        format(DateTimeFormatter.ofPattern("HH:mm:ss"))

    // JSON 배열 응답을 할 일 모델 목록으로 바꿉니다.
    private fun String.toCalendarTodos(): List<CalendarTodo> {
        val json = JSONArray(this)
        return List(json.length()) { index -> json.getJSONObject(index).toCalendarTodo() }
    }

    // 성공·오류 응답 본문을 읽고 연결을 닫으며 서버 오류를 호출자에게 전달합니다.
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
