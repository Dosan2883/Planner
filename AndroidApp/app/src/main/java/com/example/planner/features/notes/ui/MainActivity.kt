package com.example.planner.features.notes.ui

import androidx.lifecycle.repeatOnLifecycle

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.planner.core.auth.DeviceConnection
import com.example.planner.features.pairing.PairingController
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.example.planner.R
import com.example.planner.core.network.NetworkConfig
import com.example.planner.core.settings.PlannerSettings
import com.example.planner.core.settings.PlannerSettingsStore
import com.example.planner.core.settings.StartScreen
import com.example.planner.databinding.ActivityMainBinding
import com.example.planner.features.calendarTodos.dday.ui.DdayTodoAdapter
import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.calendarTodos.ui.CalendarGridAdapter
import com.example.planner.features.calendarTodos.ui.CalendarTodoAdapter
import com.example.planner.features.calendarTodos.ui.CalendarTodosUiState
import com.example.planner.features.calendarTodos.ui.CalendarTodosViewModel
import com.example.planner.features.calendarTodos.ui.ScheduleEditBottomSheet
import com.example.planner.features.settings.ui.SettingsController
import com.example.planner.features.settings.ui.SettingsTab
import com.example.planner.features.widgets.PlannerWidgetCache
import com.example.planner.features.widgets.PlannerWidgetUpdater
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private enum class Screen {
        HOME,
        CALENDAR,
        MEMO_LIST,
        MEMO_EDIT,
        SETTINGS
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var settingsStore: PlannerSettingsStore
    private lateinit var settingsController: SettingsController
    private var settings: PlannerSettings = PlannerSettings()

    private val notesViewModel: NotesViewModel by viewModels()
    private val calendarViewModel: CalendarTodosViewModel by viewModels()

    private var currentScreen: Screen = Screen.HOME
    private lateinit var pairingController: PairingController
    private var scheduleEditor: BottomSheetDialog? = null
    private var displayGeneration = 0L
    private var editingNoteVersion: Int? = null
    private var editingNoteId: String? = null
    private var editingDraftKey: String = UUID.randomUUID().toString()
    private var lastSavedNoteText: String = ""
    private var isSettingEditorText: Boolean = false
    private var isMemoSaving: Boolean = false
    private var autoSaveJob: Job? = null

    private val noteAdapter = NoteAdapter { note ->
        notesViewModel.selectNote(note.id)
        openMemoEditor(note.id, note.text, note.version)
    }

    private val calendarGridAdapter = CalendarGridAdapter { date ->
        calendarViewModel.selectDate(date)
    }

    private val ddayAdapter = DdayTodoAdapter(
        onSelect = { dday -> openScheduleEditor(dday.source) },
        onToggle = { dday -> calendarViewModel.toggleTodo(dday.id, dday.isCompleted, dday.source.version) }
    )

    private val calendarTodoAdapter = CalendarTodoAdapter { todo ->
        openScheduleEditor(todo)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        settingsStore = PlannerSettingsStore(this)
        settings = settingsStore.load()
        NetworkConfig.updateServerBaseUrl(settings.serverBaseUrl)
        DeviceConnection.initialize(this, NetworkConfig.SERVER_BASE_URL)
        settings = settings.copy(serverBaseUrl = NetworkConfig.SERVER_BASE_URL)
        settingsStore.applyTheme(settings)

        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySystemBarInsets()
        setupBackNavigation()
        setupHomeScreen()
        setupCalendarScreen()
        setupMemoScreens()
        pairingController = PairingController(this, ::onServerConnected)
        setupSettingsScreen()

        calendarViewModel.setShowPastDday(settings.showPastDday)
        ddayAdapter.setShowMemo(settings.showDdayMemo)

        val currentDeviceId = DeviceConnection.current()?.deviceId
        if (savedInstanceState != null &&
            savedInstanceState.getString(STATE_DEVICE_ID) == currentDeviceId &&
            (!settings.serverBaseUrl.startsWith("https://") || currentDeviceId != null)) {
            val savedScreen = savedInstanceState.getString(STATE_SCREEN)
                ?.let { runCatching { Screen.valueOf(it) }.getOrNull() }
                ?: Screen.HOME
            val savedTab = savedInstanceState.getString(STATE_SETTINGS_TAB)
                ?.let { runCatching { SettingsTab.valueOf(it) }.getOrNull() }
                ?: SettingsTab.GENERAL
            settingsController.setTab(savedTab)
            editingNoteId = savedInstanceState.getString(STATE_EDITING_NOTE_ID)
            editingNoteVersion = savedInstanceState.getInt(STATE_NOTE_VERSION).takeIf { it > 0 }
            editingDraftKey = savedInstanceState.getString(STATE_EDITING_DRAFT_KEY) ?: UUID.randomUUID().toString()
            lastSavedNoteText = savedInstanceState.getString(STATE_LAST_SAVED_NOTE_TEXT).orEmpty()
            showScreen(savedScreen)
        } else {
            val initialScreen = when (settings.startScreen) {
                StartScreen.HOME -> Screen.HOME
                StartScreen.CALENDAR -> Screen.CALENDAR
                StartScreen.MEMO -> Screen.MEMO_LIST
            }
            showScreen(initialScreen)
        }

        handleWidgetIntent(intent)
        observeConnection()
        observeNotes()
        observeCalendar()
        if (currentDeviceId == null && settings.serverBaseUrl.startsWith("https://")) clearMemoEditor()
        syncAllNow(manual = false)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        val current = DeviceConnection.current()
        if (settings.serverBaseUrl.startsWith("https://") &&
            (current == null || current.deviceId != savedInstanceState.getString(STATE_DEVICE_ID))) {
            clearMemoEditor()
            if (currentScreen == Screen.MEMO_EDIT) showScreen(Screen.MEMO_LIST)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntent(intent)
    }

    private fun handleWidgetIntent(targetIntent: Intent?) {
        val destination = targetIntent?.getStringExtra(PlannerWidgetUpdater.EXTRA_WIDGET_DESTINATION) ?: return
        targetIntent.removeExtra(PlannerWidgetUpdater.EXTRA_WIDGET_DESTINATION)
        when (destination) {
            PlannerWidgetUpdater.DEST_CALENDAR -> showScreen(Screen.CALENDAR)
            PlannerWidgetUpdater.DEST_MEMO -> showScreen(Screen.MEMO_LIST)
            PlannerWidgetUpdater.DEST_ADD_SCHEDULE -> {
                showScreen(Screen.CALENDAR)
                binding.root.post {
                    if (!isFinishing && !isDestroyed) {
                        openScheduleEditor(editingTodo = null)
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SCREEN, currentScreen.name)
        outState.putString(STATE_SETTINGS_TAB, settingsController.getCurrentTab().name)
        outState.putString(STATE_DEVICE_ID, DeviceConnection.current()?.deviceId)
        outState.putInt(STATE_NOTE_VERSION, editingNoteVersion ?: 0)
        outState.putString(STATE_EDITING_NOTE_ID, editingNoteId)
        outState.putString(STATE_EDITING_DRAFT_KEY, editingDraftKey)
        outState.putString(STATE_LAST_SAVED_NOTE_TEXT, lastSavedNoteText)
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (currentScreen) {
                    Screen.MEMO_EDIT -> leaveMemoEditor()
                    Screen.SETTINGS -> {
                        if (!settingsController.handleBack()) {
                            showScreen(Screen.HOME)
                        }
                    }
                    Screen.CALENDAR, Screen.MEMO_LIST -> showScreen(Screen.HOME)
                    Screen.HOME -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    private fun setupHomeScreen() = with(binding.homeInclude) {
        homeSettingsButton.setOnClickListener {
            settingsController.setTab(SettingsTab.GENERAL)
            showScreen(Screen.SETTINGS)
        }
        homeDdayCard.setOnClickListener { showScreen(Screen.CALENDAR) }
        homeCalendarButton.setOnClickListener { showScreen(Screen.CALENDAR) }
        homeMemoButton.setOnClickListener { showScreen(Screen.MEMO_LIST) }
    }

    private fun setupCalendarScreen() = with(binding.calendarInclude) {
        calendarBackButton.setOnClickListener { showScreen(Screen.HOME) }
        calendarPrevMonthButton.setOnClickListener { calendarViewModel.previousMonth() }
        calendarNextMonthButton.setOnClickListener { calendarViewModel.nextMonth() }

        calendarGridRecyclerView.layoutManager = GridLayoutManager(this@MainActivity, 7)
        calendarGridRecyclerView.adapter = calendarGridAdapter
        calendarGridRecyclerView.itemAnimator = null

        ddayTodoList.layoutManager = LinearLayoutManager(this@MainActivity)
        ddayTodoList.adapter = ddayAdapter

        calendarTodoList.layoutManager = LinearLayoutManager(this@MainActivity)
        calendarTodoList.adapter = calendarTodoAdapter

        calendarFabAdd.setOnClickListener {
            openScheduleEditor(editingTodo = null)
        }

        renderWeekdayHeaders()
    }

    private fun renderWeekdayHeaders() = with(binding.calendarInclude) {
        calendarWeekdaysRow.removeAllViews()
        val weekdays = if (settings.weekStartsOnMonday) {
            listOf("월", "화", "수", "목", "금", "토", "일")
        } else {
            listOf("일", "월", "화", "수", "목", "금", "토")
        }

        weekdays.forEach { day ->
            val colorRes = when (day) {
                "일" -> R.color.status_error
                "토" -> R.color.schedule_blue_strong
                else -> R.color.text_secondary
            }
            val tv = TextView(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                gravity = Gravity.CENTER
                text = day
                setTextColor(ContextCompat.getColor(this@MainActivity, colorRes))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
            }
            calendarWeekdaysRow.addView(tv)
        }
    }

    private fun openScheduleEditor(editingTodo: CalendarTodo?) {
        val requestId = UUID.randomUUID().toString()
        val generation = DeviceConnection.generation
        scheduleEditor = ScheduleEditBottomSheet(
            context = this,
            initialDate = calendarViewModel.state.value.selectedDate,
            editingTodo = editingTodo,
            onSave = { id, date, title, description, colorKey, hasTime, startTime, endTime, onSaved, onError ->
                calendarViewModel.saveSchedule(
                    editingId = id,
                    date = date,
                    text = title,
                    description = description,
                    colorKey = colorKey,
                    hasTime = hasTime,
                    startTimeText = startTime,
                    endTimeText = endTime,
                    onSaved = onSaved,
                    onError = onError,
                    version = editingTodo?.version,
                    requestId = requestId,
                    onConflict = {
                        if (generation == DeviceConnection.generation && editingTodo != null) {
                            AlertDialog.Builder(this).setTitle("일정이 변경되었습니다")
                                .setMessage("서버 최신본을 열거나 내 초안을 새 일정으로 저장하세요.")
                                .setNeutralButton("계속 편집", null)
                                .setNegativeButton("서버 최신본") { _, _ ->
                                    calendarViewModel.refresh { ok ->
                                        if (ok && generation == DeviceConnection.generation) {
                                            scheduleEditor?.dismiss()
                                            openScheduleEditor(calendarViewModel.state.value.allTodos.find { it.id == id })
                                        }
                                    }
                                }
                                .setPositiveButton("새 일정으로 저장") { _, _ ->
                                    if (generation == DeviceConnection.generation) calendarViewModel.saveSchedule(
                                        null, date, title, description, colorKey, hasTime, startTime, endTime,
                                        onSaved, onError, requestId = requestId
                                    )
                                }.show()
                        }
                    }
                )
            },
            onDelete = { todo, onDone, onError ->
                calendarViewModel.delete(todo, onDone = onDone, onError = onError)
            }
        ).show()
    }

    private fun setupMemoScreens() {
        with(binding.memoListInclude) {
            memoListBackButton.setOnClickListener { showScreen(Screen.HOME) }
            memoRecyclerView.layoutManager = LinearLayoutManager(this@MainActivity)
            memoRecyclerView.adapter = noteAdapter

            val openNewMemo = View.OnClickListener {
                openMemoEditor(noteId = null, initialText = "")
            }
            memoAddHeaderButton.setOnClickListener(openNewMemo)
            memoAddEmptyButton.setOnClickListener(openNewMemo)
        }

        with(binding.memoEditInclude) {
            memoEditBackButton.setOnClickListener { leaveMemoEditor() }

            val watcher = object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (isSettingEditorText) return
                    val composed = composeMemoText()
                    if (composed == lastSavedNoteText) {
                        notesViewModel.setSaveStatus(MemoSaveStatus.SAVED)
                        return
                    }
                    notesViewModel.setSaveStatus(MemoSaveStatus.UNSAVED)
                    if (settings.memoAutoSave && composed.isNotBlank()) {
                        scheduleAutoSave()
                    }
                }
            }
            memoEditTitleInput.addTextChangedListener(watcher)
            memoEditBodyInput.addTextChangedListener(watcher)

            memoEditStatusText.setOnClickListener {
                val status = notesViewModel.state.value.saveStatus
                if (status == MemoSaveStatus.FAILED || status == MemoSaveStatus.UNSAVED) {
                    triggerMemoSaveNow()
                }
            }

            memoEditDeleteButton.setOnClickListener {
                val id = editingNoteId
                if (id == null) {
                    autoSaveJob?.cancel()
                    showScreen(Screen.MEMO_LIST)
                    return@setOnClickListener
                }
                if (settings.memoConfirmDelete) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("메모 삭제")
                        .setMessage("이 메모를 삭제할까요?")
                        .setNegativeButton("취소", null)
                        .setPositiveButton("삭제") { _, _ -> deleteCurrentMemo(id) }
                        .show()
                } else {
                    deleteCurrentMemo(id)
                }
            }
        }
    }

    private fun openMemoEditor(noteId: String?, initialText: String, version: Int? = null) {
        autoSaveJob?.cancel()
        editingNoteId = noteId
        editingNoteVersion = version
        editingDraftKey = noteId ?: UUID.randomUUID().toString()
        lastSavedNoteText = initialText

        val lines = initialText.lines()
        val title = lines.firstOrNull().orEmpty()
        val body = if (lines.size > 1) lines.drop(1).joinToString("\n") else ""

        isSettingEditorText = true
        binding.memoEditInclude.memoEditTitleInput.setText(title)
        binding.memoEditInclude.memoEditBodyInput.setText(body)
        isSettingEditorText = false

        notesViewModel.setSaveStatus(if (noteId == null && initialText.isBlank()) MemoSaveStatus.UNSAVED else MemoSaveStatus.SAVED)
        showScreen(Screen.MEMO_EDIT)
    }

    private fun composeMemoText(): String {
        val title = binding.memoEditInclude.memoEditTitleInput.text?.toString().orEmpty().trimEnd()
        val body = binding.memoEditInclude.memoEditBodyInput.text?.toString().orEmpty()
        return when {
            title.isBlank() && body.isBlank() -> ""
            body.isBlank() -> title
            title.isBlank() -> body
            else -> "$title\n$body"
        }
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = lifecycleScope.launch {
            delay(700)
            triggerMemoSaveNow()
        }
    }

    private fun triggerMemoSaveNow(onFinished: ((Boolean) -> Unit)? = null) {
        autoSaveJob?.cancel()
        if (isMemoSaving) return
        val composed = composeMemoText()
        if (composed.isBlank() || composed == lastSavedNoteText) {
            onFinished?.invoke(true)
            return
        }
        isMemoSaving = true
        val generation = DeviceConnection.generation
        notesViewModel.saveNote(
            id = editingNoteId,
            text = composed,
            idempotencyKey = editingDraftKey,
            version = editingNoteVersion,
            onSaved = { saved ->
                isMemoSaving = false
                editingNoteId = saved.id
                editingNoteVersion = saved.version
                lastSavedNoteText = saved.text
                val latest = composeMemoText()
                if (latest != saved.text && settings.memoAutoSave && latest.isNotBlank()) {
                    scheduleAutoSave()
                }
                onFinished?.invoke(true)
            },
            onError = {
                isMemoSaving = false
                onFinished?.invoke(false)
            },
            onConflict = { latest ->
                if (generation == DeviceConnection.generation) {
                    AlertDialog.Builder(this).setTitle("메모가 변경되었습니다")
                        .setMessage("서버 최신본을 열거나 내 초안을 새 메모로 저장하세요.")
                        .setNeutralButton("계속 편집", null)
                        .setNegativeButton("서버 최신본") { _, _ ->
                            if (generation == DeviceConnection.generation) openMemoEditor(latest.id, latest.text, latest.version)
                        }
                        .setPositiveButton("새 메모로 저장") { _, _ ->
                            if (generation == DeviceConnection.generation) {
                                openMemoEditor(null, composed)
                                lastSavedNoteText = ""
                                triggerMemoSaveNow()
                            }
                        }.show()
                }
            }
        )
    }

    private fun leaveMemoEditor() {
        autoSaveJob?.cancel()
        if (notesViewModel.state.value.saveStatus == MemoSaveStatus.FAILED) {
            showScreen(Screen.MEMO_LIST)
            return
        }
        val composed = composeMemoText()
        if (settings.memoAutoSave && composed.isNotBlank() && composed != lastSavedNoteText) {
            triggerMemoSaveNow { ok ->
                if (ok) {
                    showScreen(Screen.MEMO_LIST)
                } else {
                    Toast.makeText(
                        this,
                        "메모 저장에 실패했습니다. 다시 시도하거나 뒤로가기를 한 번 더 누르세요.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        } else {
            showScreen(Screen.MEMO_LIST)
        }
    }

    private fun deleteCurrentMemo(id: String) {
        autoSaveJob?.cancel()
        notesViewModel.deleteById(
            id = id,
            version = editingNoteVersion,
            onDeleted = { showScreen(Screen.MEMO_LIST) },
            onError = { msg -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
        )
    }

    private fun setupSettingsScreen() {
        settingsController = SettingsController(
            context = this,
            binding = binding.settingsInclude,
            onBack = { showScreen(Screen.HOME) },
            onUpdateSettings = { updated ->
                val themeChanged = updated.darkMode != settings.darkMode || updated.systemTheme != settings.systemTheme
                val weekStartChanged = updated.weekStartsOnMonday != settings.weekStartsOnMonday
                val showPastChanged = updated.showPastDday != settings.showPastDday
                val showMemoChanged = updated.showDdayMemo != settings.showDdayMemo

                settings = updated
                settingsStore.save(updated)
                settingsController.bind(updated)

                if (weekStartChanged) {
                    renderWeekdayHeaders()
                    renderCalendarState(calendarViewModel.state.value)
                }
                if (showPastChanged) {
                    calendarViewModel.setShowPastDday(updated.showPastDday)
                }
                if (showMemoChanged) {
                    ddayAdapter.setShowMemo(updated.showDdayMemo)
                }
                if (themeChanged) {
                    settingsStore.applyTheme(updated)
                }
                if (themeChanged || weekStartChanged || showPastChanged) {
                    PlannerWidgetUpdater.refreshAllAsync(this)
                }
            },
            onSyncNow = { syncAllNow(manual = true) },
            onManageDevices = pairingController::show,
            onGeneratePairing = pairingController::showPairingOptions,
            onBackup = { exportBackupToClipboard() },
            onResetAll = { resetAllData() }
        )
        settingsController.setup()
        settingsController.bind(settings)
    }

    private fun onServerConnected(origin: String) {
        settings = settings.copy(serverBaseUrl = origin, lastSyncedAt = null)
        settingsStore.save(settings)
        settingsController.bind(settings)
    }

    private fun clearMemoEditor() {
        autoSaveJob?.cancel()
        isMemoSaving = false
        editingNoteId = null
        editingNoteVersion = null
        editingDraftKey = UUID.randomUUID().toString()
        lastSavedNoteText = ""
        isSettingEditorText = true
        binding.memoEditInclude.memoEditTitleInput.setText("")
        binding.memoEditInclude.memoEditBodyInput.setText("")
        isSettingEditorText = false
    }

    private fun observeConnection() {
        displayGeneration = DeviceConnection.generation
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            DeviceConnection.changes.collect { change ->
                if (change.generation == displayGeneration) return@collect
                displayGeneration = change.generation
                clearMemoEditor()
                scheduleEditor?.dismiss()
                scheduleEditor = null
                notesViewModel.clearConnection(change.message)
                calendarViewModel.clearConnection(change.message)
                calendarViewModel.setShowPastDday(settings.showPastDday)
                settings = settings.copy(lastSyncedAt = null)
                settingsStore.save(settings)
                settingsController.bind(settings)
                if (currentScreen == Screen.MEMO_EDIT) showScreen(Screen.MEMO_LIST)
                if (change.message != null) {
                    settingsController.showSyncStatus(change.message)
                    Toast.makeText(this@MainActivity, change.message, Toast.LENGTH_LONG).show()
                } else if (!settings.serverBaseUrl.startsWith("https://") || DeviceConnection.current() != null) {
                    syncAllNow(manual = false)
                }
            }
            }
        }
    }

    private fun syncAllNow(manual: Boolean) {
        if (settings.serverBaseUrl.startsWith("https://") && DeviceConnection.current() == null) {
            if (manual) settingsController.showSyncStatus("동기화 공간에 먼저 연결해 주세요.")
            return
        }
        if (!manual && settings.syncWifiOnly && !isOnWifi()) {
            return
        }
        if (manual) {
            settingsController.showSyncStatus("동기화 중...")
        }
        val generation = DeviceConnection.generation
        var notesDone = false
        var calendarDone = false
        var notesOk = false
        var calendarOk = false

        fun finishIfReady() {
            if (!notesDone || !calendarDone || generation != DeviceConnection.generation) return
            if (notesOk && calendarOk) {
                val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm"))
                settings = settings.copy(lastSyncedAt = stamp)
                settingsStore.save(settings)
                settingsController.bind(settings)
                if (manual) settingsController.showSyncStatus("동기화를 완료했습니다.")
            } else if (manual) {
                settingsController.showSyncStatus("일부 항목을 동기화하지 못했습니다. 서버 연결을 확인해 주세요.")
            }
        }

        notesViewModel.refresh { ok ->
            notesDone = true
            notesOk = ok
            finishIfReady()
        }
        calendarViewModel.refresh { ok ->
            calendarDone = true
            calendarOk = ok
            finishIfReady()
        }
    }

    private fun isOnWifi(): Boolean {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun exportBackupToClipboard() {
        val root = JSONObject()
        val notesArr = JSONArray()
        notesViewModel.state.value.notes.forEach { note ->
            notesArr.put(
                JSONObject()
                    .put("id", note.id)
                    .put("text", note.text)
                    .put("updatedAt", note.updatedAt)
            )
        }
        val todosArr = JSONArray()
        calendarViewModel.state.value.allTodos.forEach { todo ->
            todosArr.put(
                JSONObject()
                    .put("id", todo.id)
                    .put("date", todo.date)
                    .put("text", todo.text)
                    .put("description", todo.description)
                    .put("colorKey", todo.colorKey)
                    .put("hasTime", todo.hasTime)
                    .put("startTime", todo.startTime ?: JSONObject.NULL)
                    .put("dueTime", todo.dueTime)
                    .put("isCompleted", todo.isCompleted)
            )
        }
        root.put("notes", notesArr)
        root.put("calendarTodos", todosArr)

        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = ClipData.newPlainText("D-DAY Planner Backup", root.toString(2))
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        }
        clipboard?.setPrimaryClip(clip)
        Toast.makeText(this, "백업 JSON을 클립보드에 복사했습니다.", Toast.LENGTH_SHORT).show()
    }

    private fun resetAllData() {
        notesViewModel.deleteAll { notesOk ->
            calendarViewModel.deleteAll { calendarOk ->
                if (notesOk) PlannerWidgetCache.saveNotes(this, emptyList())
                if (calendarOk) PlannerWidgetCache.saveTodos(this, emptyList())
                if (notesOk || calendarOk) PlannerWidgetUpdater.refreshAllAsync(this)
                val message = if (notesOk && calendarOk) {
                    "모든 데이터를 초기화했습니다."
                } else {
                    "일부 데이터를 초기화하지 못했습니다."
                }
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun observeNotes() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                notesViewModel.state.collect { state ->
                    noteAdapter.submitList(state.notes)
                    noteAdapter.setSelectedId(state.selectedNoteId)

                    with(binding.memoListInclude) {
                        memoProgressBar.visibility = if (state.isLoading) View.VISIBLE else View.GONE
                        val isEmpty = state.notes.isEmpty()
                        memoCountText.text = if (isEmpty) "아직 메모가 없어요" else "${state.notes.size}개 메모"
                        memoAddHeaderButton.visibility = if (isEmpty) View.GONE else View.VISIBLE
                        memoRecyclerView.visibility = if (isEmpty) View.GONE else View.VISIBLE
                        memoEmptyCard.visibility = if (isEmpty) View.VISIBLE else View.GONE
                    }

                    renderMemoSaveStatus(state.saveStatus)
                    val notesReady = state.hasSynced
                    if (notesReady && notesViewModel.state.value === state && DeviceConnection.ifCurrent(displayGeneration) {
                        PlannerWidgetCache.saveNotes(this@MainActivity, state.notes)
                    }) {
                        PlannerWidgetUpdater.refreshAllAsync(this@MainActivity)
                    }
                }
            }
        }
    }

    private fun renderMemoSaveStatus(saveStatus: MemoSaveStatus) = with(binding.memoEditInclude) {
        when (saveStatus) {
            MemoSaveStatus.SAVED -> {
                memoEditStatusText.text = "저장됨"
                memoEditStatusText.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            }
            MemoSaveStatus.SAVING -> {
                memoEditStatusText.text = "저장 중…"
                memoEditStatusText.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            }
            MemoSaveStatus.FAILED -> {
                memoEditStatusText.text = "저장 실패 · 다시 시도"
                memoEditStatusText.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_error))
            }
            MemoSaveStatus.UNSAVED -> {
                memoEditStatusText.text = if (settings.memoAutoSave) "작성 중…" else "저장"
                memoEditStatusText.setTextColor(
                    ContextCompat.getColor(
                        this@MainActivity,
                        if (settings.memoAutoSave) R.color.text_secondary else R.color.schedule_blue_strong
                    )
                )
            }
        }
    }

    private fun observeCalendar() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    while (true) {
                        delay(15_000)
                        if (settings.autoSync) {
                            syncAllNow(manual = false)
                        }
                    }
                }
                calendarViewModel.state.collect { state ->
                    renderHomeDday(state)
                    renderCalendarState(state)
                    if ((state.allTodos.isNotEmpty() || state.lastSyncedAt != null) &&
                        calendarViewModel.state.value === state && DeviceConnection.ifCurrent(displayGeneration) {
                            PlannerWidgetCache.saveTodos(this@MainActivity, state.allTodos)
                        }
                    ) {
                        PlannerWidgetUpdater.refreshAllAsync(this@MainActivity)
                    }
                }
            }
        }
    }

    private fun renderHomeDday(state: CalendarTodosUiState) = with(binding.homeInclude) {
        val primary = state.primaryUpcomingDday
        if (primary != null) {
            homeDdayFilledGroup.visibility = View.VISIBLE
            homeDdayEmptyGroup.visibility = View.GONE
            homeDdayCount.text = primary.ddayText
            homeDdayTitle.text = primary.text
            homeDdayDateTime.text = primary.formattedDateTime
        } else {
            homeDdayFilledGroup.visibility = View.GONE
            homeDdayEmptyGroup.visibility = View.VISIBLE
        }
    }

    private fun renderCalendarState(state: CalendarTodosUiState) = with(binding.calendarInclude) {
        calendarMonthText.text = "${state.displayedMonth.monthValue}월"
        calendarYearText.text = "${state.displayedMonth.year}년"
        calendarProgressBar.visibility = if (state.isLoading) View.VISIBLE else View.GONE

        val cells = CalendarGridAdapter.buildMonthCells(
            month = state.displayedMonth,
            selectedDate = state.selectedDate,
            weekStartsOnMonday = settings.weekStartsOnMonday,
            allTodos = state.allTodos
        )
        calendarGridAdapter.submitList(cells)

        ddayAdapter.submitList(state.upcomingTodos)
        ddayEmptyText.visibility = if (state.upcomingTodos.isEmpty()) View.VISIBLE else View.GONE
        ddayTodoList.visibility = if (state.upcomingTodos.isEmpty()) View.GONE else View.VISIBLE

        calendarSelectedDateTitle.text = "${state.selectedDate.monthValue}월 ${state.selectedDate.dayOfMonth}일 일정"
        calendarTodoAdapter.submitList(state.todos)
        val hasDayTodos = state.todos.isNotEmpty()
        calendarDayEmptyGroup.visibility = if (hasDayTodos) View.GONE else View.VISIBLE
        calendarTodoList.visibility = if (hasDayTodos) View.VISIBLE else View.GONE
    }

    private fun showScreen(screen: Screen) {
        currentScreen = screen
        binding.homeInclude.root.visibility = if (screen == Screen.HOME) View.VISIBLE else View.GONE
        binding.calendarInclude.root.visibility = if (screen == Screen.CALENDAR) View.VISIBLE else View.GONE
        binding.memoListInclude.root.visibility = if (screen == Screen.MEMO_LIST) View.VISIBLE else View.GONE
        binding.memoEditInclude.root.visibility = if (screen == Screen.MEMO_EDIT) View.VISIBLE else View.GONE
        binding.settingsInclude.root.visibility = if (screen == Screen.SETTINGS) View.VISIBLE else View.GONE
    }

    companion object {
        private const val STATE_SCREEN = "state_screen"
        private const val STATE_SETTINGS_TAB = "state_settings_tab"
        private const val STATE_DEVICE_ID = "state_device_id"
        private const val STATE_NOTE_VERSION = "state_note_version"
        private const val STATE_EDITING_NOTE_ID = "state_editing_note_id"
        private const val STATE_EDITING_DRAFT_KEY = "state_editing_draft_key"
        private const val STATE_LAST_SAVED_NOTE_TEXT = "state_last_saved_note_text"
    }
}

