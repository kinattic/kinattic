package app.fittrack.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.activity.compose.setContent
import app.fittrack.smarttrainer.android.ui.RideWorkoutSheet
import app.fittrack.smarttrainer.android.ui.kind
import app.fittrack.plugin.tr
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.ui.FitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The time chosen on an opened trainer workout is the one that is ridden. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class WorkoutTimeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val workout = Workout(
        "w", "Short intervals", duration = 900,
        phases = listOf(Workout.Phase(0, 0.5), Workout.Phase(300, 1.05), Workout.Phase(480, 0.55), Workout.Phase(600, 1.05), Workout.Phase(780, 0.5)),
    )
    private var started: Workout? = null

    @Before fun open() {
        compose.runOnUiThread { compose.activity.setContent {
            FitTheme {
                RideWorkoutSheet(
                    workout, workout.kind(), 200, ready = true, favorite = false, onToggleFavorite = {}, onShare = { error("not shared here") },
                    onEdit = null, onDelete = null, onDismiss = {}, onStart = { started = it }, onDevices = {},
                )
            }
        } }
        compose.waitForIdle()
    }

    private fun tap(text: String) { compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle() }
    private fun tapIcon(name: String) { compose.onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle() }

    @Test fun startsAsWrittenUnlessChanged() {
        tap(tr("Start workout"))
        assertSame(workout, started)
    }

    @Test fun aChosenTimeStretchesEveryInterval() {
        tap("45 min")
        compose.onNodeWithText(tr("Every interval lasts {0} times as long, at the same power. The saved workout stays as it is.", "3")).assertExists()
        System.getProperty("fittrack.screenshots")?.let { dir ->
            File(dir).mkdirs()
            val picture = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
            File(dir, "workout-time.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        tap(tr("Start workout"))
        assertEquals(workout.scaledTo(2700), started)
        assertEquals(listOf(0, 900, 1440, 1800, 2340), started!!.phases.map { it.start })
    }

    @Test fun everyMinuteCanBeReached() {
        tap("45 min")
        tapIcon(tr("One minute less"))
        tap(tr("Start workout"))
        assertEquals(44 * 60, started!!.duration)
        tap(tr("Original"))
        tapIcon(tr("One minute more"))
        tapIcon(tr("One minute less"))
        tap(tr("Start workout"))
        assertSame(workout, started)
    }
}
