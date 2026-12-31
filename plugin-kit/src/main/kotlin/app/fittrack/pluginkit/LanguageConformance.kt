package app.fittrack.pluginkit

import app.fittrack.content.ContentException
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.LanguagePack
import app.fittrack.content.Sections
import app.fittrack.content.str
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import java.util.Locale

/** A language pack is any pack with a `languages` section. */
val ContentPack.isLanguagePack: Boolean get() = !content[Sections.LANGUAGES].isNullOrEmpty()

/**
 * The rules a language pack has to keep. Like [PluginConformance] they run in the app before a
 * file is installed and from `./gradlew :plugin-kit:checkPlugin`. docs/content-packs.md lists them.
 * How much of the app a pack covers is advice, not a rule: phrases it leaves out show in the
 * fallback language.
 */
object LanguageConformance {
    // The closing brace is escaped too: Android's regex engine (ICU) refuses a bare "}".
    private val placeholder = Regex("\\{\\d+\\}")

    /** Refuses a language pack that breaks a rule. Other files pass. */
    fun require(pack: ContentPack) {
        if (!pack.isLanguagePack) return
        val failed = check(pack).failed
        if (failed.isNotEmpty()) throw ContentException(tr("This language pack did not pass the checks, so it was not installed.") + "\n" + failed.joinToString("\n") { "• ${it.title}" })
    }

    fun check(pack: ContentPack): ConformanceReport {
        val checks = ArrayList<Check>()
        fun rule(id: String, title: String, body: MutableList<String>.() -> Unit) {
            val problems = ArrayList<String>()
            try { problems.body() } catch (e: Exception) { problems += e.message.orEmpty().ifBlank { e.javaClass.simpleName } }
            checks += Check(id, title, problems.distinct().take(5))
        }
        val items = pack.content[Sections.LANGUAGES].orEmpty()
        val tags = items.map { it.str("id", 100).orEmpty() }

        rule("identity", tr("It has its own id and says who made it")) {
            // A newer version of a language pack inside the app (Spanish, German) may update it.
            val shipped = ContentLibrary.catalog.packs.firstOrNull { it.id == pack.id }
            if (shipped != null && Sections.LANGUAGES !in shipped.contents) add("the id \"${pack.id}\" belongs to a pack inside the app")
            if (pack.author.isBlank()) add("\"author\" is missing")
            if (pack.description.isBlank()) add("\"description\" is missing")
        }
        rule("language-tag", tr("Each language has a valid language tag")) {
            tags.forEach { t ->
                when {
                    t.isEmpty() -> add("a language has no \"id\"; use a tag like \"fr\" or \"pt-BR\"")
                    !LanguagePack.tagPattern.matches(t) || Locale.forLanguageTag(t).language.isEmpty() -> add("\"$t\" is not a language tag; use one like \"fr\" or \"pt-BR\"")
                    t == I18n.Language.EN.tag -> add("\"en\" is the app's source language and cannot be replaced")
                }
            }
            tags.groupBy { it }.filter { it.value.size > 1 }.keys.forEach { add("\"$it\" is listed twice") }
        }
        rule("language-name", tr("Each language has a name")) {
            items.forEachIndexed { i, o ->
                val name = o.str("name", 1000)
                if (name == null) add("\"${tags[i]}\" has no \"name\" (its name in the language itself, e.g. \"Français\")")
                else if (name.length > 40) add("the name of \"${tags[i]}\" is longer than 40 characters")
            }
        }
        rule("language-phrases", tr("Each language has translated phrases")) {
            tags.filter { it.isNotEmpty() }.forEach { t ->
                val strings = pack.translations[t]
                if (strings == null) add("\"translations\" has no \"$t\" entry with the phrases")
                else if (strings.values.none { it.isNotBlank() }) add("\"$t\" has no translated phrases yet")
            }
        }
        rule("placeholders", tr("Translations keep every {0} placeholder")) {
            tags.forEach { t ->
                pack.translations[t].orEmpty().forEach { (en, text) ->
                    if (text.isNotBlank() && placeholder.findAll(en).map { it.value }.toSortedSet() != placeholder.findAll(text).map { it.value }.toSortedSet())
                        add("\"$t\": \"$en\" -> \"$text\" changes the {0} placeholders")
                }
            }
        }

        rule("language-docs", tr("Its documents have plain names and text")) {
            items.forEachIndexed { i, o ->
                val docs = o["docs"] ?: return@forEachIndexed
                val obj = docs as? kotlinx.serialization.json.JsonObject ?: run { add("\"docs\" of \"${tags[i]}\" must be an object of file name to Markdown"); return@forEachIndexed }
                obj.forEach { (name, text) ->
                    if (!LanguagePack.docName.matches(name)) add("\"$name\" is not a document name; use the English file's name, e.g. \"user-guide.md\"")
                    if ((text as? kotlinx.serialization.json.JsonPrimitive)?.isString != true || text.content.isBlank()) add("\"$name\" of \"${tags[i]}\" has no text")
                }
            }
        }

        val advice = ArrayList<String>()
        val appPhrases = LanguagePack.appPhrases
        if (appPhrases.isNotEmpty()) tags.filter { it.isNotEmpty() }.forEach { t ->
            val strings = pack.translations[t].orEmpty().filterValues { it.isNotBlank() }
            val covered = appPhrases.count { it in strings }
            val pct = covered * 100 / appPhrases.size
            advice += tr("{0} covers {1} of {2} app phrases ({3} %). The rest shows in {4}.", t, covered, appPhrases.size, pct, fallbackName(t))
            val docs = items.firstOrNull { it.str("id") == t }?.get("docs") as? kotlinx.serialization.json.JsonObject
            advice += if (docs.isNullOrEmpty()) tr("No user guide in this language: the guide shows in {0}.", fallbackName(t))
                else tr("Includes the user guide in this language: {0}", docs.keys.joinToString())
        }
        return ConformanceReport(checks, advice)
    }

    /** The language shown for phrases a pack for [tag] leaves out. */
    fun fallbackName(tag: String): String {
        val lang = Locale.forLanguageTag(tag).language
        val other = ContentLibrary.state.value.packs.filter { it.enabled }.flatMap { LanguagePack.section.read(it) }
            .filter { it.tag != tag && it.locale.language == lang }.minByOrNull { it.tag.length }
        return other?.name ?: "English"
    }

    /** Share of app phrases the first language of [pack] translates, 0..100. */
    fun coverage(pack: ContentPack): Int {
        val t = pack.content[Sections.LANGUAGES]?.firstOrNull()?.str("id") ?: return 0
        val strings = pack.translations[t].orEmpty().filterValues { it.isNotBlank() }
        val keys = LanguagePack.appPhrases
        return if (keys.isEmpty()) 0 else keys.count { it in strings } * 100 / keys.size
    }
}
