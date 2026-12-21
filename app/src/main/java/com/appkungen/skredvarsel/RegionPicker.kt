package com.appkungen.skredvarsel

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.LifecycleCoroutineScope
import com.appkungen.skredvarsel.models.Region
import com.appkungen.varsomwidget.R
import com.google.android.material.button.MaterialButton
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Regionliste med faregrad i dag, i morgen og overmorgen. */
class RegionAdapter(private val context: Context) : BaseAdapter() {
    private var all: List<Region> = emptyList()
    private var shown: List<Region> = emptyList()
    var selectedId: String? = null
        set(value) { field = value; notifyDataSetChanged() }

    fun submit(regions: List<Region>) { all = regions; shown = regions; notifyDataSetChanged() }

    fun filter(query: String) {
        val q = query.trim().lowercase()
        shown = if (q.isEmpty()) all else all.filter { it.Name.lowercase().contains(q) }
        notifyDataSetChanged()
    }

    override fun getCount() = shown.size
    override fun getItem(position: Int): Region = shown[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val v = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_view, parent, false)
        val region = shown[position]
        v.findViewById<TextView>(R.id.area).text = region.Name
        v.findViewById<ImageView>(R.id.selected_mark).visibility =
            if (region.Id == selectedId) View.VISIBLE else View.GONE
        listOf(R.id.risk_today, R.id.risk_tomorrow, R.id.risk_dayafter).forEachIndexed { i, id ->
            val chip = v.findViewById<TextView>(id)
            val level = Danger.level(region.AvalancheWarningList.getOrNull(i)?.DangerLevel)
            chip.text = Danger.label(level)
            chip.setTextColor(Danger.onColor(context, level))
            chip.backgroundTintList = ColorStateList.valueOf(Danger.color(context, level))
            chip.contentDescription = Danger.name(context, level)
        }
        return v
    }
}

/**
 * Binder [R.layout.view_region_picker]: «Bruk min posisjon», søk og regionliste.
 * Verten (aktivitet eller fragment) eier tillatelsesforespørselen og kaller [onPermissionResult].
 */
class RegionPicker(
    private val context: Context,
    root: View,
    private val scope: LifecycleCoroutineScope,
    private val permissionLauncher: ActivityResultLauncher<Array<String>>,
    private val onPicked: (regionId: String?, regionName: String?, coordJson: String?) -> Unit,
) {
    private val adapter = RegionAdapter(context)
    private val list: ListView = root.findViewById(R.id.region_list)
    private val state: View = root.findViewById(R.id.list_state)
    private val progress: View = root.findViewById(R.id.list_progress)
    private val message: TextView = root.findViewById(R.id.list_message)
    private val retry: MaterialButton = root.findViewById(R.id.list_retry)
    private val locProgress: View = root.findViewById(R.id.location_progress)
    private val locDesc: TextView = root.findViewById(R.id.location_desc)
    private var loaded = false

    init {
        list.adapter = adapter
        adapter.selectedId = WidgetPreferences(context).let { if (it.fetchedCoord == null) it.selectedRegion else null }
        list.setOnItemClickListener { _, _, position, _ ->
            val r = adapter.getItem(position)
            WidgetPreferences(context).apply { selectedRegion = r.Id; selectedRegionName = r.Name }
            adapter.selectedId = r.Id
            onPicked(r.Id, r.Name, null)
        }
        root.findViewById<View>(R.id.location_card).setOnClickListener { useLocation() }
        root.findViewById<TextView>(R.id.search).doAfterTextChanged { text ->
            adapter.filter(text?.toString().orEmpty())
            showEmptyIfNeeded()
        }
        retry.setOnClickListener { load() }
        load()
    }

    fun load() {
        state.visibility = View.VISIBLE; progress.visibility = View.VISIBLE; retry.visibility = View.GONE
        message.setText(R.string.loading_regions)
        scope.launch {
            val regions = runCatching {
                withContext(Dispatchers.IO) {
                    val url = "${WidgetConstants.API_BASE_URL}/RegionSummary/Simple/${apiLanguage()}/${apiDate(0)}/${apiDate(2)}"
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 10_000; conn.readTimeout = 20_000
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    Gson().fromJson(body, Array<Region>::class.java).filter { it.TypeName == "A" }.sortedBy { it.Name }
                }
            }.getOrNull()
            if (regions.isNullOrEmpty()) {
                progress.visibility = View.GONE; retry.visibility = View.VISIBLE
                message.setText(R.string.regions_failed)
            } else {
                loaded = true
                adapter.submit(regions); showEmptyIfNeeded()
            }
        }
    }

    private fun showEmptyIfNeeded() {
        if (!loaded) return
        if (adapter.count > 0) { state.visibility = View.GONE; return }
        state.visibility = View.VISIBLE; progress.visibility = View.GONE
        message.setText(R.string.no_regions_match)
    }

    fun useLocation() {
        if (!LocationHelper.hasPermission(context)) { permissionLauncher.launch(LocationHelper.PERMISSIONS); return }
        if (!LocationHelper.isEnabled(context)) {
            Toast.makeText(context, R.string.location_unavailable, Toast.LENGTH_LONG).show(); return
        }
        locProgress.visibility = View.VISIBLE
        locDesc.setText(R.string.finding_position)
        scope.launch {
            val loc = LocationHelper.current(context)
            locProgress.visibility = View.GONE
            locDesc.setText(R.string.use_my_position_desc)
            if (loc == null) {
                Toast.makeText(context, R.string.location_unavailable, Toast.LENGTH_LONG).show()
            } else {
                val json = LocationHelper.toCoordJson(loc)
                WidgetPreferences(context).fetchedCoord = json
                adapter.selectedId = null
                onPicked(null, context.getString(R.string.my_position), json)
            }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (granted) useLocation()
        else Toast.makeText(context, R.string.location_denied, Toast.LENGTH_LONG).show()
    }
}
