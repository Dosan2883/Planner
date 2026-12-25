package com.example.planner.features.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.calendarTodos.ui.CalendarGridAdapter
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

import kotlin.math.sqrt

enum class CalendarWidgetStyle {
    COMPACT,
    MEDIUM,
    LARGE
}

object CalendarWidgetBitmapRenderer {
    // RemoteViews Binder IPC 한도(1MB)를 넘지 않도록 비트맵 픽셀 총량을 제한합니다.
    private const val MAX_BITMAP_PIXELS = 150_000f

    fun render(
        context: Context,
        style: CalendarWidgetStyle,
        colors: PlannerWidgetColors,
        todos: List<CalendarTodo>,
        weekStartsOnMonday: Boolean,
        today: LocalDate = LocalDate.now()
    ): Bitmap {
        val (widthDp, heightDp) = when (style) {
            CalendarWidgetStyle.COMPACT -> 164f to 136f
            CalendarWidgetStyle.MEDIUM -> 252f to 220f
            CalendarWidgetStyle.LARGE -> 348f to 316f
        }
        val maxScaleForBudget = sqrt(MAX_BITMAP_PIXELS / (widthDp * heightDp))
        val scale = context.resources.displayMetrics.density
            .coerceIn(1f, 2f)
            .coerceAtMost(maxScaleForBudget)

        val widthPx = (widthDp * scale).toInt().coerceAtLeast(1)
        val heightPx = (heightDp * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)

        val month = YearMonth.from(today)
        val cells = CalendarGridAdapter.buildMonthCells(
            month = month,
            selectedDate = today,
            weekStartsOnMonday = weekStartsOnMonday,
            allTodos = todos,
            today = today
        )
        val rowCount = (cells.size / 7).coerceAtLeast(5)
        val weekdays = if (weekStartsOnMonday) {
            listOf("월", "화", "수", "목", "금", "토", "일")
        } else {
            listOf("일", "월", "화", "수", "목", "금", "토")
        }

        val colW = widthDp / 7f
        val weekdayY = when (style) {
            CalendarWidgetStyle.COMPACT -> 10f
            CalendarWidgetStyle.MEDIUM -> 12f
            CalendarWidgetStyle.LARGE -> 13f
        }
        val weekdayTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = when (style) {
                CalendarWidgetStyle.COMPACT -> 8.5f
                CalendarWidgetStyle.MEDIUM -> 10f
                CalendarWidgetStyle.LARGE -> 11f
            }
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        weekdays.forEachIndexed { col, label ->
            weekdayTextPaint.color = when (label) {
                "일" -> colors.statusError
                "토" -> colors.scheduleStrong("blue")
                else -> colors.textSecondary
            }
            canvas.drawText(label, col * colW + colW / 2f, weekdayY, weekdayTextPaint)
        }

        val gridTop = when (style) {
            CalendarWidgetStyle.COMPACT -> 16f
            CalendarWidgetStyle.MEDIUM -> 22f
            CalendarWidgetStyle.LARGE -> 24f
        }

        if (style != CalendarWidgetStyle.COMPACT) {
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colors.borderSubtle
                strokeWidth = 1f
            }
            canvas.drawLine(0f, gridTop - 4f, widthDp, gridTop - 4f, dividerPaint)
        }

        val rowH = (heightDp - gridTop) / rowCount.toFloat()
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val dayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val chipTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = colors.textPrimary
        }

        cells.forEachIndexed { index, cell ->
            val row = index / 7
            val col = index % 7
            val cellX = col * colW
            val cellY = gridTop + row * rowH
            val cx = cellX + colW / 2f

            val baseDayColor = when {
                !cell.isCurrentMonth -> colors.textDisabled
                cell.date.dayOfWeek == DayOfWeek.SUNDAY -> colors.statusError
                cell.date.dayOfWeek == DayOfWeek.SATURDAY -> colors.scheduleStrong("blue")
                else -> colors.textPrimary
            }

            when (style) {
                CalendarWidgetStyle.COMPACT -> {
                    val circleCy = cellY + rowH * 0.42f
                    dayPaint.textAlign = Paint.Align.CENTER
                    dayPaint.textSize = 9.5f
                    if (cell.isToday) {
                        fillPaint.color = colors.accentPrimary
                        val radius = (rowH * 0.34f).coerceAtMost(8f)
                        canvas.drawCircle(cx, circleCy, radius, fillPaint)
                        dayPaint.color = colors.textOnAccent
                        dayPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    } else {
                        dayPaint.color = baseDayColor
                        dayPaint.typeface = Typeface.DEFAULT
                    }
                    val textBaseline = circleCy - (dayPaint.descent() + dayPaint.ascent()) / 2f
                    canvas.drawText(cell.date.dayOfMonth.toString(), cx, textBaseline, dayPaint)

                    if (cell.events.isNotEmpty()) {
                        val dots = cell.events.take(2)
                        val dotGap = 4.6f
                        val startDotX = cx - ((dots.size - 1) * dotGap) / 2f
                        val dotY = cellY + rowH - 3.2f
                        dots.forEachIndexed { di, ev ->
                            fillPaint.color = colors.scheduleStrong(ev.colorKey)
                            canvas.drawCircle(startDotX + di * dotGap, dotY, 1.7f, fillPaint)
                        }
                    }
                }

                CalendarWidgetStyle.MEDIUM -> {
                    if (cell.isToday) {
                        val rect = RectF(cellX + 2f, cellY + 1f, cellX + colW - 2f, cellY + rowH - 3f)
                        fillPaint.color = colors.surfaceSoftBlue
                        strokePaint.color = colors.accentPrimary
                        canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
                        canvas.drawRoundRect(rect, 8f, 8f, strokePaint)
                    }

                    dayPaint.textAlign = Paint.Align.CENTER
                    dayPaint.textSize = 11f
                    dayPaint.color = baseDayColor
                    dayPaint.typeface = if (cell.isToday) {
                        Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    } else {
                        Typeface.DEFAULT
                    }
                    canvas.drawText(cell.date.dayOfMonth.toString(), cx, cellY + 14.5f, dayPaint)

                    cell.events.take(2).forEachIndexed { ei, ev ->
                        val barY = cellY + 20f + ei * 6f
                        if (barY + 4f <= cellY + rowH - 2f) {
                            fillPaint.color = colors.scheduleStrong(ev.colorKey)
                            val rect = RectF(cellX + 5f, barY, cellX + colW - 5f, barY + 4f)
                            canvas.drawRoundRect(rect, 2f, 2f, fillPaint)
                        }
                    }
                }

                CalendarWidgetStyle.LARGE -> {
                    if (cell.isToday) {
                        val rect = RectF(cellX + 1.5f, cellY + 1f, cellX + colW - 1.5f, cellY + rowH - 2f)
                        fillPaint.color = colors.surfaceSoftBlue
                        strokePaint.color = colors.accentPrimary
                        canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
                        canvas.drawRoundRect(rect, 8f, 8f, strokePaint)
                    }

                    dayPaint.textAlign = Paint.Align.LEFT
                    dayPaint.textSize = 11f
                    dayPaint.color = baseDayColor
                    dayPaint.typeface = if (cell.isToday) {
                        Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    } else {
                        Typeface.DEFAULT
                    }
                    val dateLabel = if (cell.isCurrentMonth) {
                        cell.date.dayOfMonth.toString()
                    } else {
                        "${cell.date.monthValue}/${cell.date.dayOfMonth}"
                    }
                    canvas.drawText(dateLabel, cellX + 5f, cellY + 14f, dayPaint)

                    val chipHeight = 13.5f
                    val chipGap = 2f
                    val maxChips = if (rowCount >= 6) 1 else 2
                    cell.events.take(maxChips).forEachIndexed { ei, ev ->
                        val chipTop = cellY + 18.5f + ei * (chipHeight + chipGap)
                        if (chipTop + chipHeight <= cellY + rowH - 2f) {
                            val chipLeft = cellX + 2.5f
                            val chipRight = cellX + colW - 2.5f
                            fillPaint.color = colors.scheduleSoft(ev.colorKey)
                            canvas.drawRoundRect(
                                RectF(chipLeft, chipTop, chipRight, chipTop + chipHeight),
                                3f,
                                3f,
                                fillPaint
                            )
                            fillPaint.color = colors.scheduleStrong(ev.colorKey)
                            canvas.drawRoundRect(
                                RectF(chipLeft, chipTop, chipLeft + 2.5f, chipTop + chipHeight),
                                1.2f,
                                1.2f,
                                fillPaint
                            )
                            val maxTextWidth = (chipRight - chipLeft - 7f).coerceAtLeast(8f)
                            val clipped = TextUtils.ellipsize(
                                ev.text,
                                chipTextPaint,
                                maxTextWidth,
                                TextUtils.TruncateAt.END
                            ).toString()
                            val textY = chipTop + chipHeight * 0.74f
                            canvas.drawText(clipped, chipLeft + 4.5f, textY, chipTextPaint)
                        }
                    }

                    if (cell.events.size > maxChips) {
                        val moreY = cellY + 18.5f + maxChips * (chipHeight + chipGap) + 7f
                        if (moreY <= cellY + rowH - 1f) {
                            dayPaint.textSize = 8f
                            dayPaint.color = colors.textSecondary
                            dayPaint.typeface = Typeface.DEFAULT
                            canvas.drawText("+${cell.events.size - maxChips}", cellX + 4f, moreY, dayPaint)
                        }
                    }
                }
            }
        }

        return bitmap
    }
}
