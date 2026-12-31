package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.DataKind
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.readableBy
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** A plugin sees its own records and the kinds its manifest reads, nothing else (PluginManifest.reads). */
class PluginReadsTest {
    private fun sample(plugin: String, m: Metric) = SampleRecord(Provenance(plugin, "1"), m, 0, 1.0)
    private fun session(plugin: String, a: ActivityType) = SessionRecord(Provenance(plugin, "1"), "$plugin-$a", a, "", 0, 1, 1, emptyMap())

    private val weight = sample("scale", Metric.BODY_WEIGHT)
    private val heart = sample("band", Metric.HEART_RATE)
    private val steps = sample("band", Metric.STEPS)
    private val ride = session("trainer", ActivityType.CYCLING_INDOOR)
    private val meal = session("food", ActivityType.MEAL)
    private val night = session("band", ActivityType.SLEEP)
    private val all = listOf(weight, heart, steps, ride, meal, night)

    @Test fun `a plugin that reads nothing sees only its own`() {
        assertEquals(listOf(ride), all.readableBy("trainer", emptySet()))
        assertEquals(emptyList<Any>(), all.readableBy("sensors", emptySet()))
    }

    @Test fun `each kind lets through only its records`() {
        assertEquals(listOf(weight, ride), all.readableBy("trainer", setOf(DataKind.BODY)))
        assertEquals(listOf(heart, steps, night), all.readableBy("phone", setOf(DataKind.HEART_RATE, DataKind.DAILY_ACTIVITY, DataKind.SLEEP)))
        assertEquals(listOf(ride, meal), all.readableBy("x", setOf(DataKind.WORKOUTS, DataKind.FOOD)))
    }

    @Test fun `reading everything is the same list, and a view follows the records`() {
        assertSame(all, all.readableBy("food", DataKind.all))
        val live = MutableStateFlow(all)
        val view = live.readableBy("trainer", setOf(DataKind.BODY))
        assertEquals(listOf(weight, ride), view.value)
        live.value = listOf(meal, weight)
        assertEquals(listOf(weight), view.value)
    }
}
