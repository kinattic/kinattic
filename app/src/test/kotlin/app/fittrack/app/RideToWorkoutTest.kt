package app.fittrack.app

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.tr
import app.fittrack.plugin.trData
import app.fittrack.shared.formatDuration
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.smarttrainer.android.WorkoutLibrary
import app.fittrack.smarttrainer.android.ui.RideToWorkoutActions
import app.fittrack.smarttrainer.android.ui.RideWorkoutSheet
import app.fittrack.smarttrainer.android.ui.SaveAsWorkoutButton
import app.fittrack.app.shell.FinishedWorkout
import app.fittrack.app.shell.Shell
import kotlinx.coroutines.flow.MutableStateFlow
import app.fittrack.smarttrainer.android.ui.kind
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.export.ActivityRecords
import app.fittrack.smarttrainer.ride.TrackPoint
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.ui.FitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.sin

/** A finished trainer ride becomes a workout in the list, and a workout's levels are read with a finger. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class RideToWorkoutTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp
    private val library get() = WorkoutLibrary(app)

    private val levels = listOf(300 to 100, 240 to 200, 120 to 110, 240 to 220, 300 to 90)
    private val ride: Activity by lazy {
        val start = System.currentTimeMillis() - 7_200_000
        val targets = levels.flatMap { (s, w) -> List(s) { w } }
        Activity(
            "free-1", "Indoor ride", "KICKR CORE", startEpochMs = start, endEpochMs = start + targets.size * 1000L, activeSeconds = targets.size.toLong(), distanceM = 9000.0, ftpW = 200,
            points = targets.mapIndexed { i, w -> TrackPoint(start + i * 1000L, targets[(i - 4).coerceAtLeast(0)] + (6 * sin(i * 0.9)).toInt(), 88, 30.0, i * 7.5, targetW = w) },
        )
    }

    /** Text fields in a dialog never go idle under Robolectric, so the clock is stepped by hand. */
    private fun step() = repeat(5) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        compose.mainClock.advanceTimeBy(200)
    }

    private fun await(text: String, there: Boolean = true) {
        repeat(100) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() == there) return
            Thread.sleep(50)
            step()
        }
        throw AssertionError("\"$text\" is ${if (there) "missing" else "still there"}")
    }

    private fun tap(text: String) { compose.onAllNodesWithText(text).onLast().performSemanticsAction(SemanticsActions.OnClick); step() }

    /** The charts are read in the background first. */
    private fun toTheButton() = compose.waitUntil(10_000) { runCatching { compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(tr("Save as workout"))) }.isSuccess }

    private fun shot(name: String) {
        val dir = System.getProperty("fittrack.screenshots") ?: return
        File(dir).mkdirs()
        val dialogs = compose.onAllNodes(isDialog())
        val node = if (dialogs.fetchSemanticsNodes().isEmpty()) compose.onAllNodes(androidx.compose.ui.test.isRoot())[0] else dialogs.onLast()
        val picture = node.captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun aFreeRideIsSavedFromItsChartsPage() {
        app.smartTrainer.store.save(ride)
        app.records.appendAll(ActivityRecords.toRecords(ride, Provenance(SmartTrainerPlugin.ID, "1", "KICKR CORE", "smart_trainer")))
        val title = trData(ride.name)
        compose.waitUntil(10_000) { runCatching { compose.onNode(hasScrollToNodeAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText(title)) }.isSuccess }
        compose.onAllNodesWithText(title)[0].performSemanticsAction(SemanticsActions.OnClick)
        toTheButton()
        compose.mainClock.autoAdvance = false
        shot("charts-save")
        tap(tr("Save as workout"))
        await(tr("Change the steps first"))
        shot("save-dialog")

        // Changing the steps first leads to the editor, and back from there to the ride.
        tap(tr("Change the steps first"))
        await(tr("Save ride"))
        shot("save-editor")
        compose.runOnUiThread { (org.robolectric.shadows.ShadowDialog.getShownDialogs().last { it.isShowing } as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        await(tr("Save ride"), there = false)
        assertTrue(library.made().isEmpty())
        compose.mainClock.autoAdvance = true
        toTheButton()
        compose.mainClock.autoAdvance = false

        tap(tr("Save as workout"))
        await(tr("Change the steps first"))
        compose.onNode(hasSetTextAction()).performTextReplacement("My free ride")
        step()
        tap(tr("Save"))
        await(tr("Change the steps first"), there = false)
        val made = library.made().single()
        assertEquals("My free ride", made.name)
        val ftp = app.smartTrainer.controller.rideSettings().ftpW
        assertEquals(levels.map { it.first }, made.phases.indices.map { made.phaseEnd(it) - made.phases[it].start })
        levels.zip(made.phases).forEach { (level, phase) -> assertEquals(level.second.toDouble(), phase.ftpRatio * ftp, ftp / 200.0 + 0.01) }
        assertEquals("the first in the list", made.id, library.all().first().id)
    }

    @Test fun theSummaryOffersIt() {
        app.smartTrainer.store.save(ride)
        app.records.appendAll(ActivityRecords.toRecords(ride, Provenance(SmartTrainerPlugin.ID, "1", "KICKR CORE", "smart_trainer")))
        val shell = Shell(app, Navigator(Tab.DASHBOARD), FileSharing(app), MutableStateFlow(null))
        compose.runOnUiThread { compose.activity.setContent { FitTheme { FinishedWorkout(shell, ride.id, finished = true) {} } } }
        compose.waitUntil(10_000) { compose.onAllNodes(SampleRide.chartOf(tr("Power"))).fetchSemanticsNodes().isNotEmpty() }
        toTheButton()
        shot("summary")
        compose.mainClock.autoAdvance = false
        tap(tr("Save as workout"))
        await(tr("Save"))
        tap(tr("Save"))
        await(tr("Change the steps first"), there = false)
        val made = library.made().single()
        assertTrue(made.name.startsWith(trData(ride.name) + " · "))
        assertEquals(1200, made.phaseEnd(made.phases.lastIndex))
    }

    @Test fun aRideWithoutPowerSaysSo() {
        val actions = RideToWorkoutActions({ 200 }, { null }, {}, { _, _ -> })
        compose.runOnUiThread { compose.activity.setContent { FitTheme { SaveAsWorkoutButton(actions) { ride.copy(points = emptyList()) } } } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        tap(tr("Save as workout"))
        await(tr("This ride has no power to make a workout from."))
        assertEquals(0, compose.onAllNodesWithText(tr("Save")).fetchSemanticsNodes().size)
    }

    @Test fun aFingerReadsTheLevelsOfAWorkout() {
        val w = Workout(
            "w", "Short intervals", duration = 900,
            phases = listOf(0 to 0.5, 300 to 1.05, 480 to 0.55, 600 to 1.05, 780 to 0.5).map { Workout.Phase(it.first, it.second) },
        )
        compose.runOnUiThread { compose.activity.setContent { FitTheme {
            RideWorkoutSheet(w, w.kind(), 200, ready = true, favorite = false, onToggleFavorite = {}, onShare = { error("not shared here") }, onEdit = null, onDelete = null, onDismiss = {}, onStart = {}, onDevices = {})
        } } }
        compose.waitForIdle()
        compose.onNodeWithText(tr("Slide a finger over the chart to read each level")).assertExists()
        val chart = compose.onNodeWithContentDescription(tr("Power levels"))
        chart.performTouchInput { down(Offset(width * 0.1f, centerY)); moveTo(Offset(width * 0.3f, centerY)); moveTo(Offset(width * 0.4f, centerY)) }
        compose.onNodeWithText("210 W · 105% FTP", substring = true).assertExists()
        compose.onNodeWithText(tr("At {0}, in a level of {1}", formatDuration(360), formatDuration(180))).assertExists()
        shot("sheet-reading")
        chart.performTouchInput { moveTo(Offset(width * 2f, centerY)); up() }
        compose.onNodeWithText("100 W · 50% FTP", substring = true).assertExists()
    }
}
