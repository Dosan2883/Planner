package com.example.planner.core.settings

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import com.example.planner.core.network.NetworkConfig

enum class StartScreen(val key: String, val label: String) {
    HOME("home", "홈"),
    CALENDAR("calendar", "캘린더"),
    MEMO("memo", "메모");

    companion object {
        fun fromKey(key: String?): StartScreen =
            entries.firstOrNull { it.key == key } ?: HOME
    }
}

data class PlannerSettings(
    val darkMode: Boolean = false,
    val systemTheme: Boolean = false,
    val launchAtStartup: Boolean = false,
    val startScreen: StartScreen = StartScreen.HOME,
    val weekStartsOnMonday: Boolean = false,
    val showPastDday: Boolean = true,
    val ddayNotification: Boolean = true,
    val showDdayMemo: Boolean = true,
    val memoAutoSave: Boolean = true,
    val memoConfirmDelete: Boolean = true,
    val autoSync: Boolean = true,
    val syncWifiOnly: Boolean = false,
    val serverBaseUrl: String = NetworkConfig.DEFAULT_SERVER_BASE_URL,
    val lastSyncedAt: String? = null
)

class PlannerSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): PlannerSettings = PlannerSettings(
        darkMode = prefs.getBoolean(KEY_DARK_MODE, false),
        systemTheme = prefs.getBoolean(KEY_SYSTEM_THEME, false),
        launchAtStartup = prefs.getBoolean(KEY_LAUNCH_AT_STARTUP, false),
        startScreen = StartScreen.fromKey(prefs.getString(KEY_START_SCREEN, StartScreen.HOME.key)),
        weekStartsOnMonday = prefs.getBoolean(KEY_WEEK_STARTS_MONDAY, false),
        showPastDday = prefs.getBoolean(KEY_SHOW_PAST_DDAY, true),
        ddayNotification = prefs.getBoolean(KEY_DDAY_NOTIFICATION, true),
        showDdayMemo = prefs.getBoolean(KEY_SHOW_DDAY_MEMO, true),
        memoAutoSave = prefs.getBoolean(KEY_MEMO_AUTO_SAVE, true),
        memoConfirmDelete = prefs.getBoolean(KEY_MEMO_CONFIRM_DELETE, true),
        autoSync = prefs.getBoolean(KEY_AUTO_SYNC, true),
        syncWifiOnly = prefs.getBoolean(KEY_SYNC_WIFI_ONLY, false),
        serverBaseUrl = prefs.getString(KEY_SERVER_BASE_URL, NetworkConfig.DEFAULT_SERVER_BASE_URL)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: NetworkConfig.DEFAULT_SERVER_BASE_URL,
        lastSyncedAt = prefs.getString(KEY_LAST_SYNCED_AT, null)
    )

    fun save(settings: PlannerSettings) {
        prefs.edit()
            .putBoolean(KEY_DARK_MODE, settings.darkMode)
            .putBoolean(KEY_SYSTEM_THEME, settings.systemTheme)
            .putBoolean(KEY_LAUNCH_AT_STARTUP, settings.launchAtStartup)
            .putBoolean(KEY_WEEK_STARTS_MONDAY, settings.weekStartsOnMonday)
            .putString(KEY_START_SCREEN, settings.startScreen.key)
            .putBoolean(KEY_SHOW_PAST_DDAY, settings.showPastDday)
            .putBoolean(KEY_DDAY_NOTIFICATION, settings.ddayNotification)
            .putBoolean(KEY_SHOW_DDAY_MEMO, settings.showDdayMemo)
            .putBoolean(KEY_MEMO_AUTO_SAVE, settings.memoAutoSave)
            .putBoolean(KEY_MEMO_CONFIRM_DELETE, settings.memoConfirmDelete)
            .putBoolean(KEY_AUTO_SYNC, settings.autoSync)
            .putBoolean(KEY_SYNC_WIFI_ONLY, settings.syncWifiOnly)
            .putString(KEY_SERVER_BASE_URL, settings.serverBaseUrl)
            .putString(KEY_LAST_SYNCED_AT, settings.lastSyncedAt)
            .apply()
        NetworkConfig.updateServerBaseUrl(settings.serverBaseUrl)
    }

    fun applyTheme(settings: PlannerSettings) {
        val targetMode = when {
            settings.systemTheme -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            settings.darkMode -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_NO
        }
        if (AppCompatDelegate.getDefaultNightMode() != targetMode) {
            AppCompatDelegate.setDefaultNightMode(targetMode)
        }
    }

    companion object {
        private const val PREFS_NAME = "planner_settings"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_SYSTEM_THEME = "system_theme"
        private const val KEY_LAUNCH_AT_STARTUP = "launch_at_startup"
        private const val KEY_START_SCREEN = "start_screen"
        private const val KEY_WEEK_STARTS_MONDAY = "week_starts_monday"
        private const val KEY_SHOW_PAST_DDAY = "show_past_dday"
        private const val KEY_DDAY_NOTIFICATION = "dday_notification"
        private const val KEY_SHOW_DDAY_MEMO = "show_dday_memo"
        private const val KEY_MEMO_AUTO_SAVE = "memo_auto_save"
        private const val KEY_MEMO_CONFIRM_DELETE = "memo_confirm_delete"
        private const val KEY_AUTO_SYNC = "auto_sync"
        private const val KEY_SYNC_WIFI_ONLY = "sync_wifi_only"
        private const val KEY_SERVER_BASE_URL = "server_base_url"
        private const val KEY_LAST_SYNCED_AT = "last_synced_at"
    }
}
