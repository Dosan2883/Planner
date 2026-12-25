package com.example.planner.features.widgets

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.example.planner.R
import com.example.planner.core.settings.PlannerSettings
import com.example.planner.features.calendarTodos.model.ScheduleColor

data class PlannerWidgetColors(
    val isDark: Boolean,
    @param:ColorInt val surfaceCard: Int,
    @param:ColorInt val surfaceDisabled: Int,
    @param:ColorInt val surfaceSoftBlue: Int,
    @param:ColorInt val textPrimary: Int,
    @param:ColorInt val textSecondary: Int,
    @param:ColorInt val textDisabled: Int,
    @param:ColorInt val textOnAccent: Int,
    @param:ColorInt val borderSubtle: Int,
    @param:ColorInt val borderMemo: Int,
    @param:ColorInt val accentPrimary: Int,
    @param:ColorInt val statusError: Int,
    @param:DrawableRes val cardBackgroundRes: Int,
    @param:DrawableRes val memoInsetBackgroundRes: Int,
    @param:DrawableRes val pillBackgroundRes: Int,
    private val scheduleStrongMap: Map<ScheduleColor, Int>,
    private val scheduleSoftMap: Map<ScheduleColor, Int>
) {
    @ColorInt
    fun scheduleStrong(key: String?): Int =
        scheduleStrongMap[ScheduleColor.fromKey(key)] ?: accentPrimary

    @ColorInt
    fun scheduleSoft(key: String?): Int =
        scheduleSoftMap[ScheduleColor.fromKey(key)] ?: surfaceSoftBlue
}

object PlannerWidgetTheme {
    fun resolve(context: Context, settings: PlannerSettings): PlannerWidgetColors {
        val isDark = if (settings.systemTheme) {
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        } else {
            settings.darkMode
        }

        val config = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (isDark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        val themedContext = context.createConfigurationContext(config)
        fun color(resId: Int): Int = ContextCompat.getColor(themedContext, resId)

        val strongMap = ScheduleColor.entries.associateWith { color(it.strongColorRes) }
        val softMap = ScheduleColor.entries.associateWith { color(it.softColorRes) }

        return PlannerWidgetColors(
            isDark = isDark,
            surfaceCard = color(R.color.surface_card),
            surfaceDisabled = color(R.color.surface_disabled),
            surfaceSoftBlue = color(R.color.surface_soft_blue),
            textPrimary = color(R.color.text_primary),
            textSecondary = color(R.color.text_secondary),
            textDisabled = color(R.color.text_disabled),
            textOnAccent = color(R.color.text_on_accent),
            borderSubtle = color(R.color.border_subtle),
            borderMemo = color(R.color.border_input_memo),
            accentPrimary = color(R.color.accent_primary),
            statusError = color(R.color.status_error),
            cardBackgroundRes = if (isDark) R.drawable.bg_widget_card_dark else R.drawable.bg_widget_card_light,
            memoInsetBackgroundRes = if (isDark) R.drawable.bg_widget_memo_inset_dark else R.drawable.bg_widget_memo_inset_light,
            pillBackgroundRes = if (isDark) R.drawable.bg_widget_pill_dark else R.drawable.bg_widget_pill_light,
            scheduleStrongMap = strongMap,
            scheduleSoftMap = softMap
        )
    }
}
