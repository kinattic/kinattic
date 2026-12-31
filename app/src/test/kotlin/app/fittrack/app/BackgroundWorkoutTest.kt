package app.fittrack.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.fittrack.plugin.tr
import app.fittrack.smarttrainer.ride.RidePhase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowPowerManager
import java.io.File

/** A workout goes on while the person looks at the rest of the app, and is one tap away. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class BackgroundWorkoutTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val trainer get() = app.smartTrainer.controller

    @After fun tearDown() {
        app.homeGym.controller.discard()
        trainer.stopRide()
        waitUntil { trainer.ride.value.let { it == null || it.phase == RidePhase.FINISHED } }
        trainer.clearRide()
    }

    private fun waitUntil(what: () -> Boolean) = compose.waitUntil(10_000) { what() }

    private fun tab(t: Tab) =
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[t.ordinal]

    private fun assertSelected(t: Tab) {
        compose.waitForIdle()
        tab(t).assert(isSelected())
    }

    private fun back() {
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    /** Starts a trainer ride from the Ride tab, which then shows it. */
    private fun ride() {
        tab(Tab.CYCLING).performClick()
        trainer.startRide(null)
        waitUntil { app.isBusy(app.smartTrainer.manifest.id) && compose.onAllNodesWithText(tr("Finish")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun assertOnRide() {
        assertSelected(Tab.CYCLING)
        compose.onNodeWithContentDescription(tr("Raise target")).assertIsDisplayed()
    }

    @Test
    fun trainerRideGoesOnWhileHomeIsOpen() {
        ride()
        assertOnRide()
        compose.onAllNodesWithText(tr("In progress")).assertCountEquals(0)
        shot("ride")

        back()
        assertSelected(Tab.DASHBOARD)
        compose.onNodeWithText(tr("In progress")).assertIsDisplayed()
        shot("home")
        val before = trainer.ride.value!!.elapsedS
        waitUntil { trainer.ride.value!!.elapsedS >= before + 2 }
        assertEquals(RidePhase.RIDING, trainer.ride.value!!.phase)

        compose.onNodeWithText(tr("In progress")).performClick()
        assertOnRide()
        // Back returns to the page the bar was tapped on.
        back()
        assertSelected(Tab.DASHBOARD)
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun theBarIsOnSettingsPagesToo() {
        ride()
        tab(Tab.DASHBOARD).performClick()
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(tr("In progress")).performClick()
        assertOnRide()
    }

    @Test
    fun gymSessionShowsTheBarAndReopens() {
        compose.runOnUiThread { app.homeGym.controller.startEmpty() }
        compose.waitForIdle()
        compose.onNodeWithText(tr("In progress")).performClick()
        assertSelected(Tab.GYM)
        compose.onAllNodesWithText(tr("In progress")).assertCountEquals(0)
        tab(Tab.NUTRITION).performClick()
        compose.onNodeWithText(tr("In progress")).assertIsDisplayed()
    }

    @Test
    fun openingTheAppAgainGoesToTheRide() {
        ride()
        tab(Tab.NUTRITION).performClick()
        assertSelected(Tab.NUTRITION)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        assertEquals(RidePhase.RIDING, trainer.ride.value!!.phase)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        assertOnRide()
    }

    @Test
    fun thePhoneStaysAwakeOnlyDuringTheWorkout() {
        ride()
        waitUntil { ShadowPowerManager.getLatestWakeLock()?.isHeld == true }
        trainer.stopRide()
        waitUntil { ShadowPowerManager.getLatestWakeLock()?.isHeld == false }
    }

    private fun shot(name: String) {
        val dir = System.getProperty("fittrack.screenshots")?.let(::File) ?: return
        dir.mkdirs()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "background-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
