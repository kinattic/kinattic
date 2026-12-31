package app.fittrack.app

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.tr
import app.fittrack.run.RunGoal
import app.fittrack.run.RunJson
import app.fittrack.run.RunKind
import app.fittrack.run.RunTracker
import app.fittrack.run.android.RunController
import app.fittrack.run.android.RunRepository
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Motion
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The Ride and Run tabs open on the indoor choice, and the GPS is on only once the person goes outdoors. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class GpsBatteryTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val gps = shadowOf(app.getSystemService(LocationManager::class.java))

    @Before fun allow() {
        shadowOf(app as Application).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACTIVITY_RECOGNITION, Manifest.permission.POST_NOTIFICATIONS,
        )
        gps.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    private fun open(tab: Tab) {
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[tab.ordinal].performClick()
        compose.waitForIdle()
    }

    private fun tap(text: String) { compose.onAllNodes(hasText(tr(text)) and hasClickAction()).onFirst().performClick(); compose.waitForIdle() }

    private fun gpsIs(on: Boolean, whenever: String) =
        assertEquals("GPS $whenever", on, compose.runOnUiThread { gps.getRequestLocationUpdateListeners().isNotEmpty() })

    private fun fix() {
        compose.runOnUiThread {
            gps.simulateLocation(Location(LocationManager.GPS_PROVIDER).apply {
                latitude = 52.0; longitude = 13.0; accuracy = 5f; time = 1_800_000_000_000L; elapsedRealtimeNanos = 1
            })
            shadowOf(Looper.getMainLooper()).idle()
        }
        compose.waitForIdle()
    }

    @Test fun `a run tab that was only opened leaves the GPS off`() {
        open(Tab.RUN)
        compose.onNodeWithText(tr("Treadmill run")).assertIsDisplayed()
        gpsIs(false, "on opening Run")
        tap("Run")
        gpsIs(true, "with Run picked")
        compose.onNodeWithText(tr("Searching GPS")).assertIsDisplayed()
        fix()
        compose.onNodeWithText(tr("GPS ready")).assertIsDisplayed()
        tap("Treadmill")
        gpsIs(false, "back on the treadmill")
        tap("Walk")
        gpsIs(true, "with Walk picked")
        compose.onNodeWithText(tr("Searching GPS")).assertIsDisplayed()

        open(Tab.CYCLING)
        gpsIs(false, "on opening Ride")
        open(Tab.RUN)
        compose.onNodeWithText(tr("Treadmill run")).assertIsDisplayed()
        gpsIs(false, "back on Run")
    }

    @Test fun `the ride tab opens on the trainer and finds the GPS outdoors`() {
        open(Tab.CYCLING)
        compose.onNodeWithText(tr("Trainer ride")).assertIsDisplayed()
        gpsIs(false, "on opening Ride")
        tap("Outdoor")
        gpsIs(true, "with Outdoor picked")
        fix()
        compose.onNodeWithText(tr("GPS ready")).assertIsDisplayed()

        // A neighbouring tab stays loaded, but the choice is forgotten all the same.
        open(Tab.RUN)
        gpsIs(false, "on Run")
        open(Tab.CYCLING)
        compose.onNodeWithText(tr("Trainer ride")).assertIsDisplayed()
        gpsIs(false, "back on Ride")

        // The start keeps the fix, and the ride shows it.
        tap("Outdoor")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(tr("Start")).performClick()
        compose.mainClock.advanceTimeBy(500)
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(500)
        val c = app.bikeRide.controller
        assertEquals("recording", true, c.isRecording)
        gpsIs(true, "during the ride")
        compose.runOnUiThread { c.discard() }
        compose.mainClock.advanceTimeBy(500)
        gpsIs(false, "after the ride")
    }

    @Test fun `locking the phone keeps the choice for a moment only`() {
        open(Tab.RUN)
        tap("Run")
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        gpsIs(false, "with the phone locked")
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        gpsIs(true, "after a moment")

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10))
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNodeWithText(tr("Treadmill run")).assertIsDisplayed()
        gpsIs(false, "after ten minutes away")
    }

    @Test fun `a pause turns the GPS off until the workout goes on`() {
        compose.mainClock.autoAdvance = false
        val run = app.run.controller
        compose.runOnUiThread { run.start(RunKind.OUTDOOR, RunGoal.Free) }
        gpsIs(true, "during the run")
        compose.runOnUiThread { run.pause() }
        gpsIs(false, "during the pause")
        compose.runOnUiThread { run.resume() }
        gpsIs(true, "after the pause")
        compose.runOnUiThread { run.discard() }
        gpsIs(false, "after the run")
    }

    /** The phone starts the app for its widgets every half hour, without anyone opening it. */
    @Test fun `a workout left behind does not turn the GPS on when the app starts again`() {
        compose.mainClock.autoAdvance = false
        val file = app.filesDir.resolve("run").apply { mkdirs() }
        val repo = RunRepository(file, file)
        fun leftBehind(motion: Motion, minutesAgo: Int): RunController {
            val at = System.currentTimeMillis() - minutesAgo * 60_000L
            val state = RunTracker.start("left", "Left", RunKind.OUTDOOR, RunGoal.Free, DistanceUnit.KM, at, autoPause = true, strideM = 1.0).state
            state.motion = motion
            repo.saveActive(RunJson.encodeLive(state))
            val settings = prefsSettings(app, "test.run", now = false)
            return RunController(app, repo, settings, Provenance("test", "1"), {}, {}, { emptyList() }, null, {})
        }
        for (motion in Motion.entries) {
            val c = compose.runOnUiThread<RunController> { leftBehind(motion, minutesAgo = 90) }
            gpsIs(false, "with a run left $motion")
            assertEquals("still there to finish", true, c.isRecording)
            compose.runOnUiThread { c.resume() }
            gpsIs(true, "once it goes on")
            compose.runOnUiThread { c.discard() }
            gpsIs(false, "once it is over")
        }
        // Closed for a moment while running: it goes on by itself.
        val c = compose.runOnUiThread<RunController> { leftBehind(Motion.MOVING, minutesAgo = 0) }
        gpsIs(true, "right after the app was closed")
        compose.runOnUiThread { c.discard() }
    }

    @Test fun `location turned off says so`() {
        gps.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        open(Tab.CYCLING)
        tap("Outdoor")
        compose.onNodeWithText(tr("GPS off")).assertIsDisplayed()
    }
}
