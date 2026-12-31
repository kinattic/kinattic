package app.fittrack.ui

import java.util.Locale

/**
 * Which of the phone's speech languages to listen in. Phones know a few regions per language
 * (es-US and es-ES, but not es-CO or es-419), so the app's own language seldom matches exactly.
 */
object VoiceLanguage {
    sealed interface Pick {
        /** On the phone, ready to use. */
        data class Ready(val tag: String) : Pick
        /** Known to the phone, but its language pack has to be downloaded first. */
        data class Download(val tag: String) : Pick
        /** Being downloaded by Android already. */
        data class Pending(val tag: String) : Pick
        data object Unsupported : Pick
        /** The phone said nothing useful: just try. */
        data object Unknown : Pick
    }

    /** The region to try first when the wanted one is missing, closest first. */
    private val preferred = mapOf(
        "es" to listOf("es-US", "es-MX", "es-419", "es-ES"),
        "en" to listOf("en-US", "en-GB"),
        "de" to listOf("de-DE"),
        "pt" to listOf("pt-BR"),
        "fr" to listOf("fr-FR"),
    )

    /** A tag most recognizers know, for phones that can't list their languages. */
    fun common(wanted: Locale): String = preferred[wanted.language]?.first() ?: wanted.toLanguageTag()

    fun pick(wanted: Locale, installed: List<String>, pending: List<String>, supported: List<String>): Pick {
        if (installed.isEmpty() && pending.isEmpty() && supported.isEmpty()) return Pick.Unknown
        best(wanted, installed)?.let { return Pick.Ready(it) }
        best(wanted, pending)?.let { return Pick.Pending(it) }
        best(wanted, supported)?.let { return Pick.Download(it) }
        return Pick.Unsupported
    }

    private fun best(wanted: Locale, tags: List<String>): String? {
        val same = tags.filter { locale(it).language == wanted.language }
        val order = listOf(wanted.toLanguageTag()) + preferred[wanted.language].orEmpty()
        return order.firstNotNullOfOrNull { o -> same.firstOrNull { locale(it).toLanguageTag().equals(o, ignoreCase = true) } } ?: same.firstOrNull()
    }

    private fun locale(tag: String) = Locale.forLanguageTag(tag.replace('_', '-'))
}

/** [text] with newly spoken [words] after it. */
fun addSpoken(text: String, words: String): String {
    val w = words.trim()
    return when {
        w.isEmpty() -> text
        text.isBlank() -> w
        text.last().isWhitespace() -> text + w
        else -> "$text $w"
    }
}
