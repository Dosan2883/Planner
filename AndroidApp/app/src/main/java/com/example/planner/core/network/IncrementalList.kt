package com.example.planner.core.network

import com.example.planner.core.auth.DeviceConnection
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.temporal.ChronoUnit

internal class IncrementalList<T>(private val parse: (JSONObject) -> T) {
    private var generation = -1L
    private var cursor: Instant? = null
    private val items = mutableMapOf<String, T>()

    @Synchronized fun load(url: String): List<T> {
        val current = DeviceConnection.generation
        val prior = cursor?.takeIf { generation == current && Instant.now().isBefore(it.plus(29, ChronoUnit.DAYS)) }
        val response = apiRequest(url + (prior?.let { "?updatedAfter=$it" } ?: ""), "GET")
        val json = JSONArray(response.body)
        val merged = if (prior == null) mutableMapOf() else items.toMutableMap()
        for (index in 0 until json.length()) {
            val item = json.getJSONObject(index)
            val id = item.getString("id")
            if (item.isNull("deletedAt")) merged[id] = parse(item)
            else merged.remove(id)
        }
        if (current != DeviceConnection.generation) throw ApiFailure(401, "동기화 공간이 변경되었습니다.")
        generation = current
        cursor = response.cursor
        items.clear()
        items.putAll(merged)
        return merged.values.toList()
    }
}
