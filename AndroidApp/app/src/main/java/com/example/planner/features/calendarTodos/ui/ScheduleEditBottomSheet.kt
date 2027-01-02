package com.example.planner.features.calendarTodos.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import com.example.planner.R
import com.example.planner.databinding.BottomSheetScheduleEditBinding
import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.calendarTodos.model.ScheduleColor
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.time.LocalDate
import java.time.LocalTime

class ScheduleEditBottomSheet(
    private val context: Context,
    private val initialDate: LocalDate,
    private val editingTodo: CalendarTodo?,
    private val onSave: (
        editingId: String?,
        date: LocalDate,
        title: String,
        description: String,
        colorKey: String,
        hasTime: Boolean,
        startTimeText: String,
        endTimeText: String,
        onSaved: () -> Unit,
        onError: (String) -> Unit
    ) -> Unit,
    private val onDelete: ((CalendarTodo, () -> Unit, (String) -> Unit) -> Unit)? = null
) {
    private var selectedDate: LocalDate = editingTodo?.date
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        ?: initialDate
    private var selectedColor: ScheduleColor = ScheduleColor.fromKey(editingTodo?.colorKey)
    private var startTimeText: String = editingTodo?.takeIf { it.hasTime }?.startTime?.take(5).orEmpty()
    private var endTimeText: String = editingTodo?.takeIf { it.hasTime }?.dueTime?.take(5).orEmpty()

    fun show(): BottomSheetDialog {
        val dialog = BottomSheetDialog(context, R.style.ThemeOverlay_Planner_BottomSheet)
        val binding = BottomSheetScheduleEditBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true

        val isEditing = editingTodo != null
        binding.sheetTitle.text = if (isEditing) "일정 수정" else "일정 추가"
        binding.sheetTitleInput.setText(editingTodo?.text.orEmpty())
        binding.sheetMemoInput.setText(editingTodo?.description.orEmpty())
        binding.sheetDateField.text = formatDateKorean(selectedDate)

        // 종일 토글: Figma 201:446처럼 종일 ON이면 시작/종료 시간 입력을 비활성화합니다.
        val isAllDayInitial = editingTodo?.let { !it.hasTime } ?: true
        binding.sheetAllDaySwitch.isChecked = isAllDayInitial
        updateTimeFields(binding, isAllDayInitial)

        binding.sheetAllDaySwitch.setOnCheckedChangeListener { _, isChecked ->
            updateTimeFields(binding, isChecked)
        }

        binding.sheetDateField.setOnClickListener {
            DatePickerDialog(
                context,
                { _, year, month, dayOfMonth ->
                    selectedDate = LocalDate.of(year, month + 1, dayOfMonth)
                    binding.sheetDateField.text = formatDateKorean(selectedDate)
                },
                selectedDate.year,
                selectedDate.monthValue - 1,
                selectedDate.dayOfMonth
            ).show()
        }

        binding.sheetStartTimeField.setOnClickListener {
            if (binding.sheetAllDaySwitch.isChecked) return@setOnClickListener
            openTimePicker(startTimeText) { picked ->
                startTimeText = picked
                binding.sheetStartTimeField.text = picked
                if (endTimeText.isBlank()) {
                    endTimeText = picked
                    binding.sheetEndTimeField.text = picked
                }
            }
        }

        binding.sheetEndTimeField.setOnClickListener {
            if (binding.sheetAllDaySwitch.isChecked) return@setOnClickListener
            openTimePicker(endTimeText.ifBlank { startTimeText }) { picked ->
                endTimeText = picked
                binding.sheetEndTimeField.text = picked
            }
        }

        renderColorSwatches(binding)

        binding.sheetCloseButton.setOnClickListener { dialog.dismiss() }
        binding.sheetCancelButton.setOnClickListener { dialog.dismiss() }

        binding.sheetSaveButton.setOnClickListener {
            binding.sheetErrorText.visibility = View.GONE
            binding.sheetSaveButton.isEnabled = false
            val allDay = binding.sheetAllDaySwitch.isChecked
            onSave(
                editingTodo?.id,
                selectedDate,
                binding.sheetTitleInput.text?.toString().orEmpty(),
                binding.sheetMemoInput.text?.toString().orEmpty(),
                selectedColor.key,
                !allDay,
                startTimeText,
                endTimeText,
                {
                    if (dialog.isShowing) dialog.dismiss()
                },
                { errorMsg ->
                    binding.sheetSaveButton.isEnabled = true
                    binding.sheetErrorText.text = errorMsg
                    binding.sheetErrorText.visibility = View.VISIBLE
                }
            )
        }

        if (editingTodo != null && onDelete != null) {
            binding.sheetDeleteButton.visibility = View.VISIBLE
            binding.sheetDeleteButton.setOnClickListener {
                binding.sheetErrorText.visibility = View.GONE
                binding.sheetDeleteButton.isEnabled = false
                onDelete.invoke(
                    editingTodo,
                    {
                        if (dialog.isShowing) dialog.dismiss()
                    },
                    { errorMsg ->
                        binding.sheetDeleteButton.isEnabled = true
                        binding.sheetErrorText.text = errorMsg
                        binding.sheetErrorText.visibility = View.VISIBLE
                    }
                )
            }
        }

        dialog.show()
        return dialog
    }

    private fun updateTimeFields(binding: BottomSheetScheduleEditBinding, isAllDay: Boolean) {
        val enabled = !isAllDay
        val labelColor = ContextCompat.getColor(
            context,
            if (enabled) R.color.text_primary else R.color.text_disabled
        )
        val valueColor = ContextCompat.getColor(
            context,
            if (enabled) R.color.text_primary else R.color.text_disabled
        )
        binding.sheetStartTimeLabel.setTextColor(labelColor)
        binding.sheetEndTimeLabel.setTextColor(labelColor)
        binding.sheetStartTimeField.isEnabled = enabled
        binding.sheetEndTimeField.isEnabled = enabled
        binding.sheetStartTimeField.setTextColor(valueColor)
        binding.sheetEndTimeField.setTextColor(valueColor)
        binding.sheetStartTimeField.text = if (enabled && startTimeText.isNotBlank()) startTimeText else "--:--"
        binding.sheetEndTimeField.text = if (enabled && endTimeText.isNotBlank()) endTimeText else "--:--"
    }

    private fun openTimePicker(current: String, onPicked: (String) -> Unit) {
        val parsed = runCatching { LocalTime.parse(current) }.getOrNull() ?: LocalTime.of(14, 0)
        TimePickerDialog(
            context,
            { _, hour, minute ->
                onPicked(String.format(java.util.Locale.US, "%02d:%02d", hour, minute))
            },
            parsed.hour,
            parsed.minute,
            true
        ).show()
    }

    private fun renderColorSwatches(binding: BottomSheetScheduleEditBinding) {
        val density = context.resources.displayMetrics.density
        binding.sheetColorContainer.removeAllViews()

        ScheduleColor.entries.forEachIndexed { index, color ->
            val isSelected = color == selectedColor
            val strong = ContextCompat.getColor(context, color.strongColorRes)
            val outerSize = (36 * density).toInt()
            val innerSize = if (isSelected) (28 * density).toInt() else (32 * density).toInt()

            val outer = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(outerSize, outerSize).apply {
                    if (index > 0) marginStart = (12 * density).toInt()
                }
                background = if (isSelected) {
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(ContextCompat.getColor(context, android.R.color.transparent))
                        setStroke((2 * density).toInt(), strong)
                    }
                } else {
                    null
                }
                isClickable = true
                isFocusable = true
                contentDescription = color.key
                setOnClickListener {
                    selectedColor = color
                    renderColorSwatches(binding)
                }
            }

            val inner = View(context).apply {
                layoutParams = FrameLayout.LayoutParams(innerSize, innerSize, Gravity.CENTER)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(strong)
                }
            }

            outer.addView(inner)
            binding.sheetColorContainer.addView(outer)
        }
    }

    private fun formatDateKorean(date: LocalDate): String =
        "${date.year}년 ${date.monthValue}월 ${date.dayOfMonth}일"
}
