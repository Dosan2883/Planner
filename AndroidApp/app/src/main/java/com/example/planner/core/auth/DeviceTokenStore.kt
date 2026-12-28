package com.example.planner.core.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.planner.features.widgets.PlannerWidgetCache
import com.example.planner.features.widgets.PlannerWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class DeviceSession(
    val origin: String, val token: String, val spaceId: String, val deviceId: String,
    val deviceName: String, val role: String
)

private class DeviceTokenStore(context: Context) {
    private val preferences = context.getSharedPreferences("planner_device_v1", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("planner_device_v1", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("planner_device_v1", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }

    fun read(): DeviceSession? = runCatching {
        val raw = preferences.getString("session", null) ?: return null
        val encrypted = Base64.decode(raw, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, encrypted.copyOfRange(0, 12)))
        }
        val json = JSONObject(cipher.doFinal(encrypted, 12, encrypted.size - 12).decodeToString())
        DeviceSession(json.getString("origin"), json.getString("deviceToken"), json.getString("spaceId"),
            json.getString("deviceId"), json.getString("deviceName"), json.getString("role"))
    }.getOrNull()

    fun write(device: DeviceSession) {
        val json = JSONObject().put("origin", device.origin).put("deviceToken", device.token)
            .put("spaceId", device.spaceId).put("deviceId", device.deviceId)
            .put("deviceName", device.deviceName).put("role", device.role)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = Base64.encodeToString(cipher.iv + cipher.doFinal(json.toString().encodeToByteArray()), Base64.NO_WRAP)
        check(preferences.edit().putString("session", encrypted).commit())
    }

    fun clear() { preferences.edit().clear().commit() }
}

internal object DeviceConnection {
    data class Change(val generation: Long, val message: String? = null)

    private lateinit var context: Context
    private var store: DeviceTokenStore? = null
    private var saved: DeviceSession? = null
    private var origin = ""
    private val state = MutableStateFlow(Change(0))
    val changes = state.asStateFlow()
    val generation: Long get() = state.value.generation

    @Synchronized fun initialize(context: Context, address: String) {
        if (store == null) {
            this.context = context.applicationContext
            store = DeviceTokenStore(this.context)
            saved = store?.read()
            origin = address
            if (address.startsWith("https://") && saved?.origin != address) PlannerWidgetCache.clear(this.context)
        }
    }

    @Synchronized fun setOrigin(address: String) {
        if (origin == address) return
        origin = address
        changed()
    }

    @Synchronized fun current(address: String = origin): DeviceSession? =
        saved?.takeIf { it.origin == address && address == origin && it.origin.startsWith("https://") }

    @Synchronized fun connect(device: DeviceSession) {
        check(device.origin.startsWith("https://"))
        checkNotNull(store).write(device)
        saved = device
        origin = device.origin
        changed()
    }

    @Synchronized fun updateRole(device: DeviceSession, role: String) {
        if (saved?.token != device.token || saved?.role == role) return
        val update = device.copy(role = role)
        checkNotNull(store).write(update)
        saved = update
    }

    @Synchronized fun disconnect(device: DeviceSession, message: String) {
        if (saved?.token != device.token) return
        saved = null
        store?.clear()
        changed(message)
    }

    // A response begun before a space change must never repopulate the widget cache.
    @Synchronized fun ifCurrent(generation: Long, block: () -> Boolean): Boolean =
        this.generation == generation && block()

    private fun changed(message: String? = null) {
        if (store != null) {
            PlannerWidgetCache.clear(context)
            PlannerWidgetUpdater.refreshAllAsync(context)
        }
        state.value = Change(generation + 1, message)
    }
}
