package com.example.planner.features.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle

abstract class BasePlannerWidgetProvider(
    private val kind: PlannerWidgetKind
) : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        PlannerWidgetUpdater.updateIds(context, appWidgetManager, appWidgetIds, kind)
        PlannerWidgetUpdater.fetchAndRefreshAsync(context, goAsync())
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        PlannerWidgetUpdater.updateIds(context, appWidgetManager, intArrayOf(appWidgetId), kind)
    }
}

class DdayWidget2x1Provider : BasePlannerWidgetProvider(PlannerWidgetKind.DDAY_2X1)
class MemoWidget2x1Provider : BasePlannerWidgetProvider(PlannerWidgetKind.MEMO_2X1)
class DdayMemoWidget2x2Provider : BasePlannerWidgetProvider(PlannerWidgetKind.DDAY_MEMO_2X2)
class CalendarWidget2x2Provider : BasePlannerWidgetProvider(PlannerWidgetKind.CALENDAR_2X2)
class CalendarWidget3x3Provider : BasePlannerWidgetProvider(PlannerWidgetKind.CALENDAR_3X3)
class CalendarWidget4x4Provider : BasePlannerWidgetProvider(PlannerWidgetKind.CALENDAR_4X4)
class CalendarDdayWidget2x3Provider : BasePlannerWidgetProvider(PlannerWidgetKind.CALENDAR_DDAY_2X3)
class CalendarMemoWidget2x3Provider : BasePlannerWidgetProvider(PlannerWidgetKind.CALENDAR_MEMO_2X3)
class AllInOneWidget2x4Provider : BasePlannerWidgetProvider(PlannerWidgetKind.ALL_2X4)
