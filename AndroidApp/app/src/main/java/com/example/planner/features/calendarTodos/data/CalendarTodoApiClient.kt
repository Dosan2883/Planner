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
    fun getAll(): List<CalendarTodo> {
        val connection = openConnection(baseUrl, "GET")
        return connection.useResponse { body -> body.toCalendarTodos() }
    }

    fun getByDate(date: LocalDate): List<CalendarTodo> {
        val connection = openConnection("$baseUrl?date=$date", "GET")
        return connection.useResponse { body -> body.toCalendarTodos() }
    }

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

    fun setCompletion(id: String, isCompleted: Boolean): CalendarTodo =
        sendJson("$baseUrl/$id/completion", "PUT", JSONObject().put("isCompleted", isCompleted))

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

    fun setSubtaskCompletion(
        todoId: String,
        subtaskId: String,
        isCompleted: Boolean
    ): CalendarTodo = sendJson(
        "$baseUrl/$todoId/subtasks/$subtaskId/completion",
        "PUT",
        JSONObject().put("isCompleted", isCompleted)
    )

    fun deleteSubtask(todoId: String, subtaskId: String) {
        openConnection("$baseUrl/$todoId/subtasks/$subtaskId", "DELETE").useResponse { }
    }

    fun delete(id: String) {
        openConnection("$baseUrl/$id", "DELETE").useResponse { }
    }

    private fun sendJson(address: String, method: String, json: JSONObject): CalendarTodo {
        val connection = openConnection(address, method).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            outputStream.bufferedWriter().use { it.write(json.toString()) }
        }
        return connection.useResponse { body -> JSONObject(body).toCalendarTodo() }
    }

    private fun openConnection(address: String, method: String): HttpURLConnection =
        (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5_000
            readTimeout = 5_000
        }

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

    private fun JSONObject.toCalendarSubtask(parentDate: String) = CalendarSubtask(
        id = getString("id"),
        text = getString("text"),
        dueDate = optString("dueDate").ifBlank { parentDate },
        dueTime = getString("dueTime"),
        isCompleted = optBoolean("isCompleted", false),
        updatedAt = getString("updatedAt")
    )

    private fun LocalTime.toApiTime(): String =
        format(DateTimeFormatter.ofPattern("HH:mm:ss"))

    private fun String.toCalendarTodos(): List<CalendarTodo> {
        val json = JSONArray(this)
        return List(json.length()) { index -> json.getJSONObject(index).toCalendarTodo() }
    }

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
