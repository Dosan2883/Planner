package com.example.planner.features.calendarTodos.dday.ui

import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.planner.R
import com.example.planner.databinding.ItemDdayTodoBinding
import com.example.planner.features.calendarTodos.dday.model.DdayTodo
import com.example.planner.features.calendarTodos.model.ScheduleColor

// D-DAY 카드의 각 일정 행을 표시하고 편집·완료 입력을 전달합니다.
class DdayTodoAdapter(
    private val onSelect: (DdayTodo) -> Unit,
    private val onToggle: (DdayTodo) -> Unit
) : ListAdapter<DdayTodo, DdayTodoAdapter.DdayTodoViewHolder>(DdayTodoDiff) {

    private var showMemo: Boolean = true

    fun setShowMemo(show: Boolean) {
        if (showMemo == show) return
        showMemo = show
        notifyItemRangeChanged(0, itemCount)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = DdayTodoViewHolder(
        ItemDdayTodoBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: DdayTodoViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class DdayTodoViewHolder(private val binding: ItemDdayTodoBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(todo: DdayTodo) = with(binding) {
            val context = root.context
            val scheduleColor = ScheduleColor.fromKey(todo.colorKey)

            val dotDrawable = (ddayColorDot.background.mutate() as? GradientDrawable)
                ?: GradientDrawable().apply { shape = GradientDrawable.OVAL }
            dotDrawable.setColor(ContextCompat.getColor(context, scheduleColor.strongColorRes))
            ddayColorDot.background = dotDrawable

            ddayText.text = todo.ddayText
            ddayText.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (todo.isUrgent && !todo.isCompleted) R.color.status_error else R.color.text_primary
                )
            )

            ddayTodoText.text = todo.text
            ddayTodoText.paintFlags = if (todo.isCompleted) {
                ddayTodoText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                ddayTodoText.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }
            ddayTodoText.alpha = if (todo.isCompleted) 0.55f else 1.0f

            ddayDateTime.text = todo.formattedDateTime
            if (showMemo && todo.description.isNotBlank()) {
                ddayMemo.visibility = View.VISIBLE
                ddayMemo.text = todo.description
            } else {
                ddayMemo.visibility = View.GONE
            }

            ddayCheckBox.setOnCheckedChangeListener(null)
            ddayCheckBox.isChecked = todo.isCompleted
            ddayCheckBox.setOnCheckedChangeListener { _, _ -> onToggle(todo) }

            ddayItemRoot.setOnClickListener { onSelect(todo) }
        }
    }

    private object DdayTodoDiff : DiffUtil.ItemCallback<DdayTodo>() {
        override fun areItemsTheSame(oldItem: DdayTodo, newItem: DdayTodo) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: DdayTodo, newItem: DdayTodo) =
            oldItem == newItem
    }
}

