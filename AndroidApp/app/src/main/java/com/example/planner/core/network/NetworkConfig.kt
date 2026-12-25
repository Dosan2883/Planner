package com.example.planner.core.network

object NetworkConfig {
    // 실제 핸드폰과 PC가 같은 Wi-Fi에 연결되어 있어야 합니다.
    const val DEFAULT_SERVER_BASE_URL = "http://192.168.219.127:5050"

    @Volatile
    var SERVER_BASE_URL: String = DEFAULT_SERVER_BASE_URL
        private set

    fun updateServerBaseUrl(url: String) {
        val normalized = url.trim().trimEnd('/')
        if (normalized.startsWith("http://") || normalized.startsWith("https://")) {
            SERVER_BASE_URL = normalized
        }
    }
}

