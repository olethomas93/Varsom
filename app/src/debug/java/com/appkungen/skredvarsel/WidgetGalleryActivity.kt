package com.appkungen.skredvarsel

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.RemoteViews
import com.appkungen.skredvarsel.models.AvalancheReport
import com.appkungen.varsomwidget.R
import java.time.LocalDate

/**
 * Debug-skjerm: tegner widgetens RemoteViews (samme kode som på hjemskjermen) i flere størrelser.
 * Start: adb shell am start -n com.appkungen.varsomwidget.debug/com.appkungen.skredvarsel.WidgetGalleryActivity --ei level 2
 */
class WidgetGalleryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val base = intent.getIntExtra("level", 2)
        val text = "Vær forsiktig i leområder som samler fokksnø. Husk at også små skred kan få store konsekvenser pga. oppstikkende stein."
        val today = LocalDate.now()
        val list = (-1..2).map { d ->
            val lvl = if (d == 2) 0 else ((base + d).coerceIn(1, 5))
            AvalancheReport("Lofoten og Vesterålen", lvl.toString(), text,
                "${today.plusDays(d.toLong())}T00:00:00", "${today.minusDays(1)}T16:31:00", 3007)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(48), dp(16), dp(48)) }
        val sizes = listOf(
            Triple(R.layout.widget_small, 170, 170),
            Triple(R.layout.widget_tiny, 80, 80),
            Triple(R.layout.widget_medium, 350, 170),
            Triple(R.layout.widget_large, 350, 330),
        )
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sizes.forEachIndexed { i, (layout, w, h) ->
            val rv: RemoteViews = WidgetRenderer.buildForPreview(this, layout, list)
            val host = FrameLayout(this)
            host.addView(rv.apply(this, host))
            val lp = LinearLayout.LayoutParams(dp(w), dp(h)).apply { setMargins(0, 0, dp(12), dp(16)) }
            if (i < 2) row.addView(host, lp) else col.addView(host, lp)
            if (i == 1) col.addView(row)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(if (intent.getBooleanExtra("dark", false)) Color.rgb(20, 22, 26) else Color.rgb(120, 150, 180))
            addView(col)
        })
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
