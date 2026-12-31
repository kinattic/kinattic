package app.fittrack.app

import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import app.fittrack.app.ui.LogActivityDialog
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The "Log activity" form on Home, on its own (a text field dialog over the full app never goes
 * idle under Robolectric, the food dialog included).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class LogActivityDialogTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun open(weightKg: Double?): () -> SessionRecord? {
        var saved: SessionRecord? = null
        compose.runOnUiThread { compose.activity.setContent { LogActivityDialog(weightKg, onSave = { saved = it }, onDismiss = {}) } }
        return { saved }
    }

    @Test fun soccerUsesTheEstimateAndCountsAsRunning() {
        val saved = open(80.0)
        compose.onNodeWithText(tr("Save")).performClick()
        val r = assertNotNull(saved()).let { saved()!! }
        assertEquals("Soccer", r.title)
        assertEquals(ActivityType.RUNNING, r.activity)
        assertEquals(3600L, r.activeSeconds)
        // (7 MET - 1) x 80 kg x 1 h
        assertEquals(480.0, r.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 0.0)
    }

    @Test fun typedCaloriesAndDurationWin() {
        val saved = open(null)
        compose.onAllNodesWithText(tr("Swimming"))[0].performClick()
        compose.onNodeWithText(tr("Duration (min)")).performTextReplacement("45")
        compose.onNodeWithText(tr("Calories burnt (kcal)")).performTextReplacement("390")
        compose.onNodeWithText(tr("Save")).performClick()
        val r = saved()!!
        assertEquals("Swimming", r.title)
        assertEquals(ActivityType.SWIMMING, r.activity)
        assertEquals(45 * 60L, r.activeSeconds)
        assertEquals(390.0, r.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 0.0)
    }
}
