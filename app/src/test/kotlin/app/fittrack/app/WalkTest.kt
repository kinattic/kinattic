package app.fittrack.app

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.fittrack.plugin.tr
import app.fittrack.run.RunKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A walk starts from the Run tab, next to outdoor and treadmill, and follows GPS. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class WalkTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun walkStartsFromTheRunTab() {
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        shadowOf(app as Application).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACTIVITY_RECOGNITION, Manifest.permission.POST_NOTIFICATIONS,
        )
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[Tab.RUN.ordinal].performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(tr("Walk"))[0].performClick()
        compose.onNodeWithText(tr("START A WALK")).assertIsDisplayed()
        compose.onNodeWithText(tr("Free training")).assertIsDisplayed()

        // The recording ticks every second and never goes idle, so the clock goes by hand from here.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(tr("Start")).performClick()
        compose.mainClock.advanceTimeBy(500)
        // The answer about permissions arrives with the next message of the main thread.
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(500)
        val c = app.run.controller
        assertEquals(RunKind.WALK, c.active.value?.kind)
        assertTrue("A walk needs GPS", c.isOutdoorActive)
        assertEquals(tr("Walk"), app.run.ongoing.value?.title)

        compose.runOnUiThread { c.pause() }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText(tr("Finish")).performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText(tr("Finish walk?")).assertExists()
        compose.runOnUiThread { c.discard() }
    }
}
