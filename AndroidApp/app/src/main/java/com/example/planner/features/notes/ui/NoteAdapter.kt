package com.example.planner.features.notes.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.planner.databinding.ItemNoteBinding
import com.example.planner.features.notes.model.Note

// 메모 목록의 내용·수정 시각을 표시하고 삭제 입력을 상위 화면으로 전달합니다.
class NoteAdapter(private val onDelete: (Note) -> Unit) :
    ListAdapter<Note, NoteAdapter.NoteViewHolder>(NoteDiff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = NoteViewHolder(
        ItemNoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: NoteViewHolder, position: Int) =
        holder.bind(getItem(position))

    // 메모 행에 데이터를 표시하고 삭제 버튼 입력을 콜백으로 전달합니다.
    inner class NoteViewHolder(private val binding: ItemNoteBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(note: Note) = with(binding) {
            noteText.text = note.text
            updatedAt.text = note.updatedAt.replace('T', ' ').take(16)
            deleteButton.setOnClickListener { onDelete(note) }
        }
    }

    // ID와 메모 내용을 비교해 실제로 변경된 행만 갱신합니다.
    private object NoteDiff : DiffUtil.ItemCallback<Note>() {
        override fun areItemsTheSame(oldItem: Note, newItem: Note) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Note, newItem: Note) = oldItem == newItem
    }
}

