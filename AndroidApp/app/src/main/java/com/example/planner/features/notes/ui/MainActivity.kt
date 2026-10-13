package com.example.planner.features.notes.ui

import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.planner.databinding.ActivityMainBinding
import com.example.planner.features.calendarTodos.dday.ui.DdayTodoAdapter
import com.example.planner.features.calendarTodos.dday.ui.DdaySubtaskAdapter
import com.example.planner.features.calendarTodos.ui.CalendarTodoAdapter
import com.example.planner.features.calendarTodos.ui.CalendarTodosViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.time.LocalDate

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val notesViewModel: NotesViewModel by viewModels()
    private val calendarViewModel: CalendarTodosViewModel by viewModels()
    private val noteAdapter = NoteAdapter { note -> notesViewModel.delete(note) }
    private val calendarAdapter = CalendarTodoAdapter(
        onDelete = { todo -> calendarViewModel.delete(todo) },
        onToggle = { todo -> calendarViewModel.toggleTodo(todo.id, todo.isCompleted) }
    )
    private val ddayAdapter = DdayTodoAdapter(
        onSelect = { todo ->
            calendarViewModel.selectDdayTodo(todo.id)
            binding.subtaskDateInput.setText(todo.date)
            binding.subtaskTimeInput.setText(todo.dueTime)
        },
        onToggle = { todo -> calendarViewModel.toggleTodo(todo.id, todo.isCompleted) }
    )
    private val subtaskAdapter = DdaySubtaskAdapter(
        onToggle = { subtask -> calendarViewModel.toggleSubtask(subtask) },
        onDelete = { subtask -> calendarViewModel.deleteSubtask(subtask) }
    )
    private var displayedDdayTodoId: String? = null

    // 메모·달력 화면을 구성하고 각 ViewModel 상태를 화면에 연결합니다.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupPageButtons()
        setupNotesPage()
        setupCalendarPage()
        observeNotes()
        observeCalendar()
    }

    // 메모와 달력 탭 버튼을 각 화면 전환 함수에 연결합니다.
    private fun setupPageButtons() = with(binding) {
        notesPageButton.setOnClickListener { showNotesPage() }
        calendarPageButton.setOnClickListener { showCalendarPage() }
    }

    // 메모 목록 어댑터와 저장·새로고침 입력을 설정합니다.
    private fun setupNotesPage() = with(binding) {
        noteList.layoutManager = LinearLayoutManager(this@MainActivity)
        noteList.adapter = noteAdapter

        saveButton.setOnClickListener {
            val text = noteInput.text?.toString().orEmpty()
            if (text.isNotBlank()) {
                notesViewModel.add(text)
                noteInput.text?.clear()
            }
        }
        refreshButton.setOnClickListener { notesViewModel.refresh() }
    }

    // 달력·D-Day·세부 할 일 목록과 생성·완료·삭제 동작을 설정합니다.
    private fun setupCalendarPage() = with(binding) {
        calendarTodoList.layoutManager = LinearLayoutManager(this@MainActivity)
        calendarTodoList.adapter = calendarAdapter
        ddayTodoList.layoutManager = LinearLayoutManager(this@MainActivity)
        ddayTodoList.adapter = ddayAdapter
        ddaySubtaskList.layoutManager = LinearLayoutManager(this@MainActivity)
        ddaySubtaskList.adapter = subtaskAdapter

        calendarView.setOnDateChangeListener { _, year, month, dayOfMonth ->
            calendarViewModel.selectDate(LocalDate.of(year, month + 1, dayOfMonth))
        }

        calendarSaveButton.setOnClickListener {
            val text = calendarTodoInput.text?.toString().orEmpty()
            val time = calendarTodoTimeInput.text?.toString().orEmpty()
            if (text.isNotBlank()) {
                calendarViewModel.add(text, time) {
                    if (calendarTodoInput.text?.toString() == text) calendarTodoInput.text?.clear()
                }
            }
        }
        addSubtaskButton.setOnClickListener {
            val text = subtaskInput.text?.toString().orEmpty()
            val date = subtaskDateInput.text?.toString().orEmpty()
            val time = subtaskTimeInput.text?.toString().orEmpty()
            if (text.isNotBlank()) {
                calendarViewModel.addSubtask(text, date, time) {
                    if (subtaskInput.text?.toString() == text) subtaskInput.text?.clear()
                }
            }
        }
        calendarRefreshButton.setOnClickListener { calendarViewModel.refresh() }
    }

    // 메모 상태 변화를 수명 주기에 맞춰 구독하고 목록·상태·로딩 표시를 갱신합니다.
    private fun observeNotes() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                notesViewModel.state.collect { state ->
                    noteAdapter.submitList(state.notes)
                    binding.statusText.text = state.status
                    binding.progressBar.visibility =
                        if (state.isLoading) View.VISIBLE else View.GONE
                }
            }
        }
    }

    // 일정 상태를 구독하고 15초 주기로 새로고침하며 선택한 D-Day의 세부 항목을 표시합니다.
    private fun observeCalendar() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    while (true) {
                        delay(15_000)
                        calendarViewModel.refresh()
                    }
                }
                calendarViewModel.state.collect { state ->
                    calendarAdapter.submitList(state.todos)
                    ddayAdapter.submitList(state.upcomingTodos)
                    ddayAdapter.setSelectedId(state.selectedDdayTodoId)
                    subtaskAdapter.submitList(state.selectedDdayTodo?.subtasks.orEmpty())
                    binding.selectedDdayTodoText.text = state.selectedDdayTodo?.let {
                        "선택한 큰 할 일: ${it.text} (${it.date} ${it.dueTime}까지)"
                    } ?: "세부 할 일을 추가할 큰 할 일을 선택해 주세요"
                    state.selectedDdayTodo?.let { selected ->
                        if (displayedDdayTodoId != selected.id) {
                            binding.subtaskDateInput.setText(selected.date)
                            binding.subtaskTimeInput.setText(selected.dueTime)
                            displayedDdayTodoId = selected.id
                        }
                    } ?: run {
                        displayedDdayTodoId = null
                    }
                    binding.calendarSelectedDateText.text = "선택한 날짜: ${state.selectedDate}"
                    binding.calendarStatusText.text = state.status
                    binding.calendarProgressBar.visibility =
                        if (state.isLoading) View.VISIBLE else View.GONE
                }
            }
        }
    }

    // 메모 화면을 보여 주고 달력 화면을 숨깁니다.
    private fun showNotesPage() = with(binding) {
        notesPage.visibility = View.VISIBLE
        calendarPage.visibility = View.GONE
    }

    // 달력 화면을 보여 주고 메모 화면을 숨깁니다.
    private fun showCalendarPage() = with(binding) {
        notesPage.visibility = View.GONE
        calendarPage.visibility = View.VISIBLE
    }
}
