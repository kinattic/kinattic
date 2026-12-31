package app.fittrack.app

import androidx.activity.compose.setContent
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.hasText
import app.fittrack.app.shell.FinishedWorkout
import app.fittrack.app.shell.Shell
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.fittrack.app.ui.DashboardScreen
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.insights.DashboardBuilder
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.run.android.RunPlugin
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.ui.FitTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A deleted workout leaves Home, wherever it was deleted, and takes the band's copy of it along. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class DeleteWorkoutTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp
    private val start = System.currentTimeMillis() - 7_200_000

    private fun session(plugin: String, id: String, title: String, kind: String? = null, offsetMs: Long = 0) = SessionRecord(
        Provenance(plugin, "1", deviceKind = kind), id, ActivityType.CYCLING_INDOOR, title,
        start + offsetMs, start + offsetMs + 3_600_000, 3600, mapOf(Metric.ACTIVE_ENERGY_BURNED to 512.0),
    )

    private fun onHome() = DashboardBuilder().build(app.records.live.value, System.currentTimeMillis()).recentSessions.map { it.id }

    private fun seedRideWithBandCopy() {
        runBlocking { app.records.awaitLoaded() }
        app.records.append(session(SmartTrainerPlugin.ID, "ride", "Sweet spot"))
        app.records.append(session(HealthConnectPlugin.ID, "hc-ex-1~a", "Cycling", Provenance.KIND_AGGREGATOR, offsetMs = 60_000))
        assertEquals(listOf("ride"), onHome())
    }

    @Test fun rideDeletedInRideHistoryLeavesHome() {
        seedRideWithBandCopy()
        app.smartTrainer.deleteRide("ride")
        assertEquals(emptyList<String>(), onHome())
    }

    @Test fun deletingFromHomeWorksForEveryPlugin() {
        runBlocking { app.records.awaitLoaded() }
        app.plugins.map { it.manifest.id }.forEachIndexed { i, id ->
            val s = session(id, "w$i", "Workout", offsetMs = -i * 4_000_000L)
            app.records.append(s)
            assertEquals(id, listOf("w$i"), onHome())
            app.deleteWorkout(s)
            assertEquals(id, emptyList<String>(), onHome())
        }
    }

    @Test fun ridesDeletedBeforeTheFixAreCleanedUpOnce() {
        runBlocking { app.records.awaitLoaded() }
        // Startup already ran the cleanup on an empty store: run it again as an upgraded app would.
        compose.waitUntil(5_000) { prefsSettings(app, "app.cleanup").getString("deletedWorkouts") != null }
        prefsSettings(app, "app.cleanup").putString("deletedWorkouts", null)
        File(app.filesDir, "smarttrainer/activities/kept.json").writeText("{}")
        app.records.append(session(SmartTrainerPlugin.ID, "orphan", "Deleted before"))
        app.records.append(session(SmartTrainerPlugin.ID, "kept", "Still here", offsetMs = -4_000_000))
        app.records.append(session(RunPlugin.ID, "run", "Run", offsetMs = -8_000_000))
        runBlocking { app.cleanUpDeletedWorkouts() }
        assertEquals(listOf("kept", "run"), onHome())
    }

    @Test fun trashOnHomeAsksThenDeletes() {
        var deleted: SessionRecord? = null
        val records: List<Record> = listOf(session(SmartTrainerPlugin.ID, "ride", "Sweet spot"), session(RunPlugin.ID, "run", "A rather long workout name", offsetMs = -8_000_000))
        val names = app.plugins.associate { it.manifest.id to it.manifest.name }
        compose.runOnUiThread {
            compose.activity.setContent {
                FitTheme { DashboardScreen(DashboardBuilder().build(records, System.currentTimeMillis()), names, {}, onDeleteWorkout = { deleted = it }) }
            }
        }
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText("A rather long workout name", substring = true))
        compose.onAllNodesWithContentDescription(tr("Delete"))[0].performClick()
        assertNull(deleted)
        compose.onNodeWithText(tr("Delete")).performClick()
        assertEquals("ride", deleted?.id)
        compose.onNodeWithText(tr("Delete {0}?", "Sweet spot")).assertDoesNotExist()
    }

    private fun waitForText(text: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    /** Its page opened from Home: the trash can beside the title closes it and leaves nothing behind, the band's copy included. */
    @Test fun trashOnTheWorkoutsOwnPageDeletesItAndGoesBack() {
        seedRideWithBandCopy()
        compose.waitUntil(10_000) { runCatching { compose.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))[0].performScrollToNode(hasText("Sweet spot")) }.isSuccess }
        compose.onAllNodesWithText("Sweet spot")[0].performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription(tr("Delete workout")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(tr("Delete workout")).performClick()
        waitForText(tr("Delete {0}?", "Sweet spot"))
        assertEquals(listOf("ride"), onHome())
        compose.onNodeWithText(tr("Delete")).performClick()
        compose.waitForIdle()
        assertEquals(emptyList<String>(), onHome())
        compose.onNodeWithContentDescription(tr("Delete workout")).assertDoesNotExist()
        compose.onNodeWithText("Sweet spot").assertDoesNotExist()
    }

    /** A workout only the band recorded has the same page and the same trash can. */
    @Test fun trashOnABandWorkoutsPageDeletesThatWorkout() {
        runBlocking { app.records.awaitLoaded() }
        app.records.append(session(HealthConnectPlugin.ID, "hc-ex-1~a", "Cycling", Provenance.KIND_AGGREGATOR))
        var closed = false
        val shell = Shell(app, Navigator(Tab.DASHBOARD), FileSharing(app), MutableStateFlow(null))
        compose.runOnUiThread { compose.activity.setContent { FitTheme { FinishedWorkout(shell, "hc-ex-1~a") { closed = true } } } }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(tr("Delete workout")).performClick()
        assertEquals(1, app.records.live.value.filterIsInstance<SessionRecord>().size)
        compose.onNodeWithText(tr("Delete")).performClick()
        compose.waitForIdle()
        assertEquals(emptyList<SessionRecord>(), app.records.live.value.filterIsInstance<SessionRecord>())
        assertEquals(true, closed)
    }
}
