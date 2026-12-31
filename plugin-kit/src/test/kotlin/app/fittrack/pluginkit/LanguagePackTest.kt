package app.fittrack.pluginkit

import app.fittrack.content.ContentException
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.LanguagePack
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LanguagePackTest {
    @get:Rule val tmp = TemporaryFolder()

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val example = File(root, "docs/examples/portugues-brasil.fittrack").readText()

    @Before fun fresh() {
        I18n.register(emptyList())
        I18n.use(I18n.Language.EN)
        ContentLibrary.start(tmp.newFolder(), mayInstall = PluginConformance::require)
    }

    @After fun reset() {
        I18n.register(emptyList())
        I18n.use(I18n.Language.EN)
    }

    private fun pack(
        tag: String, phrases: Map<String, String>, name: String = "Test", id: String = "language-test",
        docs: Map<String, kotlinx.serialization.json.JsonElement>? = null,
    ) = ContentPack(
        id = id, name = name, description = "A test language.", author = "Tests",
        content = mapOf("languages" to listOf(kotlinx.serialization.json.buildJsonObject {
            put("id", kotlinx.serialization.json.JsonPrimitive(tag)); put("name", kotlinx.serialization.json.JsonPrimitive(name))
            if (docs != null) put("docs", kotlinx.serialization.json.JsonObject(docs))
        })),
        translations = mapOf(tag to phrases),
    )

    @Test fun `the example passes the checks`() {
        val report = LanguageConformance.check(ContentPack.parse(example))
        assertTrue(report.failed.joinToString { it.title + it.problems }, report.passed)
        assertTrue(report.advice.first().startsWith("pt-BR covers"))
    }

    @Test fun `an installed language shows its phrases and falls back to English`() {
        ContentLibrary.install(ContentPack.parse(example))
        I18n.register(LanguagePack.installed())
        assertTrue(I18n.choices.any { it.tag == "pt-BR" && it.name == "Português (Brasil)" })
        I18n.choose("pt-BR")
        assertEquals("pt-BR", I18n.activeTag)
        assertEquals("Configurações", tr("Settings"))
        assertEquals("3 sessões · 1:00", tr("{0} sessions · {1}", 3, "1:00"))
        assertEquals("Save", tr("Save"))  // not in the pack: English
        assertEquals("pt", I18n.locale.language)
        assertEquals("Brazilian Portuguese", I18n.replyLanguage())
    }

    @Test fun `Spanish and German are bundled packs, and a variety falls back to them`() {
        val esES = pack("es-ES", mapOf("Settings" to "Ajustes"))
        I18n.register(LanguagePack.bundled() + LanguagePack.decode(esES.content.getValue("languages").single(), esES)!!.toInstalled())
        assertEquals(listOf("en", "de", "es-419", "es-ES").sorted(), I18n.choices.map { it.tag }.sorted())
        I18n.choose("es-ES")
        assertEquals("Ajustes", tr("Settings"))
        assertEquals("Cancelar", tr("Cancel"))  // from the bundled Latin American Spanish
        I18n.choose("de")
        assertEquals("Abbrechen", tr("Cancel"))
        assertEquals("German", I18n.replyLanguage())
        // Turned off: English.
        I18n.register(emptyList())
        assertEquals("Cancel", tr("Cancel"))
        assertTrue(LanguagePack.appPhrases.size > 1000)
    }

    @Test fun `a newer version of the Spanish pack may replace the bundled one`() {
        val bundled = ContentLibrary.bundledPacks().single { it.id == "language-es-419" }
        val newer = bundled.copy(version = bundled.version + 1, translations = mapOf("es-419" to bundled.translations.getValue("es-419") + ("Cancel" to "Mejor no")))
        assertTrue(LanguageConformance.check(newer).failed.joinToString { it.title + it.problems }, LanguageConformance.check(newer).passed)
        ContentLibrary.install(newer)
        I18n.register(LanguagePack.installed())
        I18n.choose("es-419")
        assertEquals("Mejor no", tr("Cancel"))
    }

    @Test fun `a language pack's documents replace the English ones`() {
        val bundled = ContentLibrary.bundledPacks().filter { it.id.startsWith("language-") }
        bundled.forEach { p ->
            val docs = LanguagePack.decode(p.content.getValue("languages").single(), p)!!.docs
            assertEquals(p.id, setOf("user-guide.md", "quick-start.md", "calories.md", "content-packs.md", "plugin-api.md"), docs.keys)
        }
        I18n.register(LanguagePack.installed())
        I18n.choose("de")
        val (guide, tag) = LanguagePack.doc("user-guide.md")!!
        assertTrue(guide.startsWith("# KinAttic Benutzerhandbuch"))
        assertEquals("de", tag)
        assertEquals(null, LanguagePack.doc("not-translated.md"))  // the app then shows the English one
        I18n.choose("en")
        assertEquals(null, LanguagePack.doc("user-guide.md"))

        // A pack may bring its own guide over the bundled one, and a variety without one uses it.
        val es = ContentLibrary.bundledPacks().single { it.id == "language-es-419" }
        val item = es.content.getValue("languages").single() as kotlinx.serialization.json.JsonObject
        val mine = kotlinx.serialization.json.JsonObject(item + ("docs" to kotlinx.serialization.json.JsonObject(mapOf(
            "user-guide.md" to kotlinx.serialization.json.JsonPrimitive("# Mi guía\n\nHola."),
        ))))
        val newer = es.copy(version = es.version + 1, content = mapOf("languages" to listOf(mine)))
        val report = LanguageConformance.check(newer)
        assertTrue(report.failed.joinToString { it.title + it.problems }, report.passed)
        assertTrue(report.advice.any { it.startsWith("Includes the user guide") })
        ContentLibrary.install(newer)
        ContentLibrary.install(pack("es-ES", mapOf("Settings" to "Ajustes"), id = "language-es-es"))
        I18n.register(LanguagePack.installed())
        I18n.choose("es-ES")
        assertEquals("# Mi guía\n\nHola." to "es-419", LanguagePack.doc("user-guide.md"))
        assertEquals(null, LanguagePack.doc("quick-start.md"))  // the new pack dropped it: English
    }

    @Test fun `documents must have plain names and text`() {
        val bad = pack("fr", mapOf("Settings" to "Réglages"), docs = mapOf(
            "../secret.md" to kotlinx.serialization.json.JsonPrimitive("x"),
            "user-guide.md" to kotlinx.serialization.json.JsonPrimitive(""),
        ))
        assertEquals(listOf("language-docs"), LanguageConformance.check(bad).failed.map { it.id })
        assertTrue(LanguageConformance.check(pack("fr", mapOf("Settings" to "Réglages"))).advice.any { it.startsWith("No user guide in this language") })
    }

    @Test fun `a removed language falls back to the phone's language`() {
        I18n.choose("pt-BR")
        assertFalse(I18n.activeTag == "pt-BR")
    }

    @Test fun `broken packs are refused with reasons`() {
        val bad = pack("fr", mapOf("{0} sets" to "séries", "Settings" to "Réglages"))
        val report = LanguageConformance.check(bad)
        assertEquals(listOf("placeholders"), report.failed.map { it.id })
        assertThrows(ContentException::class.java) { ContentLibrary.install(bad) }
        assertEquals(listOf("language-tag"), LanguageConformance.check(pack("en", mapOf("Settings" to "Settings"))).failed.map { it.id })
        assertEquals(listOf("language-tag"), LanguageConformance.check(pack("not a tag", mapOf("Settings" to "x"))).failed.map { it.id })
        assertEquals(listOf("language-phrases"), LanguageConformance.check(pack("fr", mapOf("Settings" to ""))).failed.map { it.id })
        // Empty translations are fine next to real ones: they show in English.
        assertTrue(LanguageConformance.check(pack("fr", mapOf("Settings" to "Réglages", "Save" to ""))).passed)
    }

    @Test fun `the command line tool accepts language packs`() {
        val f = tmp.newFile("pt.fittrack").apply { writeText(example) }
        val out = java.io.ByteArrayOutputStream()
        val old = System.out
        System.setOut(java.io.PrintStream(out))
        try { main(arrayOf(f.path)) } finally { System.setOut(old) }
        assertTrue(out.toString(), out.toString().contains("Conforms"))
    }
}
