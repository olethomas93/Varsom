package com.appkungen.skredvarsel

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.appkungen.skredvarsel.models.AvalancheReport
import com.appkungen.varsomwidget.R
import com.google.gson.Gson

/**
 * Tegner widgeten. Tre layouter velges etter størrelse:
 *  - liten (smal): hele flaten i faregradens farge
 *  - bred (≥ 220 dp): fargeblokk + hovedtekst + tre dager
 *  - stor (≥ 220 × 200 dp): overskrift, dagens fare, hele teksten og tre dager
 * På Android 12+ bytter systemet selv layout når widgeten endrer størrelse.
 */
object WidgetRenderer {
    private const val SMALL_DP = 110f
    private const val WIDE_DP = 220f
    private const val MEDIUM_H_DP = 100f
    private const val TALL_DP = 200f
    private val DAY_IDS = arrayOf(
        intArrayOf(R.id.d0_bg, R.id.d0_num, R.id.d0_day, R.id.d0_name),
        intArrayOf(R.id.d1_bg, R.id.d1_num, R.id.d1_day, R.id.d1_name),
        intArrayOf(R.id.d2_bg, R.id.d2_num, R.id.d2_day, R.id.d2_name),
    )

    fun showForecast(
        ctx: Context, mgr: AppWidgetManager, id: Int,
        forecasts: List<AvalancheReport>, stale: Boolean, updatedAt: Long? = null,
    ) {
        if (forecasts.isEmpty()) {
            showError(ctx, mgr, id, ctx.getString(R.string.widget_error_not_enough)); return
        }
        val tiny = build(ctx, R.layout.widget_tiny, id, forecasts, stale)
        val small = build(ctx, R.layout.widget_small, id, forecasts, stale)
        val medium = build(ctx, R.layout.widget_medium, id, forecasts, stale)
        val large = build(ctx, R.layout.widget_large, id, forecasts, stale)
        val views = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Systemet velger den største layouten som får plass
            RemoteViews(mapOf(
                SizeF(40f, 40f) to tiny,
                SizeF(SMALL_DP, SMALL_DP) to small,
                SizeF(WIDE_DP, MEDIUM_H_DP) to medium,
                SizeF(WIDE_DP, TALL_DP) to large,
            ))
        } else {
            val o = mgr.getAppWidgetOptions(id)
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            when {
                w >= WIDE_DP && h >= TALL_DP -> large
                w >= WIDE_DP && h >= MEDIUM_H_DP -> medium
                w >= SMALL_DP && h >= SMALL_DP -> small
                else -> tiny
            }
        }
        mgr.updateAppWidget(id, views)
    }

    /** For debug-galleriet. */
    fun buildForPreview(ctx: Context, layout: Int, list: List<AvalancheReport>) = build(ctx, layout, 0, list, stale = false)

    private fun build(ctx: Context, layout: Int, id: Int, list: List<AvalancheReport>, stale: Boolean): RemoteViews {
        val v = RemoteViews(ctx.packageName, layout)
        val ti = todayIndex(list)
        val today = list[ti]
        val level = Danger.level(today.DangerLevel)
        val bg = Danger.color(ctx, level)
        val fg = Danger.onColor(ctx, level)
        val dayToday = ctx.getString(R.string.today)
        val dayTomorrow = ctx.getString(R.string.tomorrow)

        v.setInt(R.id.hero_bg, "setColorFilter", bg)
        v.setTextViewText(R.id.risk_number, Danger.label(level))
        v.setTextColor(R.id.risk_number, fg)
        if (layout != R.layout.widget_tiny) {
            v.setTextViewText(R.id.level_name, Danger.name(ctx, level))
            v.setTextColor(R.id.level_name, fg)
            v.setTextViewText(R.id.area_name, today.RegionName)
        }
        v.setImageViewResource(R.id.risk_image, Danger.icon(level))
        v.setContentDescription(R.id.root, "${today.RegionName}: ${ctx.getString(R.string.danger_level_fmt, Danger.label(level))}, ${Danger.name(ctx, level)}")

        if (layout == R.layout.widget_small || layout == R.layout.widget_medium) {
            val scale = mapOf(5 to R.id.scale_5, 4 to R.id.scale_4, 3 to R.id.scale_3, 2 to R.id.scale_2)
            scale.forEach { (l, id) -> v.setViewVisibility(id, if (level in 1..4 && l > level) View.VISIBLE else View.INVISIBLE) }
        }
        when (layout) {
            R.layout.widget_tiny -> Unit
            R.layout.widget_small -> {
                v.setTextColor(R.id.area_name, fg)
                v.setTextColor(R.id.widget_current_day, fg)
                v.setTextViewText(R.id.widget_current_day,
                    if (stale) "⚠ " + relativeDay(today.ValidFrom, dayToday, dayTomorrow)
                    else relativeDay(today.ValidFrom, dayToday, dayTomorrow))
            }
            else -> {
                // Maskinoversatt hovedtekst hvis brukeren har slått på oversettelse i appen
                v.setTextViewText(R.id.risk_description, ForecastTranslator.cached(ctx, today.MainText) ?: today.MainText)
                // Tre dager: i dag og de neste to (gårsdagen er ikke interessant i en widget)
                for (k in 0 until 3) {
                    val r = list.getOrNull(ti + k)
                    val ids = DAY_IDS[k]
                    if (r == null) { v.setViewVisibility(ids[1], View.INVISIBLE); continue }
                    val l = Danger.level(r.DangerLevel)
                    v.setInt(ids[0], "setColorFilter", Danger.color(ctx, l))
                    v.setTextViewText(ids[1], Danger.label(l))
                    v.setTextColor(ids[1], Danger.onColor(ctx, l))
                    // Bred widget har lite plass: «I dag», så korte ukedager
                    val dayText = when {
                        k == 0 -> dayToday
                        k == 1 && layout == R.layout.widget_large -> dayTomorrow
                        else -> shortDay(r.ValidFrom)
                    }
                    v.setTextViewText(ids[2], dayText)
                    if (layout == R.layout.widget_large) {
                        v.setTextViewText(ids[3], if (l == 0) ctx.getString(R.string.not_published) else Danger.name(ctx, l))
                    }
                }
                if (layout == R.layout.widget_large) {
                    v.setTextViewText(R.id.date, parseDateString(today.ValidFrom))
                    v.setTextViewText(R.id.level_caption, ctx.getString(R.string.danger_level_fmt, Danger.label(level)))
                    v.setTextColor(R.id.level_caption, fg)
                    val clock = publishClock(today.PublishTime)
                    val status = buildList {
                        if (stale) add(ctx.getString(R.string.widget_stale, clock.ifEmpty { "?" }))
                        else if (clock.isNotEmpty()) add(ctx.getString(R.string.widget_published, clock))
                        add(ctx.getString(R.string.source_varsom))
                    }.joinToString(" · ")
                    v.setTextViewText(R.id.status, status)
                }
                v.setOnClickPendingIntent(R.id.refresh, refreshIntent(ctx, id))
            }
        }
        v.setOnClickPendingIntent(R.id.root, detailIntent(ctx, id, list))
        return v
    }

    fun showLoading(ctx: Context, mgr: AppWidgetManager, id: Int) {
        mgr.updateAppWidget(id, RemoteViews(ctx.packageName, R.layout.widget_loading))
    }

    fun showError(ctx: Context, mgr: AppWidgetManager, id: Int, message: String) {
        val v = RemoteViews(ctx.packageName, R.layout.widget_error)
        v.setTextViewText(R.id.error_message, message)
        v.setOnClickPendingIntent(R.id.root, refreshIntent(ctx, id))
        mgr.updateAppWidget(id, v)
    }

    fun errorMessage(ctx: Context, e: Exception): String = ctx.getString(
        when {
            e is java.net.UnknownHostException -> R.string.widget_error_no_network
            e is java.net.SocketTimeoutException -> R.string.widget_error_timeout
            e.message?.contains("404") == true -> R.string.widget_error_not_found
            e.message?.contains(" 5") == true -> R.string.widget_error_server
            else -> R.string.widget_error_generic
        }
    )

    private fun refreshIntent(ctx: Context, id: Int): PendingIntent {
        val i = Intent(ctx, VarsomWidgetProvider::class.java).apply {
            action = VarsomWidgetProvider.ACTION_REFRESH
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        }
        return PendingIntent.getBroadcast(ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun detailIntent(ctx: Context, id: Int, list: List<AvalancheReport>): PendingIntent {
        val i = Intent(ctx, ForecastDetailActivity::class.java).apply {
            putExtra("forecastJson", Gson().toJson(list))
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
