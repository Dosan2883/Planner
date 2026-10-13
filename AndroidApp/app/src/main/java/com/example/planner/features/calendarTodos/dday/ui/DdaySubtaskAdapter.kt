package com.example.planner.features.calendarTodos.dday.ui

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.planner.databinding.ItemDdaySubtaskBinding
import com.example.planner.features.calendarTodos.dday.model.DdaySubtask

// 선택한 큰 할 일의 세부 일정 목록과 완료·삭제 동작을 연결합니다.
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

    // 세부 일정의 마감·내용·완료 상태를 표시하고 체크 및 삭제 이벤트를 전달합니다.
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

    // ID와 데이터 비교로 변경된 세부 일정 행만 다시 그립니다.
    private object SubtaskDiff : DiffUtil.ItemCallback<DdaySubtask>() {
        override fun areItemsTheSame(oldItem: DdaySubtask, newItem: DdaySubtask) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: DdaySubtask, newItem: DdaySubtask) =
            oldItem == newItem
    }
}
