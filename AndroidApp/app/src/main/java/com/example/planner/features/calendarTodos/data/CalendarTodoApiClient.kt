package com.example.planner.features.calendarTodos.data

import com.example.planner.core.network.NetworkConfig
import com.example.planner.core.network.openApiConnection
import com.example.planner.core.network.useApiResponse
import com.example.planner.features.calendarTodos.model.CalendarSubtask
import com.example.planner.features.calendarTodos.model.CalendarTodo
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class CalendarTodoApiClient(
    private val baseUrlProvider: () -> String = { "${NetworkConfig.SERVER_BASE_URL}/api/calendar-todos" }
) {
    private val baseUrl: String
        get() = baseUrlProvider()

    // 서버의 모든 큰 할 일을 조회합니다.
    fun getAll(): List<CalendarTodo> {
        val connection = openApiConnection(baseUrl, "GET")
        return connection.useApiResponse { body -> body.toCalendarTodos() }
    }

    // 새 일정을 JSON으로 전송해 저장합니다.
    fun add(
        date: LocalDate,
        text: String,
        dueTime: LocalTime,
        description: String = "",
        colorKey: String = "blue",
        hasTime: Boolean = true,
        startTime: LocalTime? = null
    ): CalendarTodo = sendJson(
        baseUrl,
        "POST",
        schedulePayload(date, text, dueTime, description, colorKey, hasTime, startTime)
    )

    // 기존 일정을 수정합니다.
    fun update(
        id: String,
        date: LocalDate,
        text: String,
        dueTime: LocalTime,
        description: String,
        colorKey: String,
        hasTime: Boolean,
        startTime: LocalTime?
    ): CalendarTodo = sendJson(
        "$baseUrl/$id",
        "PUT",
        schedulePayload(date, text, dueTime, description, colorKey, hasTime, startTime)
    )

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
        openApiConnection("$baseUrl/$todoId/subtasks/$subtaskId", "DELETE").useApiResponse { }
    }

    // 큰 할 일과 그 하위 일정 전체를 삭제합니다.
    fun delete(id: String) {
        openApiConnection("$baseUrl/$id", "DELETE").useApiResponse { }
    }

    private fun schedulePayload(
        date: LocalDate,
        text: String,
        dueTime: LocalTime,
        description: String,
        colorKey: String,
        hasTime: Boolean,
        startTime: LocalTime?
    ): JSONObject = JSONObject()
        .put("date", date.toString())
        .put("text", text)
        .put("description", description)
        .put("colorKey", colorKey)
        .put("hasTime", hasTime)
        .put("startTime", if (hasTime && startTime != null) startTime.toApiTime() else JSONObject.NULL)
        .put("dueTime", if (hasTime) dueTime.toApiTime() else "23:59:00")

    // JSON 요청 전송과 큰 할 일 응답 변환을 공통 처리합니다.
    private fun sendJson(address: String, method: String, json: JSONObject): CalendarTodo {
        val connection = openApiConnection(address, method).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            outputStream.bufferedWriter().use { it.write(json.toString()) }
        }
        return connection.useApiResponse { body -> JSONObject(body).toCalendarTodo() }
    }

    // 서버 JSON을 Android 달력 할 일 모델로 변환합니다.
    private fun JSONObject.toCalendarTodo(): CalendarTodo {
        val rawStart = if (isNull("startTime")) null else optString("startTime").takeIf { it.isNotBlank() }
        return CalendarTodo(
            id = getString("id"),
            date = getString("date"),
            text = getString("text"),
            dueTime = optString("dueTime", "23:59:00"),
            isCompleted = optBoolean("isCompleted", false),
            subtasks = optJSONArray("subtasks")?.let { array ->
                List(array.length()) { index ->
                    array.getJSONObject(index).toCalendarSubtask(getString("date"))
                }
            }.orEmpty(),
            updatedAt = getString("updatedAt"),
            description = optString("description", ""),
            colorKey = optString("colorKey", "blue").ifBlank { "blue" },
            hasTime = if (has("hasTime")) optBoolean("hasTime", true) else true,
            startTime = rawStart
        )
    }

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
}

