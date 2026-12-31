package app.fittrack.app

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import app.fittrack.homegym.android.ui.ActiveWorkoutScreen
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.RoutineExercise
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.plugin.tr
import app.fittrack.ui.FitTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Typing the sets of a gym workout, on a narrow phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h860dp-xxhdpi")
class GymSetFieldsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val gym get() = ApplicationProvider.getApplicationContext<FitTrackApp>().homeGym.controller
    private val fields get() = compose.onAllNodes(hasSetTextAction())
    private val time get() = gym.active.value!!.exercises[0].sets[0].durationS

    @Before fun startWorkout() {
        gym.startRoutine(Routine("r", "Core", listOf(
            RoutineExercise("plank", 60, listOf(SetEntry())),
            RoutineExercise("bench_press_bb", 60, listOf(SetEntry(102.5, 8))),
        )))
        compose.runOnUiThread {
            compose.activity.setContent {
                val workout by gym.active.collectAsState()
                FitTheme { workout?.let { ActiveWorkoutScreen(it, gym, gym.catalog.value, emptyList(), gym.settings.value, onAddExercises = {}) } }
            }
        }
        compose.waitForIdle()
    }

    @After fun tearDown() = gym.discard()

    private fun shown() = fields[1].fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun type(text: String) { fields[1].performTextInput(text); compose.waitForIdle() }

    @Test fun theColonComesByItself() {
        type("4"); assertEquals("0:04", shown()); assertEquals(4, time)
        type("5"); assertEquals("0:45", shown()); assertEquals(45, time)
        type("0"); assertEquals("4:50", shown()); assertEquals(290, time)
        fields[1].performTextReplacement("1230"); compose.waitForIdle()
        assertEquals("12:30", shown()); assertEquals(750, time)
        fields[1].performTextClearance(); compose.waitForIdle()
        assertEquals("", shown()); assertEquals(null, time)
    }

    @Test fun ninetySecondsBecomeMinutesOnLeaving() {
        type("90"); assertEquals("0:90", shown()); assertEquals(90, time)
        fields[0].performClick(); compose.waitForIdle()
        assertEquals("1:30", shown()); assertEquals(90, time)
    }

    @Test fun everyBoxIsOneLineHigh() {
        assertEquals(1, heights().size)
        type("1230"); assertEquals(1, heights().size)
        shot("gym-set-fields")
    }

    private fun heights() = fields.fetchSemanticsNodes().map { it.size.height }.toSet()

    @Test fun theCaloriesLabelIsWhole() {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(tr("Active kcal").uppercase(), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        assertFalse(results.single().hasVisualOverflow)
    }

    private fun shot(name: String) {
        val dir = System.getProperty("fittrack.screenshots")?.let(::File) ?: return
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
