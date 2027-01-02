package com.example.planner.features.settings.ui

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.planner.R
import com.example.planner.BuildConfig
import com.example.planner.core.network.NetworkConfig
import com.example.planner.core.settings.PlannerSettings
import com.example.planner.core.settings.StartScreen
import com.example.planner.databinding.ViewSettingsBinding

enum class SettingsTab {
    GENERAL,
    APP_INFO,
    CALENDAR_MEMO,
    SYNC_DEVICE,
    DATA
}

class SettingsController(
    private val context: Context,
    private val binding: ViewSettingsBinding,
    private val onBack: () -> Unit,
    private val onUpdateSettings: (PlannerSettings) -> Unit,
    private val onSyncNow: () -> Unit,
    private val onManageDevices: () -> Unit,
    private val onGeneratePairing: () -> Unit,
    private val onBackup: () -> Unit,
    private val onResetAll: () -> Unit
) {
    private var currentTab: SettingsTab = SettingsTab.GENERAL
    private var currentSettings: PlannerSettings = PlannerSettings()
    private var isBinding: Boolean = false

    fun getCurrentTab(): SettingsTab = currentTab

    fun setTab(tab: SettingsTab) {
        currentTab = tab
        renderTabState()
    }

    fun handleBack(): Boolean {
        return if (currentTab == SettingsTab.APP_INFO) {
            setTab(SettingsTab.GENERAL)
            true
        } else {
            false
        }
    }

    fun setup() = with(binding) {
        settingsVersionSummary.text = "${BuildConfig.VERSION_NAME} ›"
        settingsVersionDetail.text = BuildConfig.VERSION_NAME
        settingsBackButton.setOnClickListener {
            if (!handleBack()) onBack()
        }

        tabGeneral.setOnClickListener { setTab(SettingsTab.GENERAL) }
        tabCalendarMemo.setOnClickListener { setTab(SettingsTab.CALENDAR_MEMO) }
        tabSyncDevice.setOnClickListener { setTab(SettingsTab.SYNC_DEVICE) }
        tabData.setOnClickListener { setTab(SettingsTab.DATA) }

        switchDarkMode.setOnCheckedChangeListener { _, checked ->
            if (isBinding) return@setOnCheckedChangeListener
            onUpdateSettings(currentSettings.copy(darkMode = checked))
        }
        switchSystemTheme.setOnCheckedChangeListener { _, checked ->
            if (isBinding) return@setOnCheckedChangeListener
            onUpdateSettings(currentSettings.copy(systemTheme = checked))
        }
        switchStartup.setOnCheckedChangeListener { _, checked ->
            if (isBinding) return@setOnCheckedChangeListener
            onUpdateSettings(currentSettings.copy(launchAtStartup = checked))
        }
        rowStartScreen.setOnClickListener { showStartScreenPicker() }
        rowAppInfo.setOnClickListener { setTab(SettingsTab.APP_INFO) }
        buttonContactDeveloper.setOnClickListener {
            showInfoDialog("개발자 문의", "D-DAY Planner Android v${BuildConfig.VERSION_NAME}\n문의 사항은 프로젝트 저장소 이슈로 남겨 주세요.")
        }

        rowWeekStart.setOnClickListener { showWeekStartPicker() }
        switchShowPastDday.setOnCheckedChangeListener { _, checked ->
            if (isBinding) return@setOnCheckedChangeListener
            onUpdateSettings(currentSettings.copy(showPastDday = checked))
        }
        switchDdayNotification.setOnCheckedChangeListener { _, checked ->
            if (isBinding) return@setOnCheckedChangeListener
            onUpdateSettings(currentSettings.copy(ddayNotification = checked))
        }
        switchShowDdayMemo.setOnCheckedChangeListener { _, checked ->
            if (isBinding) return@setOnCheckedChangeListener
            onUpdateSettings(currentSettings.copy(showDdayMemo = checked))
        }
        switchMemoAutoSave.setOnCheckedChangeListener { _, checked ->
            if (isBinding) return@setOnCheckedChangeListener
            onUpdateSettings(currentSettings.copy(memoAutoSave = checked))
        }
        switchMemoConfirmDelete.setOnCheckedChangeListener { _, checked ->
            if (isBinding) return@setOnCheckedChangeListener
            onUpdateSettings(currentSettings.copy(memoConfirmDelete = checked))
        }

        switchAutoSync.setOnCheckedChangeListener { _, checked ->
            if (isBinding) return@setOnCheckedChangeListener
            onUpdateSettings(currentSettings.copy(autoSync = checked))
        }
        switchWifiOnly.setOnCheckedChangeListener { _, checked ->
            if (isBinding) return@setOnCheckedChangeListener
            onUpdateSettings(currentSettings.copy(syncWifiOnly = checked))
        }
        rowServerAddress.setOnClickListener { showServerAddressDialog() }
        buttonSyncNow.setOnClickListener { onSyncNow() }

        rowConnectedDevices.setOnClickListener { onManageDevices() }
        buttonConnectDevice.setOnClickListener { onManageDevices() }
        buttonGenerateQr.setOnClickListener { onGeneratePairing() }

        buttonBackupData.setOnClickListener { onBackup() }
        buttonRestoreData.setOnClickListener {
            showInfoDialog("데이터 복원", "동기화 서버에서 최신 데이터를 가져오려면 '동기화·기기' 탭의 '지금 동기화'를 실행해 주세요.")
        }
        buttonResetAllData.setOnClickListener {
            AlertDialog.Builder(context)
                .setTitle("전체 데이터 초기화")
                .setMessage("모든 일정과 메모가 삭제되며 되돌릴 수 없습니다. 계속할까요?")
                .setNegativeButton("취소", null)
                .setPositiveButton("초기화") { _, _ -> onResetAll() }
                .show()
        }

        renderTabState()
    }

    fun bind(settings: PlannerSettings) = with(binding) {
        currentSettings = settings
        isBinding = true
        try {
            switchDarkMode.isChecked = settings.darkMode
            switchDarkMode.isEnabled = !settings.systemTheme
            switchDarkMode.alpha = if (settings.systemTheme) 0.45f else 1f
            switchSystemTheme.isChecked = settings.systemTheme
            switchStartup.isChecked = settings.launchAtStartup
            valueStartScreen.text = "${settings.startScreen.label} ›"

            valueWeekStart.text = if (settings.weekStartsOnMonday) "월요일" else "일요일"
            switchShowPastDday.isChecked = settings.showPastDday
            switchDdayNotification.isChecked = settings.ddayNotification
            switchShowDdayMemo.isChecked = settings.showDdayMemo
            switchMemoAutoSave.isChecked = settings.memoAutoSave
            switchMemoConfirmDelete.isChecked = settings.memoConfirmDelete

            switchAutoSync.isChecked = settings.autoSync
            switchWifiOnly.isChecked = settings.syncWifiOnly
            valueServerAddress.text = settings.serverBaseUrl
            valueLastSync.text = settings.lastSyncedAt ?: "동기화 기록 없음"
        } finally {
            isBinding = false
        }
    }

    fun showSyncStatus(message: String?) = with(binding) {
        if (message.isNullOrBlank()) {
            syncStatusMessage.visibility = View.GONE
        } else {
            syncStatusMessage.text = message
            syncStatusMessage.visibility = View.VISIBLE
        }
    }

    private fun renderTabState() = with(binding) {
        val activePill = when (currentTab) {
            SettingsTab.GENERAL, SettingsTab.APP_INFO -> tabGeneral
            SettingsTab.CALENDAR_MEMO -> tabCalendarMemo
            SettingsTab.SYNC_DEVICE -> tabSyncDevice
            SettingsTab.DATA -> tabData
        }
        listOf(tabGeneral, tabCalendarMemo, tabSyncDevice, tabData).forEach { tab ->
            styleTabPill(tab, tab == activePill)
        }

        sectionGeneral.visibility = if (currentTab == SettingsTab.GENERAL) View.VISIBLE else View.GONE
        sectionAppInfo.visibility = if (currentTab == SettingsTab.APP_INFO) View.VISIBLE else View.GONE
        sectionCalendarMemo.visibility = if (currentTab == SettingsTab.CALENDAR_MEMO) View.VISIBLE else View.GONE
        sectionSyncDevice.visibility = if (currentTab == SettingsTab.SYNC_DEVICE) View.VISIBLE else View.GONE
        sectionData.visibility = if (currentTab == SettingsTab.DATA) View.VISIBLE else View.GONE
    }

    private fun styleTabPill(tab: TextView, active: Boolean) {
        if (active) {
            tab.setBackgroundResource(R.drawable.bg_tab_pill_active)
            tab.setTypeface(null, Typeface.BOLD)
        } else {
            tab.background = null
            tab.setTypeface(null, Typeface.NORMAL)
        }
    }

    private fun showStartScreenPicker() {
        val entries = StartScreen.entries
        val labels = entries.map { it.label }.toTypedArray()
        val checked = entries.indexOf(currentSettings.startScreen).coerceAtLeast(0)
        AlertDialog.Builder(context)
            .setTitle("시작 화면")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                onUpdateSettings(currentSettings.copy(startScreen = entries[which]))
                dialog.dismiss()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showWeekStartPicker() {
        val labels = arrayOf("일요일", "월요일")
        val checked = if (currentSettings.weekStartsOnMonday) 1 else 0
        AlertDialog.Builder(context)
            .setTitle("주 시작 요일")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                onUpdateSettings(currentSettings.copy(weekStartsOnMonday = which == 1))
                dialog.dismiss()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showServerAddressDialog() {
        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(currentSettings.serverBaseUrl)
            hint = "https://planner.example.com"
            setSelection(text.length)
        }
        AlertDialog.Builder(context)
            .setTitle("동기화 서버 주소")
            .setView(input)
            .setNegativeButton("취소", null)
            .setPositiveButton("저장") { _, _ ->
                val raw = NetworkConfig.normalize(input.text.toString())
                if (raw != null) {
                    onUpdateSettings(currentSettings.copy(serverBaseUrl = raw))
                    showSyncStatus("서버 주소를 저장했습니다.")
                    onSyncNow()
                } else {
                    showSyncStatus("공용 서버의 HTTPS 주소를 입력해 주세요.")
                }
            }
            .show()
    }

    private fun showInfoDialog(title: String, message: String) {
        AlertDialog.Builder(context)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("확인", null)
            .show()
    }
}
