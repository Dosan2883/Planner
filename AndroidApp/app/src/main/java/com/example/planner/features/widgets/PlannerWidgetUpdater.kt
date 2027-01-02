package com.example.planner.features.widgets

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

enum class PlannerWidgetKind {
    DDAY_2X1,
    MEMO_2X1,
    DDAY_MEMO_2X2,
    CALENDAR_2X2,
    CALENDAR_3X3,
    CALENDAR_4X4,
    CALENDAR_DDAY_2X3,
    CALENDAR_MEMO_2X3,
    ALL_2X4
}

object PlannerWidgetUpdater {
    const val EXTRA_WIDGET_DESTINATION = "extra_widget_destination"
    const val DEST_CALENDAR = "calendar"
    const val DEST_MEMO = "memo"
    const val DEST_ADD_SCHEDULE = "add_schedule"

    private const val MIN_FETCH_INTERVAL_MS = 2_000L
    private val executor = Executors.newSingleThreadExecutor()
    private val lastFetchElapsedMs = AtomicLong(-MIN_FETCH_INTERVAL_MS)

    private val providerEntries: List<Pair<Class<out BasePlannerWidgetProvider>, PlannerWidgetKind>> = listOf(
        DdayWidget2x1Provider::class.java to PlannerWidgetKind.DDAY_2X1,
        MemoWidget2x1Provider::class.java to PlannerWidgetKind.MEMO_2X1,
        DdayMemoWidget2x2Provider::class.java to PlannerWidgetKind.DDAY_MEMO_2X2,
        CalendarWidget2x2Provider::class.java to PlannerWidgetKind.CALENDAR_2X2,
        CalendarWidget3x3Provider::class.java to PlannerWidgetKind.CALENDAR_3X3,
        CalendarWidget4x4Provider::class.java to PlannerWidgetKind.CALENDAR_4X4,
        CalendarDdayWidget2x3Provider::class.java to PlannerWidgetKind.CALENDAR_DDAY_2X3,
        CalendarMemoWidget2x3Provider::class.java to PlannerWidgetKind.CALENDAR_MEMO_2X3,
        AllInOneWidget2x4Provider::class.java to PlannerWidgetKind.ALL_2X4
    )

    fun refreshAllAsync(context: Context) {
        val appContext = context.applicationContext
        executor.execute {
            runCatching { refreshAll(appContext) }
        }
    }

    fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val snapshot = PlannerWidgetBinder.loadSnapshot(appContext)
        providerEntries.forEach { (providerClass, kind) ->
            val ids = manager.getAppWidgetIds(ComponentName(appContext, providerClass))
            if (ids.isNotEmpty()) {
                val views = PlannerWidgetBinder.buildRemoteViews(appContext, kind, snapshot)
                manager.updateAppWidget(ids, views)
            }
        }
    }

    fun updateIds(
        context: Context,
        manager: AppWidgetManager,
        widgetIds: IntArray,
        kind: PlannerWidgetKind
    ) {
        if (widgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val snapshot = PlannerWidgetBinder.loadSnapshot(appContext)
        val views = PlannerWidgetBinder.buildRemoteViews(appContext, kind, snapshot)
        manager.updateAppWidget(widgetIds, views)
    }

    fun updateIdsAsync(context: Context, manager: AppWidgetManager, ids: IntArray, kind: PlannerWidgetKind,
                       pendingResult: BroadcastReceiver.PendingResult?, fetch: Boolean = false) {
        val appContext = context.applicationContext
        executor.execute {
            try {
                updateIds(appContext, manager, ids, kind)
                if (fetch) {
                    val now = SystemClock.elapsedRealtime()
                    val prev = lastFetchElapsedMs.get()
                    if (now - prev >= MIN_FETCH_INTERVAL_MS && lastFetchElapsedMs.compareAndSet(prev, now) &&
                        PlannerWidgetCache.refreshFromServer(appContext)) refreshAll(appContext)
                }
            } finally { pendingResult?.finish() }
        }
    }

}
