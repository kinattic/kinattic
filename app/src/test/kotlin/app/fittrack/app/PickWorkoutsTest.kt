package app.fittrack.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.shared.health.WorkoutTrack
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Hold one finished workout, tap others, delete them together with everything saved with them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class PickWorkoutsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val now = System.currentTimeMillis()

    @After fun close() { scenario?.close() }

    private fun start(n: Int) = now - n * 86_400_000L

    /** Five workouts, each with a heart rate, and the band's copy of it with a track. */
    private fun seed() {
        (1..5).forEach { n ->
            File(app.filesDir, "homegym/history/w$n.json").apply { parentFile!!.mkdirs() }
                .writeText(CompletedWorkout.toJson(CompletedWorkout("w$n", "Day $n", null, start(n), start(n) + 3_600_000, 75.0, emptyList(), 300.0, 220.0)))
        }
        app.onCreate()
        app.firstSteps.hide()
        runBlocking { app.records.awaitLoaded() }
        (1..5).forEach { n ->
            val gym = Provenance(HomeGymPlugin.ID, "1")
            val hr = (0..60).map { SeriesRecord.Point(start(n) + it * 60_000L, 120.0) }
            app.records.append(SessionRecord(gym, "w$n", ActivityType.STRENGTH, "Day $n", start(n), start(n) + 3_600_000, 3600, mapOf(Metric.ACTIVE_ENERGY_BURNED to 220.0)))
            app.records.append(SeriesRecord(gym, Metric.HEART_RATE, hr))
            val band = Provenance(HealthConnectPlugin.ID, "1", deviceKind = Provenance.KIND_AGGREGATOR)
            app.records.append(SessionRecord(band, "hc-ex-b$n~1", ActivityType.STRENGTH, "Strength", start(n) + 60_000, start(n) + 3_600_000, 3500, emptyMap()))
            app.plugin<HealthConnectPlugin>().controller.tracks.save(WorkoutTrack("b$n", heartRate = hr.map { WorkoutTrack.Beat(it.timeEpochMs, 120) }))
        }
        app.records.append(SampleRecord(Provenance(HealthConnectPlugin.ID, "1"), Metric.STEPS, start(2), 9000.0, "steps"))
    }

    private fun open(tab: Tab) {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[tab.ordinal].performClick()
        compose.waitForIdle()
    }

    private val list get() = compose.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).let { n ->
        n[n.fetchSemanticsNodes().indexOfFirst { it.positionInRoot.x in 0f..100f }]
    }
    /** Pages fill their lists in the background, so the text may come a moment later. */
    private fun scrollTo(text: String) {
        compose.waitUntil(10_000) { runCatching { list.performScrollToNode(hasText(text)) }.isSuccess }
        compose.waitForIdle()
    }
    private fun SemanticsNodeInteraction.hold() { performTouchInput { longClick() }; compose.waitForIdle() }
    private fun box(title: String) = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox) and SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(title)))
    private fun gone(text: String) = compose.onNodeWithText(text).assertDoesNotExist()
    private fun history() = app.homeGym.controller.history.value.map { it.id }

    private fun snap(name: String) {
        val dir = System.getProperty("fittrack.screenshots") ?: return
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openHistory() {
        open(Tab.GYM)
        scrollTo("Day 1")
        compose.onAllNodesWithText(tr("All ({0})", 5))[0].performClick()
        compose.waitForIdle()
    }

    @Test fun `several workouts are deleted with all that belongs to them`() {
        seed()
        openHistory()
        compose.onNodeWithText("Day 1").hold()
        compose.onNodeWithText(tr("{0} selected", 1)).assertExists()
        box("Day 1").assertIsOn()
        box("Day 3").assertIsOff().performClick()
        box("Day 4").performClick()
        box("Day 4").performClick()
        box("Day 2").performClick()
        snap("pick-gym-history")
        compose.onNodeWithContentDescription(tr("Delete selected workouts")).performClick()
        compose.onNodeWithText(tr("Delete {0} workouts?", 3)).assertExists()
        snap("pick-gym-confirm")
        assertEquals(5, history().size)
        compose.onNodeWithText(tr("Delete")).performClick()
        compose.waitForIdle()
        assertEquals(listOf("w4", "w5"), history())
        gone("Day 1")
        gone(tr("{0} selected", 3))

        runBlocking { app.dropUnused(always = true) }
        val left = app.records.live.value
        assertEquals(setOf("w4", "w5", "hc-ex-b4~1", "hc-ex-b5~1"), left.filterIsInstance<SessionRecord>().mapTo(HashSet()) { it.id })
        assertEquals(listOf(start(4), start(5)), left.filterIsInstance<SeriesRecord>().map { it.points.first().timeEpochMs })
        assertEquals(listOf("steps"), left.filterIsInstance<SampleRecord>().map { it.id })
        (1..3).forEach { assertNull(app.plugin<HealthConnectPlugin>().controller.tracks.load("b$it")) }
        (4..5).forEach { assertNotNull(app.plugin<HealthConnectPlugin>().controller.tracks.load("b$it")) }
        assertTrue("w1" !in File(app.filesDir, "records.jsonl").readText())
    }

    @Test fun `all of them at once, and letting go of them`() {
        seed()
        openHistory()
        compose.onNodeWithText("Day 2").hold()
        compose.onNodeWithText(tr("Select all")).performClick()
        compose.onNodeWithText(tr("{0} selected", 5)).assertExists()
        gone(tr("Select all"))
        // Back lets go first and stays on the page.
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        gone(tr("{0} selected", 5))
        assertEquals(5, history().size)
        compose.onNodeWithText("Day 2").hold()
        compose.onNodeWithContentDescription(tr("Cancel selection")).performClick()
        gone(tr("{0} selected", 1))
        // A tap opens the workout again.
        compose.onNodeWithText("Day 2").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(tr("Delete workout")).assertExists()
    }

    @Config(qualifiers = "+night")
    @Test fun `recent workouts on the sport's page and on Home`() {
        seed()
        open(Tab.GYM)
        scrollTo("Day 3")
        compose.onAllNodesWithText("Day 3")[0].hold()
        compose.onNodeWithText(tr("Select all")).performClick()
        // Only what the page shows.
        compose.onNodeWithText(tr("{0} selected", 3)).assertExists()
        snap("pick-gym")
        compose.onNodeWithContentDescription(tr("Cancel selection")).performClick()
        scenario!!.close()

        open(Tab.DASHBOARD)
        scrollTo("Day 2")
        compose.onAllNodesWithText("Day 2")[0].hold()
        box("Day 1").performClick()
        list.performTouchInput { swipeUp(startY = 800f, endY = 200f) }
        snap("pick-home")
        compose.onNodeWithContentDescription(tr("Delete selected workouts")).performClick()
        compose.onNodeWithText(tr("Delete")).performClick()
        compose.waitForIdle()
        assertEquals(listOf("w3", "w4", "w5"), history())
        scenario!!.close()

        open(Tab.HISTORY)
        scrollTo("Day 4")
        compose.onAllNodesWithText("Day 4")[0].hold()
        box("Day 5").performClick()
        snap("pick-timeline")
    }
}
