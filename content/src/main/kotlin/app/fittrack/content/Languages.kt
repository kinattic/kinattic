package app.fittrack.content

import app.fittrack.plugin.I18n
import java.util.Locale

/**
 * A language from a language pack: one item of a pack's `languages` section, its phrases taken
 * from the pack's `translations` under the same tag. See docs/content-packs.md, "Languages".
 *
 * ```json
 * "content": { "languages": [ { "id": "fr", "name": "Français", "englishName": "French" } ] },
 * "translations": { "fr": { "Settings": "Réglages", "{0} sets": "{0} séries" } }
 * ```
 */
data class LanguagePack(
    /** BCP 47 tag, also the key in `translations`: "fr", "pt-BR", or "es-419" / "de" to correct a built-in language. */
    val tag: String,
    /** The name in the language itself, as the picker shows it. */
    val name: String,
    /** The English name, sent to AI models so they reply in this language. */
    val englishName: String,
    /** Locale for dates and numbers, when it differs from [tag]. */
    val locale: Locale,
    /** English phrase -> translation. Blank entries are skipped (shown in the fallback language). */
    val strings: Map<String, String>,
    val packId: String,
    /**
     * Documents in this language, by the file name of the English one they replace
     * ("user-guide.md", "quick-start.md"), as Markdown. Documents left out are shown in English.
     */
    val docs: Map<String, String> = emptyMap(),
) {
    fun toInstalled() = I18n.Installed(tag, name, englishName, locale, strings.filterValues { it.isNotBlank() })

    companion object {
        /** Document names a pack may replace: plain lower-case Markdown file names. */
        val docName = Regex("[a-z0-9][a-z0-9-]{0,59}\\.md")

        /** Well-formed language tags: "fr", "pt-BR", "es-419", "zh-Hant-TW". */
        val tagPattern = Regex("[a-z]{2,3}(-[A-Za-z0-9]{2,8}){0,3}")

        val section = ContentSection(Sections.LANGUAGES, LanguagePack::tag) { o, p -> decode(o, p.pack) }

        /** Reads one item; null when it is unusable (bad tag or no phrases). */
        fun decode(o: kotlinx.serialization.json.JsonObject, pack: ContentPack): LanguagePack? {
            val tag = o.str("id", 35)?.takeIf { tagPattern.matches(it) } ?: return null
            if (Locale.forLanguageTag(tag).language.isEmpty() || tag == I18n.Language.EN.tag) return null
            val strings = pack.translations[tag].orEmpty()
            if (strings.values.none { it.isNotBlank() }) return null
            val locale = o.str("locale", 35)?.takeIf { tagPattern.matches(it) }?.let(Locale::forLanguageTag) ?: Locale.forLanguageTag(tag)
            val name = o.str("name", 40) ?: locale.getDisplayName(locale)
            val english = o.str("englishName", 60) ?: locale.getDisplayName(Locale.ENGLISH)
            val docs = (o["docs"] as? kotlinx.serialization.json.JsonObject).orEmpty()
                .mapNotNull { (k, v) -> (v as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString && docName.matches(k) }?.content?.takeIf { it.isNotBlank() }?.let { k to it } }
                .toMap()
            return LanguagePack(tag, name, english, locale, strings, pack.id, docs)
        }

        /**
         * Every English phrase the app shows: the phrases of the language packs inside the app
         * (Spanish and German translate all of them, which I18nCatalogTest makes sure of).
         */
        val appPhrases: Set<String> by lazy {
            ContentLibrary.bundledPacks().filter { !it.content[Sections.LANGUAGES].isNullOrEmpty() }
                .flatMapTo(LinkedHashSet()) { p -> p.translations.values.flatMap { it.keys } }
        }

        /** The languages of the packs inside the app (Spanish, German), on or off; for tests and tools. */
        fun bundled(): List<I18n.Installed> = ContentLibrary.bundledPacks()
            .flatMap { p -> p.content[Sections.LANGUAGES].orEmpty().mapNotNull { decode(it, p) } }.map { it.toInstalled() }

        /**
         * [name] ("user-guide.md") in the app's language, with the tag of the language it is in:
         * from the active language's pack, else a pack of the same main language (es-ES uses
         * es-419), else null and the English document is shown.
         */
        fun doc(name: String): Pair<String, String>? {
            val packs = runCatching { section.items }.getOrDefault(emptyList())
            val active = packs.firstOrNull { it.tag == I18n.activeTag } ?: return null
            active.docs[name]?.let { return it to active.tag }
            return packs.filter { it.tag != active.tag && it.locale.language == active.locale.language }
                .sortedBy { it.tag.length }.firstNotNullOfOrNull { p -> p.docs[name]?.let { it to p.tag } }
        }

        /** Languages of every pack that is on, for [I18n.register] at startup. */
        fun installed(): List<I18n.Installed> = section.items.map { it.toInstalled() }
    }
}
