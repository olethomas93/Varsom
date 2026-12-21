package com.appkungen.skredvarsel

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.appkungen.skredvarsel.models.AvalancheProblem
import com.appkungen.skredvarsel.models.AvalancheReport
import com.appkungen.skredvarsel.models.DetailedAvalancheReport
import com.appkungen.skredvarsel.models.MountainWeather
import com.appkungen.varsomwidget.R
import com.google.android.material.card.MaterialCardView
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Varsel-fanen: dagens fare øverst, dagvalg og detaljene fra NVE. */
class ForecastFragment : Fragment() {
    private var forecasts: List<AvalancheReport> = emptyList()
    private var details: List<DetailedAvalancheReport> = emptyList()
    private var selected = 0
    private var detailsLoaded = false
    /** Original → maskinoversatt tekst (tom hvis telefonen er på norsk). */
    private val translations = HashMap<String, String>()
    private var showOriginal = false

    companion object {
        private const val ARG_FORECASTS = "forecasts"

        fun newInstance(forecasts: ArrayList<AvalancheReport>, @Suppress("UNUSED_PARAMETER") regionId: String = "") =
            ForecastFragment().apply { arguments = Bundle().apply { putSerializable(ARG_FORECASTS, forecasts) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("UNCHECKED_CAST", "DEPRECATION")
        forecasts = (arguments?.getSerializable(ARG_FORECASTS) as? ArrayList<AvalancheReport>).orEmpty()
        selected = savedInstanceState?.getInt("selected") ?: todayIndex(forecasts)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); outState.putInt("selected", selected)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_forecast, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (forecasts.isEmpty()) {
            view.findViewById<View>(R.id.content).visibility = View.GONE
            view.findViewById<View>(R.id.empty).visibility = View.VISIBLE
            return
        }
        view.findViewById<View>(R.id.open_varsom_button).setOnClickListener {
            val r = forecasts.getOrNull(selected) ?: return@setOnClickListener
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(varsomUrl(r))))
        }
        buildDaySelector(view)
        showDay(selected)
        loadDetails()
        view.findViewById<View>(R.id.translate_button).setOnClickListener { onTranslateButton() }
    }

    private fun buildDaySelector(root: View) {
        val row = root.findViewById<LinearLayout>(R.id.day_selector_container)
        row.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())
        forecasts.forEachIndexed { index, r ->
            val card = inflater.inflate(R.layout.item_day, row, false) as MaterialCardView
            val level = Danger.level(r.DangerLevel)
            val ctx = requireContext()
            card.findViewById<TextView>(R.id.day_label).text =
                relativeDay(r.ValidFrom, getString(R.string.today), getString(R.string.tomorrow))
            card.findViewById<TextView>(R.id.day_date).text = parseAndFormatDate(r.ValidFrom)
            val num = card.findViewById<TextView>(R.id.day_level)
            num.text = Danger.label(level)
            num.setTextColor(Danger.onColor(ctx, level))
            num.backgroundTintList = ColorStateList.valueOf(Danger.color(ctx, level))
            card.isChecked = index == selected
            card.contentDescription = "${card.findViewById<TextView>(R.id.day_label).text}: ${Danger.name(ctx, level)}"
            card.setOnClickListener {
                selected = index
                for (k in 0 until row.childCount) (row.getChildAt(k) as MaterialCardView).isChecked = k == index
                showDay(index)
            }
            row.addView(card)
        }
    }

    private fun showDay(index: Int) {
        val view = view ?: return
        val r = forecasts.getOrNull(index) ?: return
        val ctx = requireContext()
        val level = Danger.level(r.DangerLevel)
        val fg = Danger.onColor(ctx, level)
        view.findViewById<MaterialCardView>(R.id.preview_card).setCardBackgroundColor(Danger.color(ctx, level))
        view.findViewById<ImageView>(R.id.preview_risk_image).setImageResource(Danger.icon(level))
        view.findViewById<DangerScaleView>(R.id.preview_scale).level = level
        view.findViewById<TextView>(R.id.preview_risk_number).apply { text = Danger.label(level); setTextColor(fg) }
        view.findViewById<TextView>(R.id.preview_level_name).apply {
            text = if (level == 0) getString(R.string.not_published) else Danger.name(ctx, level); setTextColor(fg)
        }
        view.findViewById<TextView>(R.id.preview_area_name).apply { text = r.RegionName; setTextColor(fg) }
        view.findViewById<TextView>(R.id.preview_date).apply { text = parseDateString(r.ValidFrom); setTextColor(fg) }
        val published = publishClock(r.PublishTime)
        view.findViewById<TextView>(R.id.preview_day).apply {
            text = if (published.isNotEmpty()) getString(R.string.widget_published, published) else ""
            setTextColor(fg)
        }
        val detail = details.firstOrNull { it.validFrom.take(10) == r.ValidFrom.take(10) }
        if (detail != null) displayDetailedInfo(detail)
        else if (detailsLoaded) showSimple(r)
    }

    /** Henter detaljert varsel (skredproblemer, vær osv.) for samme område og datoer. */
    private fun loadDetails() {
        val source = WidgetSource.load(requireContext())
        val first = forecasts.first()
        val base = WidgetConstants.API_BASE_URL
        val range = "${apiLanguage()}/${apiDate(-1)}/${apiDate(2)}"
        // Regionen fra selve varselet: tidligere ble Tromsø brukt når widgeten fulgte posisjon
        val regionId = first.RegionId?.toString() ?: source.regionId
        val url = if (regionId != null) "$base/AvalancheWarningByRegion/Detail/$regionId/$range"
        else source.coordinates?.let { "$base/AvalancheWarningByCoordinates/Detail/${it.first}/${it.second}/$range" }
        if (url == null) { detailsLoaded = true; showDay(selected); return }
        viewLifecycleOwner.lifecycleScope.launch {
            details = runCatching {
                withContext(Dispatchers.IO) {
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 10_000; conn.readTimeout = 20_000
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    Gson().fromJson(body, Array<DetailedAvalancheReport>::class.java).toList()
                }
            }.getOrDefault(emptyList())
            detailsLoaded = true
            showDay(selected)
            prepareTranslation()
        }
    }

    // ---------- Maskinoversettelse ----------

    private fun tx(text: String): String = if (showOriginal) text else translations[text] ?: text

    /** Alle tekster i varselet som kan oversettes. */
    private fun translatableTexts(): List<String> = buildList {
        forecasts.forEach { add(it.MainText) }
        details.forEach { d ->
            listOfNotNull(d.mainText, d.avalancheDanger, d.snowSurface, d.currentWeakLayers,
                d.latestAvalancheActivity, d.latestObservations, d.mountainWeather?.let { buildWeatherText(it) }).forEach(::add)
            d.avalancheProblems.orEmpty().forEach { p ->
                listOfNotNull(p.typeName, p.summaryText?.trim()?.replace(Regex("\\s{2,}"), " "), p.causeName, p.triggerName, p.sizeName, p.extName, p.propagationName).forEach(::add)
            }
        }
    }.filter { it.isNotBlank() }.distinct()

    private enum class TState { HIDDEN, OFFER, WORKING, DONE, FAILED }

    private fun setTranslateState(state: TState) {
        val view = view ?: return
        val bar = view.findViewById<View>(R.id.translate_bar)
        val text = view.findViewById<TextView>(R.id.translate_text)
        val button = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.translate_button)
        val progress = view.findViewById<View>(R.id.translate_progress)
        val lang = ForecastTranslator.targetDisplayName()
        bar.visibility = if (state == TState.HIDDEN) View.GONE else View.VISIBLE
        progress.visibility = if (state == TState.WORKING) View.VISIBLE else View.GONE
        button.visibility = if (state == TState.WORKING) View.GONE else View.VISIBLE
        when (state) {
            TState.OFFER -> { text.text = getString(R.string.translate_offer, lang); button.setText(R.string.translate_download) }
            TState.WORKING -> text.setText(R.string.translate_working)
            TState.DONE -> {
                text.text = getString(R.string.translate_done, lang)
                button.setText(if (showOriginal) R.string.translate_show_translation else R.string.translate_show_original)
            }
            TState.FAILED -> { text.setText(R.string.translate_failed); button.setText(R.string.retry) }
            TState.HIDDEN -> Unit
        }
        bar.tag = state
    }

    /** Oversett automatisk hvis språkmodellene allerede finnes, ellers tilby nedlasting. */
    private fun prepareTranslation() {
        if (ForecastTranslator.target() == null) { setTranslateState(TState.HIDDEN); return }
        viewLifecycleOwner.lifecycleScope.launch {
            if (ForecastTranslator.isReady()) runTranslation() else setTranslateState(TState.OFFER)
        }
    }

    private fun onTranslateButton() {
        when (view?.findViewById<View>(R.id.translate_bar)?.tag) {
            TState.DONE -> { showOriginal = !showOriginal; setTranslateState(TState.DONE); showDay(selected) }
            else -> viewLifecycleOwner.lifecycleScope.launch {
                setTranslateState(TState.WORKING)
                if (ForecastTranslator.download()) runTranslation() else setTranslateState(TState.FAILED)
            }
        }
    }

    private suspend fun runTranslation() {
        setTranslateState(TState.WORKING)
        val ctx = context ?: return
        for (t in translatableTexts()) {
            ForecastTranslator.translate(ctx, t)?.let { translations[t] = it }
        }
        if (translations.isEmpty()) { setTranslateState(TState.HIDDEN); return }
        setTranslateState(TState.DONE)
        showDay(selected)
        WidgetRefreshWorker.refreshNow(ctx) // widgeten viser oversatt hovedtekst
    }

    private fun containers(view: View) = listOf(
        R.id.oppsummering_container, R.id.skredfare_container, R.id.skredproblemer_container,
        R.id.snow_weather_container, R.id.advice_container, R.id.observations_container,
    ).map { view.findViewById<LinearLayout>(it) }

    /** Uten detaljer (f.eks. uten nett): vis hovedteksten fra widgetens varsel. */
    private fun showSimple(r: AvalancheReport) {
        val view = view ?: return
        containers(view).forEach { it.removeAllViews() }
        view.findViewById<View>(R.id.details_loading).visibility = View.GONE
        addSectionCard(view.findViewById(R.id.oppsummering_container), null, tx(r.MainText).ifBlank { "–" })
        setSectionVisible(view, R.id.oppsummering_container, true)
        listOf(R.id.skredfare_container, R.id.skredproblemer_container, R.id.snow_weather_container,
            R.id.advice_container, R.id.observations_container).forEach { setSectionVisible(view, it, false) }
    }

    private fun setSectionVisible(view: View, containerId: Int, visible: Boolean) {
        // Hver seksjon ligger i en egen ramme sammen med overskriften sin
        (view.findViewById<View>(containerId).parent as View).visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun displayDetailedInfo(d: DetailedAvalancheReport) {
        val view = view ?: return
        view.findViewById<View>(R.id.details_loading).visibility = View.GONE
        containers(view).forEach { it.removeAllViews() }
        val summary = view.findViewById<LinearLayout>(R.id.oppsummering_container)
        val danger = view.findViewById<LinearLayout>(R.id.skredfare_container)
        val problems = view.findViewById<LinearLayout>(R.id.skredproblemer_container)
        val snow = view.findViewById<LinearLayout>(R.id.snow_weather_container)
        val activity = view.findViewById<LinearLayout>(R.id.advice_container)
        val obs = view.findViewById<LinearLayout>(R.id.observations_container)

        d.mainText?.takeIf { it.isNotBlank() }?.let { addSectionCard(summary, null, tx(it)) }
        d.avalancheDanger?.takeIf { it.isNotBlank() }?.let { addSectionCard(danger, null, tx(it)) }
        d.avalancheProblems.orEmpty().forEach { addProblemCard(problems, it) }
        d.snowSurface?.takeIf { it.isNotBlank() }?.let { addSectionCard(snow, getString(R.string.snow_surface), tx(it)) }
        d.currentWeakLayers?.takeIf { it.isNotBlank() }?.let { addSectionCard(snow, getString(R.string.weak_layers), tx(it)) }
        d.mountainWeather?.let { buildWeatherText(it) }?.takeIf { it.isNotBlank() }
            ?.let { addSectionCard(snow, getString(R.string.mountain_weather), tx(it)) }
        d.latestAvalancheActivity?.takeIf { it.isNotBlank() }?.let { addSectionCard(activity, null, tx(it)) }
        d.latestObservations?.takeIf { it.isNotBlank() }?.let { addSectionCard(obs, null, tx(it)) }
        // Skjul tomme seksjoner i stedet for å vise «ingen data»-kort
        listOf(summary, danger, problems, snow, activity, obs).forEach { setSectionVisible(view, it.id, it.childCount > 0) }
    }

    private fun addSectionCard(container: LinearLayout, title: String?, content: String) {
        val card = LayoutInflater.from(requireContext()).inflate(R.layout.view_info_card, container, false)
        card.findViewById<TextView>(R.id.card_title).apply {
            text = title.orEmpty(); visibility = if (title == null) View.GONE else View.VISIBLE
        }
        card.findViewById<TextView>(R.id.card_content).text = content
        container.addView(card)
    }

    private fun addProblemCard(container: LinearLayout, problem: AvalancheProblem) {
        val card = LayoutInflater.from(requireContext()).inflate(R.layout.view_problem, container, false)
        card.findViewById<TextView>(R.id.problem_title).text = tx(problem.typeName ?: getString(R.string.skredproblemer))
        problem.dangerLevel?.let { card.findViewById<View>(R.id.problem_stripe).setBackgroundColor(Danger.color(requireContext(), it)) }
        card.findViewById<TextView>(R.id.problem_summary).apply {
            val t = problem.summaryText?.trim()?.replace(Regex("\\s{2,}"), " ")
            if (t.isNullOrBlank()) visibility = View.GONE else text = tx(t)
        }
        card.findViewById<TextView>(R.id.problem_cause).apply {
            if (problem.causeName.isNullOrBlank()) visibility = View.GONE else text = tx(problem.causeName)
        }
        val rows = buildList {
            problem.triggerName?.let { add(getString(R.string.p_trigger) to it) }
            problem.sizeName?.let { add(getString(R.string.p_size) to it) }
            problem.extName?.let { add(getString(R.string.p_extent) to it) }
            problem.propagationName?.let { add(getString(R.string.p_propagation) to it) }
            expositions(problem.validExpositions)?.let { add(getString(R.string.p_aspects) to it) }
        }
        card.findViewById<ImageView>(R.id.problem_icon).setImageResource(ProblemIcons.forType(problem.typeId, problem.typeName))
        val rose = card.findViewById<ExpositionRoseView>(R.id.problem_rose)
        val code = problem.validExpositions.orEmpty()
        if (code.length >= 8) {
            rose.code = code
            rose.contentDescription = getString(R.string.p_aspects) + ": " + expositions(code).orEmpty()
        } else rose.visibility = View.GONE
        val heightText = heights(problem)
        val fill = problem.exposedHeightFill ?: 0
        if (heightText != null && fill in 1..4) {
            card.findViewById<HeightView>(R.id.problem_height).fill = fill
            card.findViewById<TextView>(R.id.problem_height_text).text = heightText
        } else {
            card.findViewById<View>(R.id.problem_height_box).visibility = View.GONE
            heightText?.let { /* vis som tekst hvis grafikken ikke kan tegnes */ }
        }
        card.findViewById<TextView>(R.id.problem_description).text =
            rows.joinToString("\n") { (k, v) -> "$k: ${tx(v)}" }.ifEmpty { "–" }
        container.addView(card)
    }

    /** «00011100» (N, NØ, Ø, SØ, S, SV, V, NV) → «SØ, S, SV». Før ble rå sifre vist. */
    private fun expositions(code: String?): String? {
        if (code.isNullOrBlank() || code.length < 8) return code?.takeIf { it.isNotBlank() }
        val names = resources.getStringArray(R.array.aspects)
        return code.take(8).mapIndexedNotNull { i, c -> if (c == '1') names[i] else null }
            .joinToString(", ").ifEmpty { null }
    }

    /** «↑ 500 m», «↓ 500 m», «500–1000 m» ut fra hvilken del av fjellet som er utsatt. */
    private fun heights(p: AvalancheProblem): String? {
        val h1 = p.exposedHeight1?.takeIf { it >= 0 } ?: return null
        val h2 = p.exposedHeight2?.takeIf { it > 0 && it != h1 }
        return when (p.exposedHeightFill) {
            1 -> "↑ $h1 m"
            2 -> "↓ $h1 m"
            3 -> if (h2 != null) "${minOf(h1, h2)}–${maxOf(h1, h2)} m" else "$h1 m"
            4 -> if (h2 != null) "↓ ${minOf(h1, h2)} m · ↑ ${maxOf(h1, h2)} m" else "$h1 m"
            else -> if (h2 != null) "$h1–$h2 m" else "$h1 m"
        }
    }

    private fun buildWeatherText(weather: MountainWeather): String {
        return buildString {
            weather.comment?.let {
                append("💬 ")
                append(it)
                append("\n\n")
            }

            weather.measurementTexts?.sortedBy { it.sortOrder }?.forEach { measurement ->
                measurement.text?.let {
                    append("• ")
                    append(it)
                    append("\n")
                }
            }

            if (weather.measurementTexts?.isNotEmpty() == true) {
                append("\n")
            }

            weather.measurementTypes?.sortedBy { it.sortOrder }?.forEach { measurementType ->
                when (measurementType.name) {
                    "Rainfall" -> {
                        append("🌧️ ${getString(R.string.w_rain)}\n")
                        measurementType.subTypes?.forEach { subType ->
                            when (subType.name) {
                                "Average" -> append(getString(R.string.w_avg_fmt, subType.value) + "\n")
                                "Most exposed area" -> append(getString(R.string.w_exposed_fmt, subType.value) + "\n")
                            }
                        }
                        append("\n")
                    }
                    "Wind" -> {
                        append("🌬️ ${getString(R.string.w_wind)}\n")
                        var direction = ""
                        var speed = ""
                        measurementType.subTypes?.forEach { subType ->
                            when (subType.name) {
                                "Direction" -> direction = subType.value ?: ""
                                "Speed" -> speed = subType.value ?: ""
                            }
                        }
                        if (speed.isNotEmpty()) append(getString(R.string.w_speed_fmt, speed) + "\n")
                        if (direction.isNotEmpty()) append(getString(R.string.w_dir_fmt, direction) + "\n")
                        append("\n")
                    }
                    "Temperature" -> {
                        append("🌡️ ${getString(R.string.w_temp)}\n")
                        var min = ""
                        var max = ""
                        var elevation = ""
                        measurementType.subTypes?.forEach { subType ->
                            when (subType.name) {
                                "Min" -> min = subType.value ?: ""
                                "Max" -> max = subType.value ?: ""
                                "masl" -> elevation = subType.value ?: ""
                            }
                        }
                        if (min.isNotEmpty() && max.isNotEmpty()) {
                            append(getString(R.string.w_temp_fmt, min, max))
                            if (elevation.isNotEmpty()) {
                                append(" " + getString(R.string.w_at_fmt, elevation))
                            }
                            append("\n")
                        }
                        append("\n")
                    }
                    "Freezing Level" -> {
                        append("❄️ ${getString(R.string.w_freezing)}\n")
                        var elevation = ""
                        var timeEnd = ""
                        measurementType.subTypes?.forEach { subType ->
                            when (subType.name) {
                                "masl" -> elevation = subType.value ?: ""
                                "Timeperiode end" -> timeEnd = subType.value ?: ""
                            }
                        }
                        if (elevation.isNotEmpty()) {
                            append(getString(R.string.w_masl_fmt, elevation))
                            if (timeEnd.isNotEmpty()) {
                                append(" " + getString(R.string.w_until_fmt, timeEnd))
                            }
                            append("\n")
                        }
                        append("\n")
                    }
                    "Rain/Snow Line Altitude" -> {
                        append("🌨️ ${getString(R.string.w_snowline)}\n")
                        var elevation = ""
                        var timeStart = ""
                        var timeEnd = ""
                        measurementType.subTypes?.forEach { subType ->
                            when (subType.name) {
                                "masl" -> elevation = subType.value ?: ""
                                "Timeperiode start" -> timeStart = subType.value ?: ""
                                "Timeperiode end" -> timeEnd = subType.value ?: ""
                            }
                        }
                        if (elevation.isNotEmpty()) {
                            append(getString(R.string.w_masl_fmt, elevation))
                            if (timeStart.isNotEmpty() && timeEnd.isNotEmpty()) {
                                append(" " + getString(R.string.w_period_fmt, timeStart, timeEnd))
                            } else if (timeEnd.isNotEmpty()) {
                                append(" " + getString(R.string.w_until_fmt, timeEnd))
                            }
                            append("\n")
                        }
                        append("\n")
                    }
                }
            }

            weather.cloudCover?.let {
                append("☁️ ${getString(R.string.w_cloud)}: ")
                append(it)
                append("\n")
            }
        }.trim()
    }
}
