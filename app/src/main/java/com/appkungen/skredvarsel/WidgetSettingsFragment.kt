package com.appkungen.skredvarsel

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.appkungen.varsomwidget.R

/** «Område»-fanen: velg region eller posisjon for widget og daglig varsel. */
class WidgetSettingsFragment : Fragment() {
    private var picker: RegionPicker? = null

    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        picker?.onPermissionResult(it.values.any { granted -> granted })
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_widget_settings, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        showCurrent(view)
        setupAddWidget(view)
        picker = RegionPicker(requireContext(), view, viewLifecycleOwner.lifecycleScope, permission) { _, name, _ ->
            showCurrent(view)
            Toast.makeText(requireContext(), getString(R.string.selected_fmt, name), Toast.LENGTH_SHORT).show()
            WidgetRefreshWorker.refreshNow(requireContext(), force = true)
            (activity as? ForecastDetailActivity)?.reload(force = true, showForecastTab = true)
        }
    }

    private fun showCurrent(view: View) {
        val prefs = WidgetPreferences(requireContext())
        view.findViewById<TextView>(R.id.current_region_text).text = when {
            prefs.fetchedCoord != null -> getString(R.string.my_position)
            prefs.selectedRegionName != null -> prefs.selectedRegionName
            else -> "Tromsø"
        }
    }

    /** Knapp for å legge widgeten på hjemskjermen, hvis brukeren ikke har en ennå. */
    private fun setupAddWidget(view: View) {
        val ctx = requireContext()
        val mgr = AppWidgetManager.getInstance(ctx)
        val card = view.findViewById<View>(R.id.add_widget_card)
        val hasWidget = mgr.getAppWidgetIds(ComponentName(ctx, VarsomWidgetProvider::class.java)).isNotEmpty()
        val canPin = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && mgr.isRequestPinAppWidgetSupported
        card.visibility = if (!hasWidget && canPin) View.VISIBLE else View.GONE
        card.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                mgr.requestPinAppWidget(ComponentName(ctx, VarsomWidgetProvider::class.java), null, null)
        }
    }
}
