package app.fittrack.plugin

import java.util.Locale

/**
 * App-wide translations, shared by the app, the :ui module and every plugin (core and Android).
 *
 * Source text is the English string itself: wrap user-visible text in [tr], with `{0}`, `{1}`…
 * for values, e.g. `tr("{0} sets", n)`. English is built in; every other language, Spanish and
 * German included, comes from a **language pack** (content/packs/language-*.json, or a
 * `.fittrack` file the user installs; docs/content-packs.md, "languages"). The app hands the
 * packs that are on to [register] at startup. Text a pack has no phrase for is shown as is, so
 * user data (foods and exercises the user named) passes through untouched. `I18nCatalogTest` in
 * :app fails when a literal passed to [tr] is missing from the bundled Spanish or German pack.
 *
 * Changing the language restarts the app (see AppLanguage), so values computed once with [tr]
 * (enum labels, built-in catalogs) are safe.
 */
object I18n {
    /** Languages the app knows by name. Only English is built in; ES and DE are the bundled packs. */
    enum class Language(val tag: String, val nativeName: String, val englishName: String) {
        SYSTEM("", "System", ""),
        EN("en", "English", "English"),
        ES("es-419", "Español (Latinoamérica)", "Latin American Spanish"),
        DE("de", "Deutsch", "German");

        companion object {
            fun fromTag(tag: String?): Language = entries.firstOrNull { it.tag == tag && it != SYSTEM } ?: SYSTEM
        }
    }

    /**
     * A language from a language pack. [strings] maps English source text to the translation.
     * Phrases it leaves out come from another installed pack of the same main language (es-ES
     * falls back to es-419), else stay English.
     */
    class Installed(val tag: String, val name: String, val englishName: String, val locale: Locale, val strings: Map<String, String>)

    /** A language the picker can offer: [tag] "" is the phone's language. */
    data class Choice(val tag: String, val name: String)

    /** The phone's own locale, captured before the app overrides the default. */
    private val systemLocale: Locale = Locale.getDefault()

    @Volatile private var installed: Map<String, Installed> = emptyMap()

    /** The tag the user picked in settings ("" follows the phone). */
    @Volatile var chosenTag: String = ""
        private set

    /** The tag of the language actually shown: "en" or the tag of an installed pack. */
    @Volatile var activeTag: String = resolve("")
        private set

    @Volatile private var overrides: Map<String, String> = emptyMap()
    @Volatile private var fallback: Map<String, String> = emptyMap()

    /** Locale for dates, numbers and text-to-speech in the active language. */
    val locale: Locale
        get() {
            // The phone's own region when it speaks the same language (fr on a fr-CA phone).
            installed[activeTag]?.let { return if (systemLocale.language == it.locale.language) systemLocale else it.locale }
            return if (systemLocale.language == "en") systemLocale else Locale.US
        }

    /** Every language the app can show now: English plus the installed packs, by name. */
    val choices: List<Choice>
        get() = listOf(Choice(Language.EN.tag, Language.EN.nativeName)) +
            installed.values.map { Choice(it.tag, it.name) }.sortedBy { it.name.lowercase(locale) }

    /** The name an AI model understands for the active language, or null for English. */
    fun replyLanguage(): String? = installed[activeTag]?.let { it.englishName.ifBlank { it.locale.getDisplayName(Locale.ENGLISH) } }

    /** Applies a choice by name (used by tests and tools). */
    fun use(language: Language) = choose(language.tag)

    /** Applies the user's choice by tag; the app persists it and restarts. */
    fun choose(tag: String) {
        chosenTag = tag
        refresh()
    }

    /** Makes the languages of the packs that are on available. Call at startup, before any text is built. */
    fun register(languages: List<Installed>) {
        installed = languages.associateBy { it.tag }
        refresh()
    }

    private fun refresh() {
        activeTag = resolve(chosenTag)
        overrides = installed[activeTag]?.strings.orEmpty()
        fallback = installed.values.firstOrNull { it.tag != activeTag && it.locale.language == installed[activeTag]?.locale?.language }?.strings.orEmpty()
        Locale.setDefault(locale)
    }

    private fun resolve(tag: String): String = when {
        tag == Language.EN.tag || (tag.isNotEmpty() && tag in installed) -> tag
        else -> phoneLanguage()
    }

    /** The language that fits the phone best: an exact installed match, English, then one of the same main language. */
    private fun phoneLanguage(): String {
        val full = systemLocale.toLanguageTag()
        installed.keys.firstOrNull { it.equals(full, ignoreCase = true) }?.let { return it }
        if (systemLocale.language == "en") return Language.EN.tag
        val same = installed.values.filter { it.locale.language == systemLocale.language }
        // es-419 before es-ES on a phone set to Spanish (Mexico): the shortest tag is the general one.
        same.minByOrNull { it.tag.length }?.let { return it.tag }
        return Language.EN.tag
    }

    /** [text] in the active language: its pack's phrase, then a pack of the same main language, else as written. */
    fun translate(text: String): String = overrides[text]?.takeIf { it.isNotEmpty() } ?: fallback[text]?.takeIf { it.isNotEmpty() } ?: text

    /** [text] in one installed language, without fallback (for tests). */
    fun translate(text: String, language: Language): String = installed[language.tag]?.strings?.get(text)?.takeIf { it.isNotEmpty() } ?: text
}

/**
 * Translates English UI text into the active language and fills `{0}`, `{1}`… with [args].
 * Numbers in args are inserted as given, so format them first.
 */
fun tr(text: String, vararg args: Any?): String {
    var out = I18n.translate(text)
    args.forEachIndexed { i, a -> out = out.replace("{$i}", a.toString()) }
    return out
}

/**
 * Translates a title stored in saved data (e.g. "Indoor ride" or "Indoor ride: Sweet spot") when it
 * was written by the app in English; anything the user typed passes through unchanged.
 */
fun trData(text: String): String {
    val whole = I18n.translate(text)
    if (whole != text) return whole
    val cut = text.indexOf(": ")
    if (cut <= 0) return text
    val prefix = text.substring(0, cut)
    val translated = I18n.translate("$prefix: {0}")
    return if (translated != "$prefix: {0}") translated.replace("{0}", text.substring(cut + 2)) else text
}
