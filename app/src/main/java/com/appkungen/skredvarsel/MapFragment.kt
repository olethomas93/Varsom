package com.appkungen.skredvarsel

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebViewAssetLoader
import com.appkungen.skredvarsel.models.Region
import com.appkungen.varsomwidget.R
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Kart over alle varslingsregioner, farget etter faregrad. Trykk på en region for å velge den. */
class MapFragment : Fragment() {
    private var web: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        val assets = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx)).build()
        return WebView(ctx).apply {
            settings.javaScriptEnabled = true
            addJavascriptInterface(Bridge(), "Android")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? =
                    assets.shouldInterceptRequest(req.url)
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                    if (req.url.host == ASSET_HOST) return false
                    startActivity(Intent(Intent.ACTION_VIEW, req.url)); return true
                }
            }
            loadUrl("https://$ASSET_HOST/assets/map.html")
            web = this
        }
    }

    override fun onDestroyView() { web?.destroy(); web = null; super.onDestroyView() }

    /** Henter faregrad for i dag, i morgen og overmorgen og sender dem til kartet. */
    private fun loadLevels() {
        viewLifecycleOwner.lifecycleScope.launch {
            val regions = runCatching {
                withContext(Dispatchers.IO) {
                    val url = "${WidgetConstants.API_BASE_URL}/RegionSummary/Simple/${apiLanguage()}/${apiDate(0)}/${apiDate(2)}"
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 10_000; conn.readTimeout = 20_000
                    Gson().fromJson(conn.inputStream.bufferedReader().use { it.readText() }, Array<Region>::class.java)
                        .filter { it.TypeName == "A" }
                }
            }.getOrNull()
            val w = web ?: return@launch
            if (regions == null) {
                w.evaluateJavascript("showMessage(${JSONObject.quote(getString(R.string.regions_failed))})", null); return@launch
            }
            val obj = JSONObject()
            regions.forEach { r ->
                obj.put(r.Id, JSONObject().put("name", r.Name)
                    .put("levels", JSONArray(r.AvalancheWarningList.map { Danger.level(it.DangerLevel) })))
            }
            val days = JSONArray(listOf(getString(R.string.today), getString(R.string.tomorrow), shortDay(apiDate(2))))
            val prefs = WidgetPreferences(requireContext())
            val selected = if (prefs.fetchedCoord == null) prefs.selectedRegion else null
            val data = JSONObject().put("regions", obj).put("days", days).put("selected", selected ?: JSONObject.NULL)
            w.evaluateJavascript("setData($data)", null)
        }
    }

    inner class Bridge {
        @JavascriptInterface
        fun ready() { activity?.runOnUiThread { if (web != null) loadLevels() } }

        /** Brukeren trykket på en region: bruk den i widgeten og vis varselet. */
        @JavascriptInterface
        fun pick(id: String, name: String) {
            val act = activity as? ForecastDetailActivity ?: return
            act.runOnUiThread {
                WidgetPreferences(act).apply { fetchedCoord = null; selectedRegion = id; selectedRegionName = name }
                Toast.makeText(act, getString(R.string.selected_fmt, name), Toast.LENGTH_SHORT).show()
                WidgetRefreshWorker.refreshNow(act, force = true)
                act.reload(force = true, showForecastTab = true)
            }
        }
    }

    companion object { private const val ASSET_HOST = "appassets.androidplatform.net" }
}
