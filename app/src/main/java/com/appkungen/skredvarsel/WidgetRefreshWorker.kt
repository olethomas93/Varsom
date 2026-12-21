package com.appkungen.skredvarsel

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.appkungen.skredvarsel.repository.AvalancheForecastRepository
import java.util.concurrent.TimeUnit

/**
 * Henter varselet og tegner alle widgets. Kjøres hver time og når brukeren trykker ↻.
 * Erstatter nettkall direkte i widget-mottakeren, som Android kan avbryte midt i.
 */
class WidgetRefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val ids = widgetIds(ctx)
        if (ids.isEmpty()) return Result.success()
        val force = inputData.getBoolean(KEY_FORCE, false)
        val source = WidgetSource.load(ctx)
        val repo = AvalancheForecastRepository(ctx)
        val mgr = AppWidgetManager.getInstance(ctx)

        when (val result = repo.getForecast(source.regionId, source.coordinates, force)) {
            is AvalancheForecastRepository.Result.Success -> {
                // Oversett hovedteksten først hvis språkmodellene allerede er lastet ned
                if (ForecastTranslator.isReady()) result.data.forEach { ForecastTranslator.translate(ctx, it.MainText) }
                ids.forEach { WidgetRenderer.showForecast(ctx, mgr, it, result.data, stale = false) }
            }
            is AvalancheForecastRepository.Result.Error -> {
                val cached = result.cachedData
                if (cached != null) ids.forEach { WidgetRenderer.showForecast(ctx, mgr, it, cached, stale = true) }
                else ids.forEach { WidgetRenderer.showError(ctx, mgr, it, WidgetRenderer.errorMessage(ctx, result.exception)) }
                return if (runAttemptCount < 2) Result.retry() else Result.success()
            }
            else -> Unit
        }
        return Result.success()
    }

    companion object {
        private const val KEY_FORCE = "force"
        private const val PERIODIC = "skredvarsel-periodic"
        private const val NOW = "skredvarsel-now"

        fun widgetIds(ctx: Context): IntArray = AppWidgetManager.getInstance(ctx)
            .getAppWidgetIds(ComponentName(ctx, VarsomWidgetProvider::class.java))

        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun refreshNow(ctx: Context, force: Boolean = false) {
            val req = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setInputData(workDataOf(KEY_FORCE to force))
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
        }

        fun schedulePeriodic(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(1, TimeUnit.HOURS)
                .setConstraints(network)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun cancelPeriodic(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(PERIODIC)
    }
}
