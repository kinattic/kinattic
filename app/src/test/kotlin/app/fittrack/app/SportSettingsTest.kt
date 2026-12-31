package app.fittrack.app

import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import app.fittrack.homegym.workout.WeightUnit
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.tr
import app.fittrack.ui.BodyWeightSetting
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitTheme
import androidx.compose.foundation.layout.Column
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sport settings apply right away, and body weight always follows the newest weigh-in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class SportSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<FitTrackApp>()

    private fun weighIns() = app.records.live.value.filterIsInstance<SampleRecord>().filter { it.metric == Metric.BODY_WEIGHT }
    private fun weighIn(kg: Double, at: Long) = app.records.append(SampleRecord(Provenance("test", "1", null, "scale"), Metric.BODY_WEIGHT, at, kg))

    @Test
    fun ridesAndGymUseTheNewestWeighIn() {
        val rides = app.smartTrainer.controller
        assertEquals("no weigh-in yet: the stored weight", 70.0, rides.rideSettings().riderWeightKg, 0.0)
        val now = System.currentTimeMillis()
        weighIn(79.6, now)
        weighIn(90.0, now - 86_400_000L)
        compose.waitUntil(5_000) { weighIns().size == 2 }
        assertEquals(79.6, rides.rideSettings().riderWeightKg, 0.0)
        assertEquals(79.6, app.homeGym.controller.bodyWeightKg(), 0.0)
    }

    @Test
    fun changingOtherGymSettingsLogsNoWeighIn() {
        weighIn(79.6, System.currentTimeMillis() - 1000)
        compose.waitUntil(5_000) { weighIns().size == 1 }
        compose.onNodeWithContentDescription(tr("Gym")).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(tr("Gym settings")).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(tr("Show pounds")).performClick()
        compose.onNodeWithContentDescription(tr("Rest countdown sound")).performClick()
        compose.waitForIdle()
        val s = app.homeGym.controller.settings.value
        assertEquals(WeightUnit.LB, s.unit)
        assertEquals(false, s.restSound)
        assertEquals(1, weighIns().size)
    }

    @Test
    fun movingTheWeightLogsOnlyAfterTheButton() {
        val logged = mutableListOf<Double>()
        compose.runOnUiThread { compose.activity.setContent { FitTheme { Column { BodyWeightSetting(79.6, "kg", 1.0, FitColors.Strength) { logged += it } } } } }
        compose.onNodeWithContentDescription(tr("Body weight")).performSemanticsAction(SemanticsActions.SetProgress) { it(81.04f) }
        compose.waitForIdle()
        assertTrue(logged.isEmpty())
        compose.onNodeWithText(tr("Log {0} as a weigh-in", "81.0 kg")).performClick()
        compose.waitForIdle()
        assertEquals(listOf(81.0), logged)
        compose.onNodeWithText(tr("Log {0} as a weigh-in", "81.0 kg")).assertDoesNotExist()
    }
}
