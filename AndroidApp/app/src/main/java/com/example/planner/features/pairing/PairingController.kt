package com.example.planner.features.pairing

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.text.InputType
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.planner.core.auth.DeviceConnection
import com.example.planner.core.auth.DeviceSession
import com.example.planner.core.network.NetworkConfig
import com.example.planner.core.network.apiRequest
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

internal class PairingController(
    private val activity: AppCompatActivity,
    private val onServerConnected: (String) -> Unit
) {
    private val scan = activity.registerForActivityResult(ScanContract()) { result ->
        val payload = result.contents ?: return@registerForActivityResult
        val uri = android.net.Uri.parse(payload)
        val origin = uri.getQueryParameterSafely("server")?.let(NetworkConfig::normalize)
        val code = uri.getQueryParameterSafely("code")
        if (uri.scheme != "planner-pair" || uri.host != "v1" || origin?.startsWith("https://") != true ||
            code?.matches(Regex("pln_pair_[A-Za-z0-9_-]{32}")) != true) {
            notice("QR 코드를 확인해 주세요.")
        } else enroll("claim", origin, code)
    }

    fun show() {
        val current = DeviceConnection.current()
        if (current != null) {
            showDevices(current)
            return
        }
        val actions = arrayOf("새 동기화 공간 만들기", "QR 스캔으로 연결", "수동 코드로 연결", "복구 키로 주 기기 복구")
        AlertDialog.Builder(activity).setTitle("동기화 공간").setItems(actions) { _, index ->
            when (index) {
                0 -> enroll("create")
                1 -> scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt("주 기기의 페어링 QR을 스캔하세요.").setBeepEnabled(false))
                2 -> enroll("claim")
                3 -> enroll("recover")
            }
        }.setNegativeButton("닫기", null).show()
    }

    fun showPairingOptions() {
        val current = DeviceConnection.current() ?: return show()
        perform {
            val role = devices(current).firstOrNull { it.optString("deviceId") == current.deviceId }?.optString("role")
            if (role != "primary") {
                notice("주 기기에서만 페어링 코드를 만들 수 있습니다.")
                return@perform
            }
            AlertDialog.Builder(activity).setTitle("새 기기 연결").setItems(arrayOf("QR 코드", "일회용 코드")) { _, index ->
                issue(current, if (index == 0) "qr" else "manual")
            }.setNegativeButton("닫기", null).show()
        }
    }

    private fun enroll(kind: String, scannedOrigin: String? = null, scannedCode: String? = null) {
        val title = when (kind) {
            "create" -> "새 동기화 공간 만들기"
            "recover" -> "복구 키로 주 기기 복구"
            else -> if (scannedCode == null) "일회용 코드 연결" else "QR로 기기 연결"
        }
        val content = column()
        val originInput = EditText(activity).apply {
            hint = "https://planner.example.com"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(scannedOrigin ?: NetworkConfig.SERVER_BASE_URL.takeIf { it.startsWith("https://") }.orEmpty())
            isEnabled = scannedOrigin == null
        }
        val name = EditText(activity).apply { hint = "기기 이름"; setText(Build.MODEL) }
        val codeInput = EditText(activity).apply {
            hint = when (kind) { "create" -> "서버 초대 코드"; "recover" -> "복구 키"; else -> "일회용 코드" }
            inputType = InputType.TYPE_CLASS_TEXT or
                if (kind == "claim") InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS else InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val status = TextView(activity)
        content.addView(originInput)
        content.addView(name)
        if (scannedCode == null) content.addView(codeInput)
        content.addView(status)
        val dialog = AlertDialog.Builder(activity).setTitle(title).setView(content)
            .setNegativeButton("닫기", null).setPositiveButton("연결", null).show()
        val start = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        start.setOnClickListener {
            val origin = NetworkConfig.normalize(originInput.text.toString())
            val deviceName = name.text.toString().trim()
            val code = scannedCode ?: codeInput.text.toString().trim()
            if (origin?.startsWith("https://") != true || deviceName.length !in 1..100 || code.length > 256 ||
                (kind != "create" && code.isBlank())) {
                status.text = "HTTPS 서버 주소와 기기 이름, 연결 코드를 확인해 주세요."
                return@setOnClickListener
            }
            start.isEnabled = false
            val generation = DeviceConnection.generation
            perform(onError = { status.text = it; start.isEnabled = true }) {
                val body = JSONObject().put("deviceName", deviceName).put("platform", "android")
                val path = when (kind) {
                    "create" -> { body.put("serverInviteCode", code); "/api/spaces" }
                    "recover" -> { body.put("recoveryKey", code); "/api/spaces/recover" }
                    else -> { body.put("code", code); "/api/pairing/claim" }
                }
                var response = request(origin, "POST", path, body, anonymous = true)
                if (response.optString("status") == "awaiting_approval") {
                    val claim = JSONObject().put("claimToken", response.getString("claimToken"))
                    val expires = OffsetDateTime.parse(response.getString("expiresAt")).toInstant()
                    while (dialog.isShowing && generation == DeviceConnection.generation &&
                        response.optString("status") == "awaiting_approval") {
                        val remaining = Duration.between(Instant.now(), expires).seconds
                        if (remaining < 0) error("페어링 코드가 만료되었습니다.")
                        status.text = "주 기기의 승인 대기 중 · ${remaining}초"
                        delay(2500)
                        if (!dialog.isShowing) return@perform
                        response = request(origin, "POST", "/api/pairing/claim/status", claim, anonymous = true)
                    }
                }
                if (generation != DeviceConnection.generation) return@perform
                val credentials = DeviceSession(origin, response.getString("deviceToken"), response.getString("spaceId"),
                    response.getString("deviceId"), response.getString("deviceName"), response.getString("role"))
                DeviceConnection.connect(credentials)
                onServerConnected(origin)
                if (dialog.isShowing) dialog.dismiss()
                if (!response.isNull("recoveryKey")) showRecovery(response.getString("recoveryKey"))
            }
        }
    }

    private fun showRecovery(key: String) {
        val content = column()
        content.addView(TextView(activity).apply {
            text = "복구 키는 지금 한 번만 표시됩니다. 주 기기를 잃어버렸을 때 이 키가 필요합니다.\n\n$key"
            setTextIsSelectable(true)
        })
        val check = CheckBox(activity).apply { text = "안전하게 보관했습니다." }
        content.addView(check)
        val dialog = AlertDialog.Builder(activity).setTitle("복구 키 보관").setView(content)
            .setCancelable(false).setPositiveButton("완료", null).setNeutralButton("복사", null).show()
        val complete = dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply { isEnabled = false }
        check.setOnCheckedChangeListener { _, checked -> complete.isEnabled = checked }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val clip = ClipData.newPlainText("Planner 복구 키", key)
            if (Build.VERSION.SDK_INT >= 24) {
                clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
            }
            (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
        }
    }

    private fun showDevices(current: DeviceSession) = perform {
        val devices = devices(current)
        val primary = devices.firstOrNull { it.optString("deviceId") == current.deviceId }?.optString("role") == "primary"
        val names = devices.map {
            val self = if (it.optString("deviceId") == current.deviceId) " (이 기기)" else ""
            val role = if (it.optString("role") == "primary") "주 기기" else "보조 기기"
            "${it.optString("deviceName")}$self · $role"
        }
        val builder = AlertDialog.Builder(activity).setTitle("연결된 기기")
            .setItems(names.toTypedArray()) { _, index ->
                val target = devices[index]
                val self = target.optString("deviceId") == current.deviceId
                if (target.optString("role") != "primary" && (primary || self)) manage(current, target, names[index], primary)
                else AlertDialog.Builder(activity).setMessage(names[index]).setPositiveButton("확인", null).show()
            }.setNegativeButton("닫기", null)
        if (primary) builder.setPositiveButton("새 기기 연결") { _, _ -> showPairingOptions() }
        builder.show()
    }

    private fun manage(current: DeviceSession, target: JSONObject, name: String, primary: Boolean) {
        val id = target.getString("deviceId")
        val builder = AlertDialog.Builder(activity).setTitle(name).setMessage("이 기기의 연결을 해제할까요?")
            .setNegativeButton("취소", null)
            .setPositiveButton("연결 해제") { _, _ -> perform {
                request(current.origin, "DELETE", "/api/devices/$id")
                if (id == current.deviceId) DeviceConnection.disconnect(current, "이 기기의 연결을 해제했습니다.")
                else showDevices(current)
            } }
        if (primary) builder.setNeutralButton("주 기기 권한 넘기기") { _, _ ->
            AlertDialog.Builder(activity).setMessage("$name 에 주 기기 권한을 넘길까요?")
                .setNegativeButton("취소", null).setPositiveButton("권한 넘기기") { _, _ -> perform {
                    request(current.origin, "POST", "/api/devices/$id/promote")
                    DeviceConnection.updateRole(current, "secondary")
                    showDevices(current)
                } }.show()
        }
        builder.show()
    }

    private fun issue(current: DeviceSession, mode: String) = perform {
        val generation = DeviceConnection.generation
        val info = request(current.origin, "POST", "/api/pairing", JSONObject().put("mode", mode))
        val id = info.getString("pairingId")
        val expires = OffsetDateTime.parse(info.getString("expiresAt")).toInstant()
        val content = column()
        if (mode == "qr") content.addView(ImageView(activity).apply {
            setImageBitmap(qrBitmap(info.getString("qrPayload")))
            adjustViewBounds = true
            contentDescription = "기기 연결 QR"
        }) else content.addView(TextView(activity).apply { text = info.getString("manualCode"); textSize = 24f })
        val time = TextView(activity)
        content.addView(time)
        val status = TextView(activity)
        content.addView(status)
        val dialog = AlertDialog.Builder(activity).setTitle("새 기기 연결").setView(content)
            .setNegativeButton("닫기", null).setPositiveButton("연결 승인", null).show()
        val approve = dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply { isEnabled = false }
        var terminal = false
        approve.setOnClickListener {
            approve.isEnabled = false
            perform(onError = { status.text = it; approve.isEnabled = true }) {
                request(current.origin, "POST", "/api/pairing/$id/approve")
                status.text = "연결을 승인했습니다."
            }
        }
        dialog.setOnDismissListener {
            if (!terminal && generation == DeviceConnection.generation) activity.lifecycleScope.launch {
                try { request(current.origin, "DELETE", "/api/pairing/$id") }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { android.util.Log.w("PlannerPairing", "Pairing cancellation failed", error) }
            }
        }
        var tick = 0
        try {
            while (dialog.isShowing && generation == DeviceConnection.generation && !terminal) {
                val remaining = Duration.between(Instant.now(), expires).seconds
                time.text = if (remaining >= 0) "남은 시간 ${remaining}초" else "코드가 만료되었습니다."
                if (remaining < 0) { terminal = true; approve.isEnabled = false; break }
                if (tick++ % 3 == 0) {
                    val state = request(current.origin, "GET", "/api/pairing/$id")
                    when (state.optString("status")) {
                        "awaiting_approval" -> {
                            val platform = when (state.optString("pendingPlatform")) {
                                "android" -> "Android"
                                "electron" -> "PC"
                                else -> state.optString("pendingPlatform")
                            }
                            status.text = "${state.optString("pendingDeviceName")} ($platform) 기기가 연결을 요청했습니다."
                            approve.isEnabled = true
                        }
                        "completed", "cancelled", "expired" -> {
                            terminal = true
                            approve.isEnabled = false
                            status.text = if (state.optString("status") == "completed") "기기 연결이 완료되었습니다." else "페어링이 종료되었습니다."
                        }
                    }
                }
                delay(1000)
            }
        } finally {
            if (generation != DeviceConnection.generation && dialog.isShowing) dialog.dismiss()
        }
    }

    private suspend fun devices(current: DeviceSession): List<JSONObject> = withContext(Dispatchers.IO) {
        val data = JSONArray(apiRequest(current.origin + "/api/devices", "GET").body)
        List(data.length()) { data.getJSONObject(it) }.also { devices ->
            devices.firstOrNull { it.optString("deviceId") == current.deviceId }?.let {
                DeviceConnection.updateRole(current, it.getString("role"))
            }
        }
    }

    private suspend fun request(origin: String, method: String, path: String, body: JSONObject? = null,
        anonymous: Boolean = false): JSONObject = withContext(Dispatchers.IO) {
        val result = apiRequest(origin + path, method, body, anonymous = anonymous)
        if (result.body.isBlank()) JSONObject() else JSONObject(result.body)
    }

    private fun perform(onError: (String) -> Unit = ::notice, work: suspend () -> Unit) = activity.lifecycleScope.launch {
        try { work() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { onError(error.message ?: "기기 요청을 완료하지 못했습니다.") }
    }

    private fun notice(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()

    private fun column() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        val padding = (20 * resources.displayMetrics.density).toInt()
        setPadding(padding, padding / 2, padding, padding / 2)
    }

    private fun qrBitmap(payload: String): Bitmap {
        val pixels = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 320, 320)
        val colors = IntArray(pixels.width * pixels.height) { index ->
            if (pixels[index % pixels.width, index / pixels.width]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(colors, pixels.width, pixels.height, Bitmap.Config.ARGB_8888)
    }

    private fun android.net.Uri.getQueryParameterSafely(name: String): String? =
        runCatching { getQueryParameter(name) }.getOrNull()
}
