package com.example.planner.features.calendarTodos.model

import androidx.annotation.ColorRes
import com.example.planner.R

enum class ScheduleColor(
    val key: String,
    @param:ColorRes val strongColorRes: Int,
    @param:ColorRes val softColorRes: Int
) {
    BLUE("blue", R.color.schedule_blue_strong, R.color.schedule_blue_soft),
    ORANGE("orange", R.color.schedule_orange_strong, R.color.schedule_orange_soft),
    GREEN("green", R.color.schedule_green_strong, R.color.schedule_green_soft),
    PURPLE("purple", R.color.schedule_purple_strong, R.color.schedule_purple_soft),
    PINK("pink", R.color.schedule_pink_strong, R.color.schedule_pink_soft);

    companion object {
        fun fromKey(key: String?): ScheduleColor =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: BLUE
    }
}
