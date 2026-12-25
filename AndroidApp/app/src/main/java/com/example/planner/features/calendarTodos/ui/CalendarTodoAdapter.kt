package com.example.planner.features.calendarTodos.ui

import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.planner.databinding.ItemCalendarTodoBinding
import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.calendarTodos.model.ScheduleColor

// 선택 날짜 패널의 색상 칩 형태 일정 항목을 표시하고 편집 동작을 전달합니다.
class CalendarTodoAdapter(
    private val onSelect: (CalendarTodo) -> Unit
) : ListAdapter<CalendarTodo, CalendarTodoAdapter.CalendarTodoViewHolder>(CalendarTodoDiff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = CalendarTodoViewHolder(
        ItemCalendarTodoBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: CalendarTodoViewHolder, position: Int) =
        holder.bind(getItem(position))

    inner class CalendarTodoViewHolder(private val binding: ItemCalendarTodoBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(todo: CalendarTodo) = with(binding) {
            val context = root.context
            val density = context.resources.displayMetrics.density
            val color = ScheduleColor.fromKey(todo.colorKey)

            scheduleChipRoot.background = GradientDrawable().apply {
                cornerRadius = 4f * density
                setColor(ContextCompat.getColor(context, color.softColorRes))
            }
            scheduleChipRoot.clipToOutline = true
            scheduleChipBar.setBackgroundColor(ContextCompat.getColor(context, color.strongColorRes))

            todoText.text = todo.text
            todoText.paintFlags = if (todo.isCompleted) {
                todoText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                todoText.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }
            todoText.alpha = if (todo.isCompleted) 0.55f else 1.0f

            if (todo.hasTime) {
                val startShort = todo.startTime?.take(5)?.takeIf { it.isNotBlank() }
                val dueShort = todo.dueTime.take(5)
                todoTimeText.visibility = View.VISIBLE
                todoTimeText.text = if (startShort != null && startShort != dueShort) {
                    "$startShort - $dueShort"
                } else {
                    startShort ?: dueShort
                }
            } else {
                todoTimeText.visibility = View.GONE
            }

            scheduleChipRoot.setOnClickListener { onSelect(todo) }
        }
    }

    private object CalendarTodoDiff : DiffUtil.ItemCallback<CalendarTodo>() {
        override fun areItemsTheSame(oldItem: CalendarTodo, newItem: CalendarTodo) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: CalendarTodo, newItem: CalendarTodo) = oldItem == newItem
    }
}

