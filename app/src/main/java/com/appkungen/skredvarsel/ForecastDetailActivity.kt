package com.appkungen.skredvarsel

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.appkungen.skredvarsel.models.AvalancheReport
import com.appkungen.skredvarsel.repository.AvalancheForecastRepository
import com.appkungen.varsomwidget.R
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.color.DynamicColors
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.launch

/**
 * Appens hovedskjerm (åpnes fra widgeten eller app-ikonet) med tre faner:
 * Varsel, Kart (alle regioner), Område (hva widgeten viser) og Varsler (daglig melding).
 */
class ForecastDetailActivity : AppCompatActivity() {
    private var forecasts = ArrayList<AvalancheReport>()
    private lateinit var pager: ViewPager2
    private lateinit var toolbar: MaterialToolbar

    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_forecast_detail)
        val root = findViewById<View>(R.id.detail_root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.updatePadding(top = b.top, bottom = b.bottom, left = b.left, right = b.right); insets
        }
        toolbar = findViewById(R.id.detail_toolbar)
        pager = findViewById(R.id.view_pager)

        val json = intent.getStringExtra("forecastJson")
        if (json != null) {
            forecasts = parseJsonToArrayList(json)
            setupTabs()
        } else {
            reload(force = false)
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("forecastJson")?.let { forecasts = parseJsonToArrayList(it); setupTabs() }
    }

    /** Henter varsel for området widgeten viser (også etter at området er endret). */
    fun reload(force: Boolean, showForecastTab: Boolean = false) {
        findViewById<View>(R.id.loading).visibility = View.VISIBLE
        lifecycleScope.launch {
            val source = WidgetSource.load(this@ForecastDetailActivity)
            val result = AvalancheForecastRepository(this@ForecastDetailActivity)
                .getForecast(source.regionId, source.coordinates, force)
            forecasts = ArrayList(
                when (result) {
                    is AvalancheForecastRepository.Result.Success -> result.data
                    is AvalancheForecastRepository.Result.Error -> result.cachedData.orEmpty()
                    else -> emptyList()
                }
            )
            findViewById<View>(R.id.loading).visibility = View.GONE
            setupTabs(if (showForecastTab) 0 else pager.currentItem)
        }
    }

    private fun setupTabs(page: Int = 0) {
        val region = forecasts.getOrNull(todayIndex(forecasts))?.RegionName
        toolbar.title = region ?: getString(R.string.app_name)
        toolbar.subtitle = if (region != null) getString(R.string.app_name) else null
        pager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = 4
            override fun createFragment(position: Int): Fragment = when (position) {
                0 -> ForecastFragment.newInstance(forecasts)
                1 -> MapFragment()
                2 -> WidgetSettingsFragment()
                else -> NotificationsFragment()
            }
            // Ny id per innlasting, så Varsel-fanen bygges på nytt med nye data
            private val stamp = System.nanoTime()
            override fun getItemId(position: Int) = stamp + position
            override fun containsItem(itemId: Long) = itemId - stamp in 0..3
        }
        TabLayoutMediator(findViewById<TabLayout>(R.id.tab_layout), pager) { tab, position ->
            tab.setText(arrayOf(R.string.tab_forecast, R.string.tab_map, R.string.tab_area, R.string.tab_notifications)[position])
        }.attach()
        // Sveip mellom faner er av, ellers kolliderer det med panorering i kartet
        pager.isUserInputEnabled = false
        pager.offscreenPageLimit = 1
        pager.setCurrentItem(page, false)
    }
}
