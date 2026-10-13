package com.example.planner.features.calendarTodos.dday.ui

import android.graphics.Color
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.planner.databinding.ItemDdayTodoBinding
import com.example.planner.features.calendarTodos.dday.model.DdayTodo

// 큰 할 일의 D-Day, 마감, 완료 표시와 선택·완료 입력을 목록에 연결합니다.
class DdayTodoAdapter(
    private val onSelect: (DdayTodo) -> Unit,
    private val onToggle: (DdayTodo) -> Unit
) :
    ListAdapter<DdayTodo, DdayTodoAdapter.DdayTodoViewHolder>(DdayTodoDiff) {

    private var selectedId: String? = null

    // 선택한 큰 할 일을 배경색으로 표시하기 위해 목록을 다시 그립니다.
    fun setSelectedId(id: String?) {
        if (selectedId == id) return
        selectedId = id
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = DdayTodoViewHolder(
        ItemDdayTodoBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: DdayTodoViewHolder, position: Int) {
        val todo = getItem(position)
        holder.bind(todo, todo.id == selectedId)
    }

    // 체크박스 재활용 시 중복 이벤트를 막고 화면 표시 및 입력을 연결합니다.
    inner class DdayTodoViewHolder(private val binding: ItemDdayTodoBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(todo: DdayTodo, isSelected: Boolean) = with(binding) {
            root.setBackgroundColor(if (isSelected) Color.parseColor("#EDE2FA") else Color.TRANSPARENT)
            ddayCheckBox.setOnCheckedChangeListener(null)
            ddayCheckBox.isChecked = todo.isCompleted
            ddayCheckBox.setOnCheckedChangeListener { _, _ -> onToggle(todo) }
            ddayText.text = todo.ddayText
            ddayDate.text = todo.date
            ddayTime.text = todo.dueTime
            ddayTodoText.text = todo.text
            ddayTodoText.paintFlags = if (todo.isCompleted) {
                ddayTodoText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                ddayTodoText.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }
            root.setOnClickListener { onSelect(todo) }
        }
    }

    // ID로 같은 항목을 찾고 내용이 바뀐 항목만 갱신합니다.
    private object DdayTodoDiff : DiffUtil.ItemCallback<DdayTodo>() {
        override fun areItemsTheSame(oldItem: DdayTodo, newItem: DdayTodo) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: DdayTodo, newItem: DdayTodo) =
            oldItem == newItem
    }
}
