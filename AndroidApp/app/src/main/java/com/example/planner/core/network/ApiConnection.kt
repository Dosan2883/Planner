package com.example.planner.core.network

import java.net.HttpURLConnection
import java.net.URL

// 서버 요청에 공통 제한 시간을 적용합니다.
internal fun openApiConnection(address: String, method: String): HttpURLConnection =
    (URL(address).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 5_000
        readTimeout = 5_000
    }

// 응답 본문을 읽고 HTTP 오류를 알린 뒤 연결을 정리합니다.
internal inline fun <T> HttpURLConnection.useApiResponse(block: (String) -> T): T {
    try {
        val statusCode = responseCode
        val body = if (statusCode in 200..299) {
            inputStream.bufferedReader().use { it.readText() }
        } else {
            errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        }
        if (statusCode !in 200..299) error("서버 오류 $statusCode: $body")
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
