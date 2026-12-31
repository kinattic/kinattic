package app.fittrack.app

import app.fittrack.ui.VoiceLanguage
import app.fittrack.ui.VoiceLanguage.Pick
import app.fittrack.ui.addSpoken
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class VoiceLanguageTest {
    private fun pick(wanted: String, installed: List<String> = emptyList(), pending: List<String> = emptyList(), supported: List<String> = emptyList()) =
        VoiceLanguage.pick(Locale.forLanguageTag(wanted), installed, pending, supported)

    @Test fun latinAmericanSpanishTakesTheClosestRegion() {
        assertEquals(Pick.Ready("es-US"), pick("es-419", listOf("es-ES", "es-US", "en-US")))
        assertEquals(Pick.Ready("es-MX"), pick("es-MX", listOf("es-US", "es-MX")))
        assertEquals(Pick.Ready("es-ES"), pick("es-CO", listOf("es-ES"), supported = listOf("es-US")))
        assertEquals(Pick.Download("es-US"), pick("es-CO", listOf("en-US"), supported = listOf("es-ES", "es-US")))
    }

    @Test fun otherAnswers() {
        assertEquals(Pick.Pending("de-DE"), pick("de", listOf("en-US"), pending = listOf("de-DE"), supported = listOf("de-DE")))
        assertEquals(Pick.Ready("en_US"), pick("en-CA", listOf("en_US")))
        assertEquals(Pick.Unsupported, pick("de", listOf("en-US")))
        assertEquals(Pick.Unknown, pick("de"))
    }

    @Test fun commonRegion() {
        assertEquals("es-US", VoiceLanguage.common(Locale.forLanguageTag("es-419")))
        assertEquals("it-IT", VoiceLanguage.common(Locale.forLanguageTag("it-IT")))
    }

    @Test fun spokenWordsFollowTheText() {
        assertEquals("run", addSpoken(" ", " run "))
        assertEquals("a run", addSpoken("a", "run"))
        assertEquals("a\nrun", addSpoken("a\n", "run"))
        assertEquals("a", addSpoken("a", " "))
    }
}
