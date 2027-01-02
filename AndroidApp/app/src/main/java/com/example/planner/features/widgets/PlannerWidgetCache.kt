package com.example.planner.features.widgets

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.example.planner.core.auth.DeviceConnection
import com.example.planner.core.network.NetworkConfig
import com.example.planner.core.settings.PlannerSettingsStore
import com.example.planner.features.calendarTodos.data.CalendarTodoApiClient
import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.notes.data.NoteApiClient
import com.example.planner.features.notes.model.Note
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object PlannerWidgetCache {
    private const val PREFS_NAME = "planner_widget_cache"
    private const val KEY_TODOS = "todos_json"
    private const val KEY_NOTES = "notes_json"
    private const val KEY_ALIAS = "planner_widget_cache_v1"
    private const val ENCRYPTED_PREFIX = "enc1:"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    @Synchronized private fun read(context: Context, name: String): String? {
        val store = prefs(context)
        val value = store.getString(name, null) ?: return null
        return try {
            if (!value.startsWith(ENCRYPTED_PREFIX)) {
                // Preserve the legacy value if migration cannot be saved.
                write(context, name, value)
                value
            } else {
                val bytes = Base64.decode(value.removePrefix(ENCRYPTED_PREFIX), Base64.NO_WRAP)
                require(bytes.size > 12)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
                cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
            }
        } catch (error: Exception) {
            Log.w("PlannerWidgetCache", "Widget cache could not be read or migrated", error)
            null
        }
    }

    @Synchronized private fun write(context: Context, name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encoded = Base64.encodeToString(cipher.iv + cipher.doFinal(value.encodeToByteArray()), Base64.NO_WRAP)
        check(prefs(context).edit().putString(name, ENCRYPTED_PREFIX + encoded).commit())
    }

    @Synchronized fun clear(context: Context) {
        prefs(context).edit().clear().commit()
    }

    @Synchronized fun saveTodos(context: Context, todos: List<CalendarTodo>): Boolean {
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
        val previous = read(context, KEY_TODOS)
        if (previous == null && prefs(context).getString(KEY_TODOS, null)?.startsWith(ENCRYPTED_PREFIX) == false) return false
        if (previous == serialized) return false
        try { write(context, KEY_TODOS, serialized) }
        catch (error: Exception) { Log.w("PlannerWidgetCache", "Widget cache could not be saved", error); return false }
        return true
    }

    fun loadTodos(context: Context): List<CalendarTodo> {
        val raw = read(context, KEY_TODOS) ?: return emptyList()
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

    @Synchronized fun saveNotes(context: Context, notes: List<Note>): Boolean {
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
        val previous = read(context, KEY_NOTES)
        if (previous == null && prefs(context).getString(KEY_NOTES, null)?.startsWith(ENCRYPTED_PREFIX) == false) return false
        if (previous == serialized) return false
        try { write(context, KEY_NOTES, serialized) }
        catch (error: Exception) { Log.w("PlannerWidgetCache", "Widget cache could not be saved", error); return false }
        return true
    }

    fun loadNotes(context: Context): List<Note> {
        val raw = read(context, KEY_NOTES) ?: return emptyList()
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
