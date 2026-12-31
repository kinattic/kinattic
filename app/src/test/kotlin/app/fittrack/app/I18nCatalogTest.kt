package app.fittrack.app

import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import org.junit.After
import org.junit.Before
import app.fittrack.content.LanguagePack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Keeps the bundled language packs (content/packs/language-es-419.json and language-de.json)
 * complete: every literal passed to tr() anywhere in the app needs a Spanish and a German phrase.
 * Content packs carry their own translations, checked by ContentPacksTest in :content.
 */
class I18nCatalogTest {
    @Before fun languages() = I18n.register(LanguagePack.bundled())
    @After fun reset() { I18n.register(emptyList()); I18n.use(I18n.Language.EN) }

    private val phrases get() = LanguagePack.appPhrases

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }

    /** tr("...") first arguments in main sources, with Kotlin escapes resolved. */
    private fun literals(): Map<String, String> {
        val call = Regex("""(?<![A-Za-z0-9_.])tr\("((?:[^"\\]|\\.)*)"""")
        val out = LinkedHashMap<String, String>()
        root.walkTopDown()
            .onEnter { it.name != "build" && it.name != ".git" && it.name != "test" }
            .filter { it.extension == "kt" && "${File.separator}src${File.separator}main${File.separator}" in it.path }
            .forEach { f ->
                call.findAll(f.readText()).forEach { m -> out.putIfAbsent(unescape(m.groupValues[1]), f.name) }
            }
        return out
    }

    private fun unescape(s: String) = Regex("""\\(.)""").replace(s) { m ->
        when (val c = m.groupValues[1]) { "n" -> "\n"; "t" -> "\t"; else -> c }
    }

    @Test fun `every tr literal has a translation`() {
        val found = literals()
        assertTrue("scanner found too few strings: ${found.size}", found.size > 1000)
        val missing = found.filterKeys { it !in phrases }
        assertTrue("Add these to content/packs/language-es-419.json and language-de.json:\n" + missing.entries.joinToString("\n") { "${it.value}: ${it.key}" }, missing.isEmpty())
    }

    @Test fun `rows keep placeholders and fill every language`() {
        val ph = Regex("""\{\d}""")
        assertTrue(phrases.size > 1000)
        phrases.forEach { en ->
            val want = ph.findAll(en).map { it.value }.sorted().toList()
            listOf(I18n.Language.ES, I18n.Language.DE).forEach { lang ->
                val t = I18n.translate(en, lang)
                assertTrue("empty $lang for: $en", t.isNotBlank() || en.isBlank())
                assertEquals("placeholders differ in $lang for: $en", want, ph.findAll(t).map { it.value }.sorted().toList())
            }
        }
    }

    @Test fun `switching language changes text and locale`() {
        I18n.use(I18n.Language.ES)
        assertEquals("Cancelar", tr("Cancel"))
        assertEquals("{0} series".replace("{0}", "3"), tr("{0} sets", 3))
        assertEquals("es", I18n.locale.language)
        I18n.use(I18n.Language.DE)
        assertEquals("Abbrechen", tr("Cancel"))
        assertEquals("de", I18n.locale.language)
        I18n.use(I18n.Language.EN)
        assertEquals("Cancel", tr("Cancel"))
        assertEquals("My own food", tr("My own food"))
    }
}
