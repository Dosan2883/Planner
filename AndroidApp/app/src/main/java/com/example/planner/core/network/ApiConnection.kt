package com.example.planner.core.network

import com.example.planner.core.auth.DeviceConnection
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant

internal class ApiFailure(val status: Int, message: String, val current: JSONObject? = null, cause: Throwable? = null) : IOException(message, cause)
internal data class ApiResponse(val body: String, val cursor: Instant?)

internal fun apiRequest(
    address: String, method: String, json: JSONObject? = null, version: Int? = null,
    requestId: String? = null, anonymous: Boolean = false
): ApiResponse {
    val uri = URI(address)
    val origin = NetworkConfig.normalize("${uri.scheme}://${uri.rawAuthority}")
        ?: throw ApiFailure(400, "공용 서버에는 HTTPS 주소를 사용해 주세요.")
    val generation = DeviceConnection.generation
    val device = if (anonymous) null else DeviceConnection.current(origin)
    if (!anonymous && origin.startsWith("https://") && device == null)
        throw ApiFailure(401, "기기가 연결되어 있지 않습니다. 설정에서 연결해 주세요.")
    val connection = uri.toURL().openConnection() as HttpURLConnection
    try {
        connection.requestMethod = method
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.instanceFollowRedirects = false
        if (device != null) connection.setRequestProperty("Authorization", "Bearer ${device.token}")
        if (version != null) connection.setRequestProperty("If-Match", "\"$version\"")
        if (requestId != null) connection.setRequestProperty("Idempotency-Key", requestId)
        if (json != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(json.toString()) }
        }
        val status = connection.responseCode
        if (status !in 200..299) {
            val error = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            val detail = runCatching { JSONObject(error.orEmpty()) }.getOrNull()
            if (status == 401 && device != null)
                DeviceConnection.disconnect(device, "기기 연결이 해제되었습니다. 설정에서 다시 연결해 주세요.")
            val message = when (status) {
                400 -> detail?.optString("message")?.takeIf { it.isNotBlank() } ?: "입력값을 확인해 주세요."
                401 -> "기기 연결이 해제되었습니다. 설정에서 다시 연결해 주세요."
                403 -> "기기 권한 또는 서버 초대 코드를 확인해 주세요."
                404 -> "항목을 찾을 수 없습니다. 코드를 다시 확인해 주세요."
                409 -> detail?.optString("message")?.takeIf { it.isNotBlank() } ?: "다른 기기에서 항목을 변경했습니다."
                429 -> "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."
                else -> "서버 응답 오류 ($status)"
            }
            throw ApiFailure(status, message, detail?.optJSONObject("current"))
        }
        val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        if (!anonymous && generation != DeviceConnection.generation)
            throw ApiFailure(401, "동기화 공간이 변경되었습니다.")
        val cursor = connection.getHeaderField("X-Planner-Sync-At")
            ?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant() }.getOrNull() }
        return ApiResponse(body, cursor)
    } catch (error: ApiFailure) {
        throw error
    } catch (error: IOException) {
        throw ApiFailure(0, "서버에 연결할 수 없습니다. 네트워크와 서버 주소를 확인해 주세요.", cause = error)
    } finally {
        connection.disconnect()
    }
}
