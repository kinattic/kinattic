package app.fittrack.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Android's regex engine (ICU) refuses a closing brace that closes nothing, as in `\{\d+}`, while
 * the JVM these tests run on accepts it. Such a pattern only crashes on a phone, so this looks for
 * it in the source of every module.
 */
class AndroidRegexTest {
    private val literal = Regex("(?:Regex|Pattern\\.compile)\\(\\s*(?:\"\"\"(.*?)\"\"\"|\"((?:[^\"\\\\\\n]|\\\\.)*)\")", RegexOption.DOT_MATCHES_ALL)

    /** Whether [pattern] has a `}` that neither is escaped, nor in a class, nor ends `{2,5}` or `\p{L}`. */
    private fun strayBrace(pattern: String): Boolean {
        var i = 0
        var inClass = false
        var open = false
        while (i < pattern.length) {
            when (pattern[i]) {
                '\\' -> { if (pattern.getOrNull(i + 1) in setOf('p', 'P', 'x') && pattern.getOrNull(i + 2) == '{') { open = true; i++ }; i++ }
                '[' -> inClass = true
                ']' -> inClass = false
                '{' -> if (!inClass) open = true
                '}' -> { if (!inClass && !open) return true; open = false }
            }
            i++
        }
        return false
    }

    @Test fun `knows a stray brace`() {
        assertTrue(strayBrace("\\{\\d+}"))
        listOf("\\{\\d+\\}", "[a-z]{2,3}", "\\p{M}+", "[{}]").forEach { assertTrue(it, !strayBrace(it)) }
    }

    @Test fun `every pattern in the app works on Android`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        var seen = 0
        val bad = root.walk().onEnter { it.name !in setOf("build", ".git", ".gradle", "test") }.filter { it.extension == "kt" }.flatMap { f ->
            literal.findAll(f.readText()).mapNotNull { m ->
                seen++
                val pattern = m.groupValues[1].ifEmpty { m.groupValues[2].replace("\\\\", "\\") }
                "${f.name}: $pattern".takeIf { strayBrace(pattern) }
            }.toList()
        }.toList()
        assertTrue("found only $seen patterns", seen > 20)
        assertEquals(emptyList<String>(), bad)
    }
}
