package com.example.planner.features.widgets

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.planner.R
import com.example.planner.core.settings.PlannerSettings
import com.example.planner.core.settings.PlannerSettingsStore
import com.example.planner.features.calendarTodos.dday.model.DdayTodo
import com.example.planner.features.calendarTodos.model.CalendarTodo
import com.example.planner.features.notes.model.Note
import com.example.planner.features.notes.ui.MainActivity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

data class WidgetMemoPreview(
    val title: String,
    val preview: String,
    val updatedLabel: String
)

data class PlannerWidgetSnapshot(
    val settings: PlannerSettings,
    val colors: PlannerWidgetColors,
    val today: LocalDate,
    val todos: List<CalendarTodo>,
    val ddays: List<DdayTodo>,
    val latestMemo: WidgetMemoPreview?
)

object PlannerWidgetBinder {
    private val shortDateFormatter = DateTimeFormatter.ofPattern("MM.dd")

    fun loadSnapshot(context: Context): PlannerWidgetSnapshot {
        val settings = PlannerSettingsStore(context).load()
        val colors = PlannerWidgetTheme.resolve(context, settings)
        val today = LocalDate.now()
        val todos = PlannerWidgetCache.loadTodos(context)
        val notes = PlannerWidgetCache.loadNotes(context)

        val ddays = todos
            .filterNot { it.isCompleted }
            .mapNotNull { DdayTodo.from(it, today = today, includePast = settings.showPastDday) }
            .sortedWith(
                compareBy<DdayTodo> { it.remainingDays < 0L }
                    .thenBy { kotlin.math.abs(it.remainingDays) }
                    .thenBy { it.dueTime }
            )

        val latestNote = notes.maxByOrNull { it.updatedAt }
        val memoPreview = latestNote?.let { toMemoPreview(it) }

        return PlannerWidgetSnapshot(
            settings = settings,
            colors = colors,
            today = today,
            todos = todos,
            ddays = ddays,
            latestMemo = memoPreview
        )
    }

    fun buildRemoteViews(
        context: Context,
        kind: PlannerWidgetKind,
        snapshot: PlannerWidgetSnapshot
    ): RemoteViews = when (kind) {
        PlannerWidgetKind.DDAY_2X1 -> bindDday2x1(context, snapshot)
        PlannerWidgetKind.MEMO_2X1 -> bindMemo2x1(context, snapshot)
        PlannerWidgetKind.DDAY_MEMO_2X2 -> bindDdayMemo2x2(context, snapshot)
        PlannerWidgetKind.CALENDAR_2X2 -> bindCalendar2x2(context, snapshot)
        PlannerWidgetKind.CALENDAR_3X3 -> bindCalendar3x3(context, snapshot)
        PlannerWidgetKind.CALENDAR_4X4 -> bindCalendar4x4(context, snapshot)
        PlannerWidgetKind.CALENDAR_DDAY_2X3 -> bindCalendarDday2x3(context, snapshot)
        PlannerWidgetKind.CALENDAR_MEMO_2X3 -> bindCalendarMemo2x3(context, snapshot)
        PlannerWidgetKind.ALL_2X4 -> bindAll2x4(context, snapshot)
    }

    private fun bindDday2x1(context: Context, snap: PlannerWidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_dday_2x1)
        val c = snap.colors
        views.setInt(R.id.widgetRoot, "setBackgroundResource", c.cardBackgroundRes)
        views.setTextColor(R.id.widgetDdayHeader, c.textSecondary)
        views.setTextColor(R.id.widgetDdayDateBadge, c.textSecondary)
        views.setTextColor(R.id.widgetDdayEmpty, c.textDisabled)
        views.setOnClickPendingIntent(
            R.id.widgetRoot,
            openAppIntent(context, PlannerWidgetUpdater.DEST_CALENDAR, 101)
        )

        val primary = snap.ddays.firstOrNull()
        if (primary == null) {
            views.setViewVisibility(R.id.widgetDdayHeaderDot, View.GONE)
            views.setViewVisibility(R.id.widgetDdayDateBadge, View.GONE)
            views.setViewVisibility(R.id.widgetDdayContent, View.GONE)
            views.setViewVisibility(R.id.widgetDdayEmpty, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widgetDdayHeaderDot, View.VISIBLE)
            views.setViewVisibility(R.id.widgetDdayDateBadge, View.VISIBLE)
            views.setViewVisibility(R.id.widgetDdayContent, View.VISIBLE)
            views.setViewVisibility(R.id.widgetDdayEmpty, View.GONE)

            views.setInt(R.id.widgetDdayHeaderDot, "setColorFilter", c.scheduleStrong(primary.colorKey))
            views.setTextViewText(R.id.widgetDdayDateBadge, shortDate(primary.date))
            views.setTextViewText(R.id.widgetDdayCount, primary.ddayText)
            views.setTextColor(R.id.widgetDdayCount, if (primary.isUrgent) c.statusError else c.textPrimary)
            views.setTextViewText(R.id.widgetDdayTitle, primary.text)
            views.setTextColor(R.id.widgetDdayTitle, c.textPrimary)
            views.setTextViewText(R.id.widgetDdaySub, formatSubline(primary))
            views.setTextColor(R.id.widgetDdaySub, c.textSecondary)
        }
        return views
    }

    private fun bindMemo2x1(context: Context, snap: PlannerWidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_memo_2x1)
        val c = snap.colors
        views.setInt(R.id.widgetRoot, "setBackgroundResource", c.cardBackgroundRes)
        views.setInt(R.id.widgetMemoIcon, "setColorFilter", c.accentPrimary)
        views.setTextColor(R.id.widgetMemoHeader, c.textSecondary)
        views.setTextColor(R.id.widgetMemoTime, c.textSecondary)
        views.setTextColor(R.id.widgetMemoEmpty, c.textDisabled)
        views.setOnClickPendingIntent(
            R.id.widgetRoot,
            openAppIntent(context, PlannerWidgetUpdater.DEST_MEMO, 102)
        )

        val memo = snap.latestMemo
        if (memo == null) {
            views.setViewVisibility(R.id.widgetMemoTime, View.GONE)
            views.setViewVisibility(R.id.widgetMemoContent, View.GONE)
            views.setViewVisibility(R.id.widgetMemoEmpty, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widgetMemoTime, View.VISIBLE)
            views.setViewVisibility(R.id.widgetMemoContent, View.VISIBLE)
            views.setViewVisibility(R.id.widgetMemoEmpty, View.GONE)
            views.setTextViewText(R.id.widgetMemoTime, memo.updatedLabel)
            views.setTextViewText(R.id.widgetMemoTitle, memo.title)
            views.setTextColor(R.id.widgetMemoTitle, c.textPrimary)
            views.setTextViewText(R.id.widgetMemoPreview, memo.preview)
            views.setTextColor(R.id.widgetMemoPreview, c.textSecondary)
        }
        return views
    }

    private fun bindDdayMemo2x2(context: Context, snap: PlannerWidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_dday_memo_2x2)
        val c = snap.colors
        views.setInt(R.id.widgetRoot, "setBackgroundResource", c.cardBackgroundRes)
        views.setInt(R.id.widgetDivider1, "setBackgroundColor", c.borderSubtle)
        views.setOnClickPendingIntent(
            R.id.widgetDdaySection,
            openAppIntent(context, PlannerWidgetUpdater.DEST_CALENDAR, 103)
        )
        views.setOnClickPendingIntent(
            R.id.widgetMemoSection,
            openAppIntent(context, PlannerWidgetUpdater.DEST_MEMO, 104)
        )
        bindDdayTwoRows(views, snap, showSubline = false)
        bindMemoInset(views, snap)
        return views
    }

    private fun bindCalendar2x2(context: Context, snap: PlannerWidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_calendar_2x2)
        val c = snap.colors
        views.setInt(R.id.widgetRoot, "setBackgroundResource", c.cardBackgroundRes)
        bindCalendarHeader(views, snap, todayPillText = "오늘 ${snap.today.dayOfMonth}")
        val bitmap = CalendarWidgetBitmapRenderer.render(
            context = context,
            style = CalendarWidgetStyle.COMPACT,
            colors = c,
            todos = snap.todos,
            weekStartsOnMonday = snap.settings.weekStartsOnMonday,
            today = snap.today
        )
        views.setImageViewBitmap(R.id.widgetCalendarImage, bitmap)
        views.setOnClickPendingIntent(
            R.id.widgetRoot,
            openAppIntent(context, PlannerWidgetUpdater.DEST_CALENDAR, 105)
        )
        return views
    }

    private fun bindCalendar3x3(context: Context, snap: PlannerWidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_calendar_3x3)
        val c = snap.colors
        views.setInt(R.id.widgetRoot, "setBackgroundResource", c.cardBackgroundRes)
        bindCalendarHeader(views, snap, todayPillText = "${snap.today.monthValue}월 ${snap.today.dayOfMonth}일")
        val bitmap = CalendarWidgetBitmapRenderer.render(
            context = context,
            style = CalendarWidgetStyle.MEDIUM,
            colors = c,
            todos = snap.todos,
            weekStartsOnMonday = snap.settings.weekStartsOnMonday,
            today = snap.today
        )
        views.setImageViewBitmap(R.id.widgetCalendarImage, bitmap)
        views.setOnClickPendingIntent(
            R.id.widgetRoot,
            openAppIntent(context, PlannerWidgetUpdater.DEST_CALENDAR, 106)
        )
        return views
    }

    private fun bindCalendar4x4(context: Context, snap: PlannerWidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_calendar_4x4)
        val c = snap.colors
        views.setInt(R.id.widgetRoot, "setBackgroundResource", c.cardBackgroundRes)
        bindCalendarHeader(views, snap, todayPillText = "오늘")
        views.setInt(R.id.widgetCalendarAddButton, "setColorFilter", c.textOnAccent)
        val bitmap = CalendarWidgetBitmapRenderer.render(
            context = context,
            style = CalendarWidgetStyle.LARGE,
            colors = c,
            todos = snap.todos,
            weekStartsOnMonday = snap.settings.weekStartsOnMonday,
            today = snap.today
        )
        views.setImageViewBitmap(R.id.widgetCalendarImage, bitmap)
        views.setOnClickPendingIntent(
            R.id.widgetRoot,
            openAppIntent(context, PlannerWidgetUpdater.DEST_CALENDAR, 107)
        )
        views.setOnClickPendingIntent(
            R.id.widgetCalendarAddContainer,
            openAppIntent(context, PlannerWidgetUpdater.DEST_ADD_SCHEDULE, 108)
        )
        return views
    }

    private fun bindCalendarDday2x3(context: Context, snap: PlannerWidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_calendar_dday_2x3)
        val c = snap.colors
        views.setInt(R.id.widgetRoot, "setBackgroundResource", c.cardBackgroundRes)
        views.setInt(R.id.widgetDivider1, "setBackgroundColor", c.borderSubtle)
        bindCalendarHeader(views, snap, todayPillText = "오늘 ${snap.today.dayOfMonth}")
        val bitmap = CalendarWidgetBitmapRenderer.render(
            context = context,
            style = CalendarWidgetStyle.COMPACT,
            colors = c,
            todos = snap.todos,
            weekStartsOnMonday = snap.settings.weekStartsOnMonday,
            today = snap.today
        )
        views.setImageViewBitmap(R.id.widgetCalendarImage, bitmap)
        bindDdayTwoRows(views, snap, showSubline = true)
        views.setOnClickPendingIntent(
            R.id.widgetRoot,
            openAppIntent(context, PlannerWidgetUpdater.DEST_CALENDAR, 109)
        )
        return views
    }

    private fun bindCalendarMemo2x3(context: Context, snap: PlannerWidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_calendar_memo_2x3)
        val c = snap.colors
        views.setInt(R.id.widgetRoot, "setBackgroundResource", c.cardBackgroundRes)
        views.setInt(R.id.widgetDivider1, "setBackgroundColor", c.borderSubtle)
        bindCalendarHeader(views, snap, todayPillText = "오늘 ${snap.today.dayOfMonth}")
        val bitmap = CalendarWidgetBitmapRenderer.render(
            context = context,
            style = CalendarWidgetStyle.COMPACT,
            colors = c,
            todos = snap.todos,
            weekStartsOnMonday = snap.settings.weekStartsOnMonday,
            today = snap.today
        )
        views.setImageViewBitmap(R.id.widgetCalendarImage, bitmap)
        bindMemoInset(views, snap)
        views.setOnClickPendingIntent(
            R.id.widgetCalendarSection,
            openAppIntent(context, PlannerWidgetUpdater.DEST_CALENDAR, 110)
        )
        views.setOnClickPendingIntent(
            R.id.widgetMemoSection,
            openAppIntent(context, PlannerWidgetUpdater.DEST_MEMO, 111)
        )
        return views
    }

    private fun bindAll2x4(context: Context, snap: PlannerWidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_all_2x4)
        val c = snap.colors
        views.setInt(R.id.widgetRoot, "setBackgroundResource", c.cardBackgroundRes)
        views.setInt(R.id.widgetDivider1, "setBackgroundColor", c.borderSubtle)
        views.setInt(R.id.widgetDivider2, "setBackgroundColor", c.borderSubtle)
        bindCalendarHeader(views, snap, todayPillText = "오늘 ${snap.today.dayOfMonth}")
        val bitmap = CalendarWidgetBitmapRenderer.render(
            context = context,
            style = CalendarWidgetStyle.COMPACT,
            colors = c,
            todos = snap.todos,
            weekStartsOnMonday = snap.settings.weekStartsOnMonday,
            today = snap.today
        )
        views.setImageViewBitmap(R.id.widgetCalendarImage, bitmap)
        bindDdayTwoRows(views, snap, showSubline = true)
        bindMemoInset(views, snap)
        views.setOnClickPendingIntent(
            R.id.widgetCalendarSection,
            openAppIntent(context, PlannerWidgetUpdater.DEST_CALENDAR, 112)
        )
        views.setOnClickPendingIntent(
            R.id.widgetDdaySection,
            openAppIntent(context, PlannerWidgetUpdater.DEST_CALENDAR, 113)
        )
        views.setOnClickPendingIntent(
            R.id.widgetMemoSection,
            openAppIntent(context, PlannerWidgetUpdater.DEST_MEMO, 114)
        )
        return views
    }

    private fun bindCalendarHeader(
        views: RemoteViews,
        snap: PlannerWidgetSnapshot,
        todayPillText: String
    ) {
        val c = snap.colors
        views.setTextViewText(R.id.widgetCalendarMonth, "${snap.today.year}년 ${snap.today.monthValue}월")
        views.setTextColor(R.id.widgetCalendarMonth, c.textPrimary)
        views.setTextViewText(R.id.widgetCalendarTodayPill, todayPillText)
        views.setTextColor(R.id.widgetCalendarTodayPill, c.textPrimary)
        views.setInt(R.id.widgetCalendarTodayPill, "setBackgroundResource", c.pillBackgroundRes)
    }

    private fun bindDdayTwoRows(
        views: RemoteViews,
        snap: PlannerWidgetSnapshot,
        showSubline: Boolean
    ) {
        val c = snap.colors
        views.setTextColor(R.id.widgetDdayHeader, c.textSecondary)
        views.setTextColor(R.id.widgetDdayCountBadge, c.textSecondary)
        views.setTextColor(R.id.widgetDdayEmpty, c.textDisabled)

        if (snap.ddays.isEmpty()) {
            views.setViewVisibility(R.id.widgetDdayCountBadge, View.GONE)
            views.setViewVisibility(R.id.widgetDdayRow1, View.GONE)
            views.setViewVisibility(R.id.widgetDdayRow2, View.GONE)
            views.setViewVisibility(R.id.widgetDdayEmpty, View.VISIBLE)
            return
        }

        views.setViewVisibility(R.id.widgetDdayEmpty, View.GONE)
        views.setViewVisibility(R.id.widgetDdayCountBadge, View.VISIBLE)
        views.setTextViewText(R.id.widgetDdayCountBadge, "${snap.ddays.size}건")

        val first = snap.ddays[0]
        views.setViewVisibility(R.id.widgetDdayRow1, View.VISIBLE)
        views.setInt(R.id.widgetDdayDot1, "setColorFilter", c.scheduleStrong(first.colorKey))
        views.setTextViewText(R.id.widgetDdayValue1, first.ddayText)
        views.setTextColor(R.id.widgetDdayValue1, if (first.isUrgent) c.statusError else c.textPrimary)
        views.setTextViewText(R.id.widgetDdayTitle1, first.text)
        views.setTextColor(R.id.widgetDdayTitle1, c.textPrimary)
        if (showSubline) {
            views.setViewVisibility(R.id.widgetDdaySub1, View.VISIBLE)
            views.setTextViewText(R.id.widgetDdaySub1, formatSubline(first))
            views.setTextColor(R.id.widgetDdaySub1, c.textSecondary)
        }

        val second = snap.ddays.getOrNull(1)
        if (second == null) {
            views.setViewVisibility(R.id.widgetDdayRow2, View.GONE)
        } else {
            views.setViewVisibility(R.id.widgetDdayRow2, View.VISIBLE)
            views.setInt(R.id.widgetDdayDot2, "setColorFilter", c.scheduleStrong(second.colorKey))
            views.setTextViewText(R.id.widgetDdayValue2, second.ddayText)
            views.setTextColor(R.id.widgetDdayValue2, if (second.isUrgent) c.statusError else c.textPrimary)
            views.setTextViewText(R.id.widgetDdayTitle2, second.text)
            views.setTextColor(R.id.widgetDdayTitle2, c.textPrimary)
            if (showSubline) {
                views.setViewVisibility(R.id.widgetDdaySub2, View.VISIBLE)
                views.setTextViewText(R.id.widgetDdaySub2, formatSubline(second))
                views.setTextColor(R.id.widgetDdaySub2, c.textSecondary)
            }
        }
    }

    private fun bindMemoInset(views: RemoteViews, snap: PlannerWidgetSnapshot) {
        val c = snap.colors
        views.setInt(R.id.widgetMemoIcon, "setColorFilter", c.accentPrimary)
        views.setTextColor(R.id.widgetMemoHeader, c.textSecondary)
        views.setTextColor(R.id.widgetMemoTime, c.textSecondary)
        views.setInt(R.id.widgetMemoInset, "setBackgroundResource", c.memoInsetBackgroundRes)
        views.setTextColor(R.id.widgetMemoEmpty, c.textDisabled)

        val memo = snap.latestMemo
        if (memo == null) {
            views.setViewVisibility(R.id.widgetMemoTime, View.GONE)
            views.setViewVisibility(R.id.widgetMemoContent, View.GONE)
            views.setViewVisibility(R.id.widgetMemoEmpty, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widgetMemoTime, View.VISIBLE)
            views.setViewVisibility(R.id.widgetMemoContent, View.VISIBLE)
            views.setViewVisibility(R.id.widgetMemoEmpty, View.GONE)
            views.setTextViewText(R.id.widgetMemoTime, memo.updatedLabel)
            views.setTextViewText(R.id.widgetMemoTitle, memo.title)
            views.setTextColor(R.id.widgetMemoTitle, c.textPrimary)
            views.setTextViewText(R.id.widgetMemoPreview, memo.preview)
            views.setTextColor(R.id.widgetMemoPreview, c.textSecondary)
        }
    }

    private fun openAppIntent(context: Context, destination: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(PlannerWidgetUpdater.EXTRA_WIDGET_DESTINATION, destination)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun shortDate(isoDate: String): String =
        runCatching { LocalDate.parse(isoDate).format(shortDateFormatter) }.getOrDefault(isoDate)

    private fun formatSubline(dday: DdayTodo): String {
        val date = shortDate(dday.date)
        return if (dday.hasTime) {
            val time = dday.startTime?.takeIf { it.isNotBlank() } ?: dday.dueTime
            "$date · $time"
        } else {
            "$date · 종일"
        }
    }

    private fun toMemoPreview(note: Note): WidgetMemoPreview {
        val nonBlankLines = note.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val title = nonBlankLines.firstOrNull() ?: "제목 없음"
        val preview = nonBlankLines.drop(1).joinToString(" ").ifBlank { title }
        val updated = formatMemoTime(note.updatedAt)
        return WidgetMemoPreview(title = title, preview = preview, updatedLabel = updated)
    }

    private fun formatMemoTime(iso: String): String {
        val trimmed = iso.trim()
        runCatching { OffsetDateTime.parse(trimmed).toLocalDateTime() }
            .recoverCatching { LocalDateTime.parse(trimmed.take(19)) }
            .onSuccess { dt ->
                return if (dt.toLocalDate() == LocalDate.now()) {
                    dt.format(DateTimeFormatter.ofPattern("HH:mm"))
                } else {
                    dt.format(shortDateFormatter)
                }
            }
        val datePart = trimmed.take(10)
        return if (datePart.length == 10 && datePart[4] == '-' && datePart[7] == '-') {
            datePart.substring(5).replace('-', '.')
        } else {
            ""
        }
    }
}
