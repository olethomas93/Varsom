package com.appkungen.skredvarsel

import android.content.Context
import androidx.annotation.ColorInt
import com.appkungen.varsomwidget.R

/**
 * Faregrad (0–5) med Varsoms farger, navn og ikoner. Brukes av widget, app og varsler,
 * så alle steder viser samme farge for samme faregrad.
 */
object Danger {
    fun level(value: String?): Int = value?.trim()?.toIntOrNull()?.coerceIn(0, 5) ?: 0

    @ColorInt
    fun color(ctx: Context, level: Int): Int = ctx.getColor(
        when (level) {
            1 -> R.color.danger_1
            2 -> R.color.danger_2
            3 -> R.color.danger_3
            4 -> R.color.danger_4
            5 -> R.color.danger_5
            else -> R.color.danger_0
        }
    )

    /** Tekstfarge som er lesbar oppå [color]. */
    @ColorInt
    fun onColor(ctx: Context, level: Int): Int =
        ctx.getColor(if (level >= 4) R.color.on_danger_dark else R.color.on_danger_light)

    fun name(ctx: Context, level: Int): String = ctx.getString(
        when (level) {
            1 -> R.string.danger_1
            2 -> R.string.danger_2
            3 -> R.string.danger_3
            4 -> R.string.danger_4
            5 -> R.string.danger_5
            else -> R.string.danger_0
        }
    )

    fun icon(level: Int): Int = when (level) {
        1 -> R.drawable.level_1
        2 -> R.drawable.level_2
        3 -> R.drawable.level_3
        4, 5 -> R.drawable.level_4
        else -> R.drawable.level_0
    }

    /** Tall som vises; 0 betyr «ikke vurdert ennå». */
    fun label(level: Int): String = if (level == 0) "–" else level.toString()
}

/** Beholdt for eksisterende kall. */
object DangerLevelMapper {
    fun getLevelIcon(dangerLevel: String): Int = Danger.icon(Danger.level(dangerLevel))
}
