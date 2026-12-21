package com.appkungen.skredvarsel

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import java.util.Locale

/**
 * Maskinoversettelse av varseltekstene med Google ML Kit, direkte på telefonen.
 * NVE leverer bare norsk og engelsk, og flere felt i detaljvarselet finnes bare på norsk.
 * Teksten sendes ikke til noen server; språkmodellene (ca. 30 MB per språk) lastes ned én gang.
 */
object ForecastTranslator {
    private const val PREFS = "translations"
    private const val MAX_CACHE = 300

    /** Språket teksten skal oversettes til, eller null hvis telefonen er på norsk / språket ikke støttes. */
    fun target(): String? {
        val lang = Locale.getDefault().language.let { if (it == "nb" || it == "nn") "no" else it }
        if (lang == TranslateLanguage.NORWEGIAN) return null
        return TranslateLanguage.fromLanguageTag(lang)
    }

    fun targetDisplayName(): String =
        Locale.getDefault().getDisplayLanguage(Locale.getDefault())

    private fun modelsNeeded(): List<String> =
        listOfNotNull(TranslateLanguage.NORWEGIAN, TranslateLanguage.ENGLISH, target()).distinct()

    /** Er alle språkmodellene som trengs lastet ned? */
    suspend fun isReady(): Boolean {
        if (target() == null) return false
        return runCatching {
            val have = RemoteModelManager.getInstance()
                .getDownloadedModels(TranslateRemoteModel::class.java).await().map { it.language }.toSet()
            have.containsAll(modelsNeeded())
        }.getOrDefault(false)
    }

    /** Laster ned modellene (brukeren har bedt om det). */
    suspend fun download(): Boolean {
        val t = target() ?: return false
        return runCatching {
            val conditions = DownloadConditions.Builder().build()
            for (src in listOf(TranslateLanguage.NORWEGIAN, TranslateLanguage.ENGLISH).filter { it != t }) {
                val c = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(t).build())
                try { c.downloadModelIfNeeded(conditions).await() } finally { c.close() }
            }
            true
        }.getOrDefault(false)
    }

    /** Finner kildespråket (norsk eller engelsk); null hvis teksten allerede er på målspråket. */
    private suspend fun sourceOf(text: String, target: String): String? {
        val tag = runCatching {
            val id = LanguageIdentification.getClient()
            try { id.identifyLanguage(text).await() } finally { id.close() }
        }.getOrDefault("und")
        val src = when (tag) {
            "no", "nb", "nn", "da", "sv" -> TranslateLanguage.NORWEGIAN // skandinavisk gjenkjennes ofte om hverandre
            "en" -> TranslateLanguage.ENGLISH
            else -> return null
        }
        return src.takeIf { it != target }
    }

    /** Oversetter hvis modellene finnes; ellers null. Svar lagres for widgeten. */
    suspend fun translate(ctx: Context, text: String): String? {
        val t = target() ?: return null
        if (text.isBlank()) return null
        cached(ctx, text)?.let { return it }
        val src = sourceOf(text, t) ?: return null
        val client = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(t).build())
        return try {
            // Avsnitt for avsnitt, så linjeskift og oppsett beholdes
            val lines = mutableListOf<String>()
            for (line in text.split("\n")) lines += if (line.isBlank()) line else client.translate(line).await()
            val out = lines.joinToString("\n")
            store(ctx, text, out); out
        } catch (e: Exception) {
            null
        } finally {
            client.close()
        }
    }

    fun cached(ctx: Context, text: String): String? {
        val t = target() ?: return null
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(t, text), null)
    }

    private fun store(ctx: Context, text: String, translated: String) {
        val t = target() ?: return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val edit = prefs.edit()
        if (prefs.all.size > MAX_CACHE) edit.clear()
        edit.putString(key(t, text), translated).apply()
    }

    private fun key(target: String, text: String) = "$target:${text.length}:${text.hashCode()}"
}
