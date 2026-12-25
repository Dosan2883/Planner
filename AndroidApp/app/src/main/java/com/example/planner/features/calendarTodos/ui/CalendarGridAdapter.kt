package com.example.planner.features.calendarTodos.ui

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.planner.R
import com.example.planner.databinding.ItemCalendarDayBinding
import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.calendarTodos.model.ScheduleColor
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

data class CalendarDayCell(
    val date: LocalDate,
    val isCurrentMonth: Boolean,
    val isToday: Boolean,
    val isSelected: Boolean,
    val events: List<CalendarTodo>
)

class CalendarGridAdapter(
    private val onSelectDate: (LocalDate) -> Unit
) : ListAdapter<CalendarDayCell, CalendarGridAdapter.DayViewHolder>(DayDiff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = DayViewHolder(
        ItemCalendarDayBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: DayViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class DayViewHolder(private val binding: ItemCalendarDayBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(cell: CalendarDayCell) = with(binding) {
            val context = root.context
            dayNumberText.text = if (cell.isCurrentMonth) {
                cell.date.dayOfMonth.toString()
            } else {
                "${cell.date.monthValue}/${cell.date.dayOfMonth}"
            }

            val dayColorRes = when {
                !cell.isCurrentMonth -> R.color.text_muted
                cell.date.dayOfWeek == DayOfWeek.SUNDAY -> R.color.status_error
                cell.date.dayOfWeek == DayOfWeek.SATURDAY -> R.color.schedule_blue_strong
                else -> R.color.text_primary
            }
            dayNumberText.setTextColor(ContextCompat.getColor(context, dayColorRes))
            dayNumberText.setTypeface(
                null,
                if (cell.isSelected || cell.isToday) Typeface.BOLD else Typeface.NORMAL
            )

            when {
                cell.isToday && cell.isSelected -> dayCellRoot.setBackgroundResource(R.drawable.bg_day_today_selected)
                cell.isSelected -> dayCellRoot.setBackgroundResource(R.drawable.bg_day_selected)
                cell.isToday -> dayCellRoot.setBackgroundResource(R.drawable.bg_day_today)
                else -> dayCellRoot.background = null
            }

            dayEventsContainer.removeAllViews()
            val density = context.resources.displayMetrics.density
            val maxChips = 2
            cell.events.take(maxChips).forEachIndexed { index, todo ->
                val color = ScheduleColor.fromKey(todo.colorKey)
                val chip = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        (16 * density).toInt()
                    ).apply {
                        if (index > 0) topMargin = (2 * density).toInt()
                    }
                    background = GradientDrawable().apply {
                        cornerRadius = 3f * density
                        setColor(ContextCompat.getColor(context, color.softColorRes))
                    }
                    clipToOutline = true
                }

                val bar = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        (3 * density).toInt(),
                        LinearLayout.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(ContextCompat.getColor(context, color.strongColorRes))
                }

                val label = TextView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    ).apply {
                        marginStart = (2 * density).toInt()
                        marginEnd = (2 * density).toInt()
                    }
                    text = todo.text
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    includeFontPadding = false
                }

                chip.addView(bar)
                chip.addView(label)
                dayEventsContainer.addView(chip)
            }

            if (cell.events.size > maxChips) {
                val more = TextView(context).apply {
                    text = "+${cell.events.size - maxChips}"
                    setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                    includeFontPadding = false
                }
                dayEventsContainer.addView(more)
            }

            dayCellRoot.setOnClickListener { onSelectDate(cell.date) }
        }
    }

    private object DayDiff : DiffUtil.ItemCallback<CalendarDayCell>() {
        override fun areItemsTheSame(oldItem: CalendarDayCell, newItem: CalendarDayCell) =
            oldItem.date == newItem.date

        override fun areContentsTheSame(oldItem: CalendarDayCell, newItem: CalendarDayCell) =
            oldItem == newItem
    }

    companion object {
        fun buildMonthCells(
            month: YearMonth,
            selectedDate: LocalDate,
            weekStartsOnMonday: Boolean,
            allTodos: List<CalendarTodo>,
            today: LocalDate = LocalDate.now()
        ): List<CalendarDayCell> {
            val firstDay = month.atDay(1)
            val firstDayOffset = if (weekStartsOnMonday) {
                (firstDay.dayOfWeek.value - 1) // Mon=0 .. Sun=6
            } else {
                firstDay.dayOfWeek.value % 7 // Sun=0 .. Sat=6
            }
            val gridStart = firstDay.minusDays(firstDayOffset.toLong())
            val totalUsed = firstDayOffset + month.lengthOfMonth()
            val rowCount = ((totalUsed + 6) / 7).coerceAtLeast(5)
            val cellCount = rowCount * 7
            val byDate = allTodos.groupBy { it.date }

            return List(cellCount) { index ->
                val date = gridStart.plusDays(index.toLong())
                CalendarDayCell(
                    date = date,
                    isCurrentMonth = YearMonth.from(date) == month,
                    isToday = date == today,
                    isSelected = date == selectedDate,
                    events = byDate[date.toString()].orEmpty()
                )
            }
        }
    }
}
