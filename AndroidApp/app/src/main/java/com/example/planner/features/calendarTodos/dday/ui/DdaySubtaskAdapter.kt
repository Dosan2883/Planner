package com.example.planner.features.calendarTodos.dday.ui

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.planner.databinding.ItemDdaySubtaskBinding
import com.example.planner.features.calendarTodos.dday.model.DdaySubtask

class DdaySubtaskAdapter(
    private val onToggle: (DdaySubtask) -> Unit,
    private val onDelete: (DdaySubtask) -> Unit
) : ListAdapter<DdaySubtask, DdaySubtaskAdapter.SubtaskViewHolder>(SubtaskDiff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = SubtaskViewHolder(
        ItemDdaySubtaskBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: SubtaskViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class SubtaskViewHolder(private val binding: ItemDdaySubtaskBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(subtask: DdaySubtask) = with(binding) {
            subtaskCheckBox.setOnCheckedChangeListener(null)
            subtaskCheckBox.isChecked = subtask.isCompleted
            subtaskCheckBox.setOnCheckedChangeListener { _, _ -> onToggle(subtask) }
            subtaskDateText.text = subtask.dueDate
            subtaskTimeText.text = subtask.dueTime
            subtaskText.text = subtask.text
            subtaskText.paintFlags = if (subtask.isCompleted) {
                subtaskText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                subtaskText.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }
            deleteSubtaskButton.setOnClickListener { onDelete(subtask) }
        }
    }

    private object SubtaskDiff : DiffUtil.ItemCallback<DdaySubtask>() {
        override fun areItemsTheSame(oldItem: DdaySubtask, newItem: DdaySubtask) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: DdaySubtask, newItem: DdaySubtask) =
            oldItem == newItem
    }
}
