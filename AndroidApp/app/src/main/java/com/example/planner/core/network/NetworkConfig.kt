package com.example.planner.core.network

import com.example.planner.BuildConfig
import com.example.planner.core.auth.DeviceConnection
import java.net.URI

object NetworkConfig {
    val DEFAULT_SERVER_BASE_URL: String = normalize(BuildConfig.DEFAULT_SERVER_BASE_URL)
        ?: if (BuildConfig.DEBUG) "http://10.0.2.2:5050" else "https://localhost"

    @Volatile var SERVER_BASE_URL: String = DEFAULT_SERVER_BASE_URL
        private set

    fun normalize(url: String): String? = runCatching {
        val uri = URI(url.trim())
        require(uri.host != null && uri.rawUserInfo == null && uri.rawQuery == null && uri.fragment == null)
        require(uri.path.isEmpty() || uri.path == "/")
        val scheme = uri.scheme.lowercase()
        val host = uri.host.lowercase()
        require(uri.port == -1 || uri.port in 1..65535)
        require(scheme == "https" || (BuildConfig.DEBUG && scheme == "http" && host in setOf("localhost", "127.0.0.1", "10.0.2.2")))
        val port = if (uri.port == -1 || scheme == "https" && uri.port == 443 || scheme == "http" && uri.port == 80)
            "" else ":${uri.port}"
        "$scheme://$host$port"
    }.getOrNull()

    fun updateServerBaseUrl(url: String) {
        val address = normalize(url) ?: DEFAULT_SERVER_BASE_URL
        SERVER_BASE_URL = address
        DeviceConnection.setOrigin(address)
    }
}
