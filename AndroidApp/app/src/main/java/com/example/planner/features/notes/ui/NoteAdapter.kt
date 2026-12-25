package com.example.planner.features.notes.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.planner.R
import com.example.planner.databinding.ItemNoteBinding
import com.example.planner.features.notes.model.Note

// 메모 목록의 제목·미리보기·수정 날짜를 카드 형태로 표시합니다.
class NoteAdapter(
    private val onSelect: (Note) -> Unit
) : ListAdapter<Note, NoteAdapter.NoteViewHolder>(NoteDiff) {

    private var selectedId: String? = null

    fun setSelectedId(id: String?) {
        if (selectedId == id) return
        val previous = selectedId
        selectedId = id
        currentList.forEachIndexed { index, note ->
            if (note.id == previous || note.id == id) {
                notifyItemChanged(index)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = NoteViewHolder(
        ItemNoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: NoteViewHolder, position: Int) {
        val note = getItem(position)
        holder.bind(note, note.id == selectedId)
    }

    inner class NoteViewHolder(private val binding: ItemNoteBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(note: Note, isSelected: Boolean) = with(binding) {
            val lines = note.text.lines()
            val title = lines.firstOrNull { it.isNotBlank() }?.trim() ?: "제목 없음"
            val preview = lines.drop(1)
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?: title

            memoCardContainer.setBackgroundResource(
                if (isSelected) R.drawable.bg_memo_card_selected else R.drawable.bg_card_16
            )
            noteTitle.text = title
            notePreview.text = preview
            updatedAt.text = formatDate(note.updatedAt)
            root.setOnClickListener { onSelect(note) }
        }

        private fun formatDate(iso: String): String {
            val datePart = iso.take(10)
            return if (datePart.length == 10 && datePart[4] == '-' && datePart[7] == '-') {
                datePart.replace('-', '.')
            } else {
                iso.replace('T', ' ').take(16)
            }
        }
    }

    private object NoteDiff : DiffUtil.ItemCallback<Note>() {
        override fun areItemsTheSame(oldItem: Note, newItem: Note) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Note, newItem: Note) = oldItem == newItem
    }
}


