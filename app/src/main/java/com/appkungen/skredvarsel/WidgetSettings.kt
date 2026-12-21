package com.appkungen.skredvarsel

import android.content.Context
import org.json.JSONObject

/** Hva widgeten viser: valgt region eller lagret posisjon (felles for alle widgets, som før). */
data class WidgetSource(val regionId: String?, val coordinates: Pair<Double, Double>?) {
    companion object {
        fun load(ctx: Context): WidgetSource {
            val prefs = WidgetPreferences(ctx)
            val coords = prefs.fetchedCoord?.let {
                runCatching { JSONObject(it).let { j -> j.getDouble("lat") to j.getDouble("lng") } }.getOrNull()
            }
            return WidgetSource(if (coords == null) prefs.selectedRegion else null, coords)
        }
    }
}
