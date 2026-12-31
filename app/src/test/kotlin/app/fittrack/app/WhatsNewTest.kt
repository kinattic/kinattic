package app.fittrack.app

import app.fittrack.plugin.I18n
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The files in whats-new/: each has to be readable, in every language of the app, and short enough for the pop-up. */
class WhatsNewTest {
    @After fun reset() { I18n.register(emptyList()); I18n.use(I18n.Language.EN) }

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }

    @Test fun `every file is complete`() {
        val files = File(root, "whats-new").listFiles().orEmpty().filter { it.name != "README.md" }
        assertTrue(files.isNotEmpty())
        files.forEach { f ->
            assertTrue("${f.name}: name it <date>-<time>-<what>.json", Regex("""\d{4}-\d{2}-\d{2}-\d{4}-[a-z0-9-]+\.json""").matches(f.name))
            val note = WhatsNew.parse(f.nameWithoutExtension, f.readText())
            assertEquals("${f.name}: languages", setOf("en", "es-419", "de"), note.texts.keys)
            note.texts.forEach { (tag, text) -> assertTrue("${f.name}: $tag must have 1 to 250 characters", text.isNotBlank() && text.length <= 250) }
        }
    }

    @Test fun `the text comes in the language of the app`() {
        val note = WhatsNew.parse("a", """{"kind":"fixed","en":"Hello","es-419":"Hola","de":"Hallo"}""")
        fun textIn(tag: String): String {
            I18n.register(listOf(I18n.Installed(tag, tag, tag, java.util.Locale.forLanguageTag(tag), emptyMap())))
            I18n.choose(tag)
            return note.text
        }
        assertEquals("Hallo", textIn("de"))
        assertEquals("another Spanish", "Hola", textIn("es-ES"))
        assertEquals("a language without a text", "Hello", textIn("pt-BR"))
    }
}
