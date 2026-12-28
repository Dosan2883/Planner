package com.example.planner.features.widgets

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.planner.core.auth.DeviceConnection
import com.example.planner.core.network.NetworkConfig
import com.example.planner.core.settings.PlannerSettingsStore
import com.example.planner.features.calendarTodos.data.CalendarTodoApiClient
import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.notes.data.NoteApiClient
import com.example.planner.features.notes.model.Note
import org.json.JSONArray
import org.json.JSONObject

object PlannerWidgetCache {
    private const val PREFS_NAME = "planner_widget_cache"
    private const val KEY_TODOS = "todos_json"
    private const val KEY_NOTES = "notes_json"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun clear(context: Context) {
        prefs(context).edit().clear().commit()
    }

    fun saveTodos(context: Context, todos: List<CalendarTodo>): Boolean {
        val array = JSONArray()
        todos.forEach { todo ->
            array.put(
                JSONObject()
                    .put("id", todo.id)
                    .put("date", todo.date)
                    .put("text", todo.text)
                    .put("dueTime", todo.dueTime)
                    .put("isCompleted", todo.isCompleted)
                    .put("updatedAt", todo.updatedAt)
                    .put("description", todo.description)
                    .put("colorKey", todo.colorKey)
                    .put("hasTime", todo.hasTime)
                    .put("startTime", todo.startTime ?: JSONObject.NULL)
            )
        }
        val serialized = array.toString()
        val store = prefs(context)
        if (store.getString(KEY_TODOS, null) == serialized) return false
        store.edit().putString(KEY_TODOS, serialized).apply()
        return true
    }

    fun loadTodos(context: Context): List<CalendarTodo> {
        val raw = prefs(context).getString(KEY_TODOS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val startRaw = if (item.isNull("startTime")) null else item.optString("startTime", "").ifBlank { null }
                    add(
                        CalendarTodo(
                            id = item.optString("id"),
                            date = item.optString("date"),
                            text = item.optString("text"),
                            dueTime = item.optString("dueTime", "23:59"),
                            isCompleted = item.optBoolean("isCompleted", false),
                            subtasks = emptyList(),
                            updatedAt = item.optString("updatedAt"),
                            description = item.optString("description"),
                            colorKey = item.optString("colorKey", "blue"),
                            hasTime = item.optBoolean("hasTime", true),
                            startTime = startRaw
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveNotes(context: Context, notes: List<Note>): Boolean {
        val array = JSONArray()
        notes.forEach { note ->
            array.put(
                JSONObject()
                    .put("id", note.id)
                    .put("text", note.text)
                    .put("updatedAt", note.updatedAt)
            )
        }
        val serialized = array.toString()
        val store = prefs(context)
        if (store.getString(KEY_NOTES, null) == serialized) return false
        store.edit().putString(KEY_NOTES, serialized).apply()
        return true
    }

    fun loadNotes(context: Context): List<Note> {
        val raw = prefs(context).getString(KEY_NOTES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        Note(
                            id = item.optString("id"),
                            text = item.optString("text"),
                            updatedAt = item.optString("updatedAt")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun refreshFromServer(context: Context): Boolean {
        val settings = PlannerSettingsStore(context).load()
        if (settings.syncWifiOnly && !isOnWifi(context)) {
            return false
        }
        val address = NetworkConfig.normalize(settings.serverBaseUrl) ?: return false
        DeviceConnection.initialize(context, address)
        val generation = DeviceConnection.generation
        var changed = false
        runCatching { CalendarTodoApiClient { "$address/api/calendar-todos" }.getAll() }.onSuccess { todos ->
            if (DeviceConnection.ifCurrent(generation) { saveTodos(context, todos) }) changed = true
        }
        runCatching { NoteApiClient { "$address/api/notes" }.getAll() }.onSuccess { notes ->
            if (DeviceConnection.ifCurrent(generation) { saveNotes(context, notes) }) changed = true
        }
        return changed
    }

    private fun isOnWifi(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}
