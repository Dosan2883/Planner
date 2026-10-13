package com.example.planner.features.calendarTodos.ui

import android.view.LayoutInflater
import android.graphics.Paint
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.planner.databinding.ItemCalendarTodoBinding
import com.example.planner.features.calendarTodos.model.CalendarTodo

// 선택 날짜의 할 일 내용·마감·완료 상태와 삭제·체크 입력을 표시합니다.
class CalendarTodoAdapter(
    private val onDelete: (CalendarTodo) -> Unit,
    private val onToggle: (CalendarTodo) -> Unit
) :
    ListAdapter<CalendarTodo, CalendarTodoAdapter.CalendarTodoViewHolder>(CalendarTodoDiff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = CalendarTodoViewHolder(
        ItemCalendarTodoBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: CalendarTodoViewHolder, position: Int) =
        holder.bind(getItem(position))

    // 재활용 행에 최신 데이터를 표시하고 완료 및 삭제 동작을 ViewModel로 전달합니다.
    inner class CalendarTodoViewHolder(private val binding: ItemCalendarTodoBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(todo: CalendarTodo) = with(binding) {
            todoCheckBox.setOnCheckedChangeListener(null)
            todoCheckBox.isChecked = todo.isCompleted
            todoCheckBox.setOnCheckedChangeListener { _, _ -> onToggle(todo) }
            todoText.text = todo.text
            todoText.paintFlags = if (todo.isCompleted) {
                todoText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                todoText.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }
            todoDate.text = "${todo.date}  ${todo.dueTime.take(5)}"
            todoUpdatedAt.text = todo.updatedAt.replace('T', ' ').take(16)
            deleteTodoButton.setOnClickListener { onDelete(todo) }
        }
    }

    // ID는 항목의 동일성을, 전체 값은 내용 변경 여부를 판단하는 데 사용합니다.
    private object CalendarTodoDiff : DiffUtil.ItemCallback<CalendarTodo>() {
        override fun areItemsTheSame(oldItem: CalendarTodo, newItem: CalendarTodo) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: CalendarTodo, newItem: CalendarTodo) = oldItem == newItem
    }
}
