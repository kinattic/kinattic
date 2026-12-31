package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PromptInfo
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class PromptTextsTest {
    private val now = Instant.parse("2026-12-20T18:00:00Z").toEpochMilli()
    private val day = 86_400_000L
    private val texts = PromptTexts(ZoneOffset.UTC)

    private fun session(id: String, plugin: String, daysAgo: Int, type: ActivityType = ActivityType.RUNNING, kind: String? = null) =
        SessionRecord(Provenance(plugin, "1", deviceKind = kind), id, type, "S$id", now - daysAgo * day, now - daysAgo * day + 1_800_000, 1800, mapOf(Metric.ACTIVE_ENERGY_BURNED to 300.0, Metric.DISTANCE to 5000.0))

    @Test fun `each plugin tells only its own workouts, and a band copy is not told twice`() {
        val all = listOf(session("1", "run", 3), session("2", "run", 40), session("3", "gym", 4, ActivityType.STRENGTH), session("4", "band", 3, kind = Provenance.KIND_AGGREGATOR))
        assertEquals("Runs in the last 4 weeks: 1\n- 2026-12-17 running \"S1\" 30 min, 300 kcal, 5.0 km\nRuns 5 to 12 weeks ago: 1 running (0.5 h)", texts.workouts(all, now, "run", "Runs"))
        assertNull(texts.workouts(all, now, "band", "Band"))
    }

    @Test fun `nothing recorded tells nothing`() {
        listOf(texts::profile, texts::weight, texts::bodyComposition, texts::food, texts::vitals, texts::sleep).forEach { assertNull(it(emptyList(), now)) }
    }

    @Test fun `body composition with its change`() {
        fun fat(v: Double, daysAgo: Int) = SampleRecord(Provenance("scale", "1"), Metric.BODY_FAT, now - daysAgo * day, v)
        assertEquals("Body composition on 2026-12-20: body fat 21.5 %\nChange over 30 days (percentage points): body fat -1.5 %", texts.bodyComposition(listOf(fat(23.0, 35), fat(21.5, 0)), now))
    }

    @Test fun `a long text is cut at a line`() {
        val text = PromptInfo("p", "k", "t", "d") { _, _ -> (1..2000).joinToString("\n") { "line $it" } }.render(emptyList(), now)
        assertTrue(text.length <= PromptInfo.MAX_CHARS + 20)
        assertTrue(text.endsWith("\n(shortened)"))
    }
}
