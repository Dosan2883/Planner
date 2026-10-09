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

    private fun setupPageButtons() = with(binding) {
        notesPageButton.setOnClickListener { showNotesPage() }
        calendarPageButton.setOnClickListener { showCalendarPage() }
    }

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

    private fun showNotesPage() = with(binding) {
        notesPage.visibility = View.VISIBLE
        calendarPage.visibility = View.GONE
    }

    private fun showCalendarPage() = with(binding) {
        notesPage.visibility = View.GONE
        calendarPage.visibility = View.VISIBLE
    }
}
