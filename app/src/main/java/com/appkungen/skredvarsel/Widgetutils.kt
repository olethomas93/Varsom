package com.appkungen.skredvarsel

import com.appkungen.skredvarsel.models.AvalancheReport
import com.google.gson.Gson
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Hjelpefunksjoner for datoer og språk i varslene. */

private val API_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

/** 1 = norsk, 2 = engelsk (NVE-API). Norsk for nb, nn og no. */
fun apiLanguage(): Int = if (Locale.getDefault().language in setOf("nb", "nn", "no")) 1 else 2

fun apiDate(offsetDays: Long): String = LocalDate.now().plusDays(offsetDays).format(API_DATE)

fun getYesterdayAndDayAfterTomorrow(): Pair<String, String> = apiDate(-1) to apiDate(2)

fun reportDate(validFrom: String): LocalDate? =
    runCatching { LocalDate.parse(validFrom.take(10)) }.getOrNull()

/** Indeksen til dagens varsel (etter dato, ikke posisjon i lista). */
fun todayIndex(list: List<AvalancheReport>): Int {
    val today = LocalDate.now()
    val i = list.indexOfFirst { reportDate(it.ValidFrom) == today }
    return when {
        i >= 0 -> i
        list.size >= 2 -> 1
        else -> 0
    }
}

/** «I dag», «I morgen» eller ukedag («Onsdag»). */
fun relativeDay(validFrom: String, today: String, tomorrow: String): String {
    val d = reportDate(validFrom) ?: return ""
    val now = LocalDate.now()
    return when (d) {
        now -> today
        now.plusDays(1) -> tomorrow
        else -> d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).replaceFirstChar { it.titlecase() }
    }
}

/** Kort ukedag: «man.», «tir.» … */
fun shortDay(validFrom: String): String =
    reportDate(validFrom)?.dayOfWeek?.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        ?.replaceFirstChar { it.titlecase() } ?: ""

fun parseDayName(dateString: String): String =
    reportDate(dateString)?.dayOfWeek?.getDisplayName(TextStyle.FULL, Locale.getDefault())
        ?.replaceFirstChar { it.titlecase() } ?: ""

/** «mandag 21. desember» (norsk) / «Monday 21 December». */
fun parseDateString(dateString: String): String {
    val d = reportDate(dateString) ?: return ""
    val pattern = if (apiLanguage() == 1) "EEEE d. MMMM" else "EEEE d MMMM"
    return d.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())).replaceFirstChar { it.titlecase() }
}

/** «21.12». */
fun parseAndFormatDate(dateString: String): String =
    reportDate(dateString)?.format(DateTimeFormatter.ofPattern("d.M")) ?: ""

/** Klokkeslett fra PublishTime («16:31»). */
fun publishClock(publishTime: String?): String =
    runCatching { LocalDateTime.parse(publishTime!!.take(19)).format(DateTimeFormatter.ofPattern("HH:mm")) }
        .getOrDefault("")

/** Lenke til varselet på varsom.no. */
fun varsomUrl(report: AvalancheReport): String {
    val name = android.net.Uri.encode(report.RegionName)
    return "https://www.varsom.no/snoskred/varsling/varsel/$name/${report.ValidFrom.take(10)}"
}

fun parseJsonToArrayList(jsonString: String): ArrayList<AvalancheReport> {
    val array = Gson().fromJson(jsonString, Array<AvalancheReport>::class.java) ?: emptyArray()
    return ArrayList(array.toList())
}
