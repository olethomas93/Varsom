package com.appkungen.skredvarsel

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.appkungen.skredvarsel.repository.AvalancheForecastRepository

/**
 * Widget-mottakeren. Klassenavnet må ikke endres: widgets som allerede ligger på
 * hjemskjermen hos brukerne er knyttet til det.
 * Nettkall gjøres av [WidgetRefreshWorker]; her tegnes bufret varsel med en gang.
 */
class VarsomWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_REFRESH = "com.appkungen.skredvarsel.REFRESH"
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { drawCached(context, appWidgetManager, it) }
        WidgetRefreshWorker.schedulePeriodic(context)
        WidgetRefreshWorker.refreshNow(context)
    }

    override fun onEnabled(context: Context) = WidgetRefreshWorker.schedulePeriodic(context)

    override fun onDisabled(context: Context) {
        WidgetRefreshWorker.cancelPeriodic(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        // Android 12+ bytter layout selv; eldre versjoner trenger ny tegning
        drawCached(context, appWidgetManager, appWidgetId)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val mgr = AppWidgetManager.getInstance(context)
        when (intent.action) {
            ACTION_REFRESH -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                if (id != AppWidgetManager.INVALID_APPWIDGET_ID) WidgetRenderer.showLoading(context, mgr, id)
                WidgetRefreshWorker.refreshNow(context, force = true)
            }
            WidgetConstants.ACTION_SET_REGION -> {
                intent.getStringExtra("selectedRegion")?.let { WidgetPreferences(context).selectedRegion = it }
                redrawAll(context, mgr)
            }
            WidgetConstants.ACTION_SET_COORD -> {
                intent.getStringExtra("fetchedCoord")?.let { WidgetPreferences(context).fetchedCoord = it }
                redrawAll(context, mgr)
            }
        }
    }

    private fun redrawAll(context: Context, mgr: AppWidgetManager) {
        WidgetRefreshWorker.widgetIds(context).forEach { WidgetRenderer.showLoading(context, mgr, it) }
        WidgetRefreshWorker.refreshNow(context, force = true)
    }

    private fun drawCached(context: Context, mgr: AppWidgetManager, id: Int) {
        val source = WidgetSource.load(context)
        val cached = AvalancheForecastRepository(context).peekCached(source.regionId, source.coordinates)
        if (cached != null && cached.data.isNotEmpty()) {
            WidgetRenderer.showForecast(context, mgr, id, cached.data, stale = false)
        } else {
            WidgetRenderer.showLoading(context, mgr, id)
        }
    }
}
