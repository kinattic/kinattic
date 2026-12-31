package app.fittrack.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import app.fittrack.app.ui.eachOnce
import app.fittrack.app.ui.ownRange
import app.fittrack.app.ui.ticks
import app.fittrack.app.ui.timeStep
import app.fittrack.shared.health.WorkoutTrack
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.insights.LaneKind
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.exp
import kotlin.math.sin

/** A trainer ride of 40 minutes with 4 intervals, which the band recorded too: made up, for tests and pictures. */
internal object SampleRide {
    const val TITLE = "Threshold 4x4"
    private const val SECONDS = 2400

    private fun target(s: Int) = when { s < 480 -> 110.0; s >= 2160 -> 90.0; (s - 480) % 420 < 240 -> 235.0; else -> 115.0 }

    fun add(app: FitTrackApp, start: Long): SessionRecord {
        runBlocking { app.records.awaitLoaded() }
        val trainer = Provenance(SmartTrainerPlugin.ID, "1", "KICKR CORE", "smart_trainer")
        val power = (0..SECONDS).map { s -> target((s - 4).coerceAtLeast(0)) + 7 * sin(s * 0.9) + 5 * sin(s * 0.23) }
        val cadence = (0..SECONDS).map { s -> 84 + (if (target(s) > 200) 8 else 0) + 2 * sin(s * 0.31) }
        val speed = (0..SECONDS).map { s -> 18 + power[s] / 16 }
        var pulse = 88.0
        val heart = (0..SECONDS).map { s -> pulse += (70 + power[s] * 0.42 - pulse) * (1 - exp(-1 / 55.0)); pulse }
        var metres = 0.0
        val distance = speed.map { metres += it / 3.6; metres }
        val ride = SessionRecord(
            trainer, "sample-ride", ActivityType.CYCLING_INDOOR, TITLE, start, start + SECONDS * 1000L, SECONDS.toLong(),
            mapOf(Metric.ACTIVE_ENERGY_BURNED to 398.0, Metric.POWER_AVG to power.average(), Metric.DISTANCE to metres, Metric.HEART_RATE_AVG to heart.average()),
        )
        fun series(m: Metric, v: List<Double>) = SeriesRecord(trainer, m, v.mapIndexed { s, x -> SeriesRecord.Point(start + s * 1000L, x) })
        app.records.appendAll(listOf(
            ride, series(Metric.POWER, power), series(Metric.CADENCE, cadence), series(Metric.SPEED, speed),
            series(Metric.DISTANCE, distance), series(Metric.TARGET_POWER, (0..SECONDS).map(::target)),
            SessionRecord(
                Provenance(HealthConnectPlugin.ID, "1", "Health Connect", Provenance.KIND_AGGREGATOR), "hc-ex-sample~1", ActivityType.CYCLING_INDOOR, "Cycling",
                start + 20_000, start + SECONDS * 1000L, SECONDS - 20L, emptyMap(), tags = mapOf("source" to "nodomain.freeyourgadget.gadgetbridge", "track" to "hr"),
            ),
        ))
        app.plugin<HealthConnectPlugin>().controller.tracks.save(WorkoutTrack("sample", heartRate = (30..SECONDS step 60).map { WorkoutTrack.Beat(start + it * 1000L, heart[it].toInt()) }))
        return ride
    }

    /** The chart of one kind of value, by what it tells a screen reader. */
    fun chartOf(label: String): SemanticsMatcher = hasContentDescription(tr("{0} from {1}: average {2}, highest {3} {4}", label, "|").substringBefore("|"), substring = true)
}

/** The charts of a workout: opened from Home, with the band's heart rate next to the trainer's power. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class WorkoutChartsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp

    private fun waitFor(m: SemanticsMatcher) = compose.waitUntil(10_000) { compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }

    @Test fun aRideOpensFromHomeWithTheBandsHeartRateAndBackReturns() {
        SampleRide.add(app, System.currentTimeMillis() - 7_200_000)
        compose.waitUntil(10_000) { runCatching { compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText(SampleRide.TITLE)) }.isSuccess }
        compose.onAllNodesWithText(SampleRide.TITLE)[0].performClick()
        waitFor(SampleRide.chartOf(tr("Power")))
        waitFor(SampleRide.chartOf(tr("Heart rate")))
        compose.onNodeWithText(tr("Band ({0})", "Gadgetbridge"), substring = true).assertExists()

        // A finger on the power chart reads every value at that moment.
        compose.onNode(SampleRide.chartOf(tr("Power"))).performTouchInput { down(Offset(width * 0.3f, centerY)); moveTo(Offset(width * 0.6f, centerY)); up() }
        compose.onNodeWithText(tr("Show averages")).assertExists().performClick()
        compose.onNodeWithText(tr("Slide a finger over the charts to read a moment")).assertExists()

        // A chart for each kind of value, as in every sport, and all of them from the start: power, cadence, speed and distance.
        val charts = hasContentDescription("KICKR CORE", substring = true)
        assertEquals(4, compose.onAllNodes(charts).fetchSemanticsNodes().size)
        // One chart for all of them only when asked for; that is remembered.
        compose.onNodeWithText(tr("One chart")).performClick()
        compose.waitForIdle()
        assertEquals(1, compose.onAllNodes(charts).fetchSemanticsNodes().size)
        assertEquals("true", prefsSettings(app, "app.charts").getString("oneChart"))
        compose.onNodeWithText(tr("Separate")).performClick()
        compose.waitForIdle()

        // A name stands on the page once: above its chart, and in the same place, grayed out, while that is hidden. A tap there shows it again.
        listOf("Power", "Heart rate", "Cadence", "Speed").forEach { assertEquals(it, 1, compose.onAllNodesWithText(tr(it)).fetchSemanticsNodes().size) }
        // Hiding one is remembered.
        compose.onNodeWithText(tr("Cadence")).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodes(SampleRide.chartOf(tr("Cadence"))).fetchSemanticsNodes().size)
        assertEquals(setOf("CADENCE"), prefsSettings(app, "app.charts").getString("hiddenLanes")!!.split('\n').toSet())

        compose.onNodeWithText(tr("Cadence")).assertIsOff()
        compose.onNodeWithText(tr("Speed")).assertIsOn()
        compose.onNodeWithText(tr("Cadence")).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(1, compose.onAllNodes(SampleRide.chartOf(tr("Cadence"))).fetchSemanticsNodes().size)

        // The page is a window of its own over the app: back closes it and Home is as it was.
        val window = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog
        compose.runOnUiThread { window.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodes(SampleRide.chartOf(tr("Power"))).fetchSemanticsNodes().size)
        compose.onAllNodesWithText(SampleRide.TITLE)[0].assertExists()
    }

    @Test fun theBandsOwnCopyShowsItsHeartRateToo() {
        SampleRide.add(app, System.currentTimeMillis() - 7_200_000)
        val all = app.records.live.value
        val copy = all.filterIsInstance<SessionRecord>().first { it.id.startsWith("hc-ex-sample") }
        val lanes = runBlocking { WorkoutTimelines(app).load(copy, all) }.lanes
        assertEquals(listOf(LaneKind.HEART_RATE), lanes.map { it.kind })
        assertTrue(lanes.single().traces.single().points.size > 30)
    }

    @Test fun aSharedChartStretchesWhatVariesAndKeepsWhatIsSteadyCalm() {
        assertEquals(90.0 to 240.0, ownRange(listOf(90.0, 240.0)))
        // Cadence between 84 and 94 takes less than half the height, in the middle.
        val (lo, hi) = ownRange(listOf(84.0, 94.0))
        assertTrue(lo < 84 && hi > 94 && 10 / (hi - lo) < 0.5)
        assertEquals(89.0, (lo + hi) / 2, 1e-9)
        listOf(emptyList(), listOf(0.0), listOf(36.6, 36.6)).forEach { v -> ownRange(v).let { assertTrue(it.second > it.first) } }
    }

    @Test fun aBandSavedUnderTwoNamesIsListedOnce() {
        assertEquals(listOf("HRM 200", "Huawei Band 4 Pro"), eachOnce(listOf("HRM 200", "Huawei Band 4 Pro", "Band (Huawei Band 4 Pro)")))
        assertEquals(listOf("Band (Gadgetbridge)", "HRM 200"), eachOnce(listOf("Band (Gadgetbridge)", "HRM 200", "HRM 200")))
    }

    @Test fun scalesAreRoundNumbersThatHoldEveryValue() {
        assertEquals(listOf(0.0, 200.0, 400.0), ticks(listOf(12.0, 312.0), fromZero = true))
        assertEquals(listOf(75.0, 100.0, 125.0, 150.0, 175.0), ticks(listOf(88.0, 158.0), fromZero = false))
        listOf(listOf(0.0), listOf(36.6, 36.9), listOf(151.0, 151.0), emptyList(), listOf(-3.0, 1240.0)).forEach { v ->
            val t = ticks(v, fromZero = false)
            assertTrue("$v $t", t.size in 2..5 && v.all { it >= t.first() && it <= t.last() })
        }
        assertEquals(600_000L, timeStep(2_400_000))
        assertEquals(10_000L, timeStep(30_000))
        // However long, there are never more than six marks: thousands of them froze the app (Dec 29).
        listOf(3_600_000L, 11 * 3_600_000L, 86_400_000L, 30 * 86_400_000L, 57 * 365 * 86_400_000L).forEach { assertTrue("$it", it / timeStep(it) <= 5) }
    }
}
