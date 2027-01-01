package app.fittrack.app

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.activity.compose.setContent
import app.fittrack.smarttrainer.android.ui.CoverRideView
import app.fittrack.smarttrainer.android.ui.RideScreen
import app.fittrack.smarttrainer.ride.RidePhase
import app.fittrack.smarttrainer.ride.RideState
import app.fittrack.smarttrainer.workout.UpcomingStep
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.ui.FitTheme
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.fittrack.plugin.tr
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Galaxy Z Flip cover screen: opening the app with a gym session running goes straight
 * to the session, and sets can be added and removed from the cover.
 * Runs at the size a real Flip 6 cover reported (about 480 x 460 dp at density 1.5).
 * With -Pscreenshots=<dir> it also saves cover-*.png there for a visual check.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w480dp-h460dp-hdpi")
class CoverScreenTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<FitTrackApp>()

    @After fun tearDown() { app.homeGym.controller.discard() }

    @Test
    fun opensRunningGymSessionAndEditsSets() {
        val gym = app.homeGym.controller
        gym.startEmpty()
        gym.addExercises(listOf("bench_press_bb"))
        val before = gym.active.value!!.exercises[0].sets.size

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            // The session is on screen without touching the tabs.
            compose.onNodeWithText(tr("Done")).assertExists()
            shot("cover-gym")

            // › past the last set reaches the set count, where sets are added and removed.
            repeat(before) { compose.onNodeWithText("›").performClick() }
            compose.onNodeWithContentDescription(tr("More {0}", tr("Sets"))).performClick()
            compose.onNodeWithContentDescription(tr("More {0}", tr("Sets"))).performClick()
            compose.waitForIdle()
            shot("cover-sets")
            check(gym.active.value!!.exercises[0].sets.size == before + 2)
            compose.onNodeWithContentDescription(tr("Less {0}", tr("Sets"))).performClick()
            compose.waitForIdle()
            check(gym.active.value!!.exercises[0].sets.size == before + 1)

            compose.onNodeWithText(tr("Summary")).performClick()
            compose.waitForIdle()
            shot("cover-summary")
            compose.onNodeWithText(tr("Close")).performClick()
            compose.waitForIdle()
        }
    }

    @Test
    fun holdingPlusOrMinusStepsSlowlyThenFaster() {
        val gym = app.homeGym.controller
        gym.startEmpty()
        gym.addExercises(listOf("bench_press_bb"))
        fun reps() = gym.active.value!!.exercises[0].sets[0].reps ?: 0
        fun sets() = gym.active.value!!.exercises[0].sets.size

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            val more = compose.onNodeWithContentDescription(tr("More {0}", tr("reps")))
            val less = compose.onNodeWithContentDescription(tr("Less {0}", tr("reps")))
            more.performClick()
            check(reps() == 1) { "a tap is one step, not ${reps()}" }

            more.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(1_500)
            val early = reps() - 1
            compose.mainClock.advanceTimeBy(1_500)
            compose.mainClock.advanceTimeBy(1_500)
            val before = reps()
            compose.mainClock.advanceTimeBy(1_500)
            val late = reps() - before
            check(early in 2..6 && late > 2 * early) { "steps in 1.5 s: $early at first, $late later" }
            val held = reps()
            more.performTouchInput { up() }
            compose.mainClock.advanceTimeBy(1_000)
            check(reps() == held) { "letting go changed $held to ${reps()}" }

            // Down to the limit, and the next tap still counts once.
            less.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(15_000)
            less.performTouchInput { up() }
            compose.waitForIdle()
            check(reps() == 0) { "held minus stopped at ${reps()}" }
            more.performClick()
            check(reps() == 1)

            // Sliding off the button ends the hold.
            more.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(1_000)
            more.performTouchInput { moveBy(Offset(0f, 400f)) }
            val left = reps()
            compose.mainClock.advanceTimeBy(1_000)
            more.performTouchInput { up() }
            compose.waitForIdle()
            check(left > 1 && reps() == left) { "went on from $left to ${reps()} off the button" }

            // The set count, where every step also moves the place in the session.
            repeat(sets()) { compose.onNodeWithText("›").performClick() }
            val moreSets = compose.onNodeWithContentDescription(tr("More {0}", tr("Sets")))
            val lessSets = compose.onNodeWithContentDescription(tr("Less {0}", tr("Sets")))
            val first = sets()
            moreSets.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(1_500)
            moreSets.performTouchInput { up() }
            compose.waitForIdle()
            check(sets() - first in 3..6) { "$first sets became ${sets()}" }
            lessSets.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(5_000)
            lessSets.performTouchInput { up() }
            compose.waitForIdle()
            check(sets() == 1) { "${sets()} sets left" }
        }
    }

    private val workout = Workout(
        "levels", "Levels", duration = 1800,
        phases = listOf(0 to 0.5, 300 to 0.75, 600 to 1.0, 780 to 0.6, 900 to 1.1, 1080 to 0.6, 1200 to 1.25, 1320 to 0.8, 1560 to 0.5).map { (at, ftp) -> Workout.Phase(at, ftp) },
    )

    /** A ride 16 minutes into [workout], or a free ride. */
    private fun rideState(workout: Workout?) = RideState(
        phase = RidePhase.RIDING, elapsedS = 960, workoutS = 960, powerW = 214, cadenceRpm = 88, maxCadenceRpm = 95, distanceM = 8200.0, heartRate = 151,
        targetW = 220, ftpW = 200, workout = workout, workoutName = workout?.name,
        upcoming = workout?.let { listOf(UpcomingStep(120, 1.1, 220, "")) }.orEmpty(), secondsToNextPhase = workout?.let { 120 },
    )

    private fun showRide(workout: Workout?, view: CoverRideView, name: String, check: () -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.onActivity { it.setContent { FitTheme { RideScreen(rideState(workout), false, true, null, {}, {}, {}, view) } } }
            compose.waitForIdle()
            shot(name)
            check()
            // Everything a rider needs is there without scrolling.
            listOf(tr("Raise target"), tr("Lower target")).forEach { compose.onNodeWithContentDescription(it).assertIsDisplayed() }
            // In pixels: the cover layout has a density of its own.
            fun SemanticsNodeInteraction.px() = fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }
            check(compose.onNodeWithText(tr("Finish")).px() <= compose.onRoot().px()) { "Finish is below the screen" }
        }
    }

    private fun levels() = compose.onNodeWithContentDescription(tr("Training levels"))

    private fun levelsAreShown() {
        levels().assertIsDisplayed()
        check(levels().getBoundsInRoot().height >= 60.dp)
        val watts = compose.onNodeWithText("220").getBoundsInRoot()
        check(watts.bottom <= levels().getBoundsInRoot().top && watts.left > compose.onRoot().getBoundsInRoot().right / 2) { "target is not in the top right corner: $watts" }
        compose.onNodeWithText(tr("next in {0}", "02:00")).assertIsDisplayed()
    }

    @Test fun rideShowsTheLevelsWithTheTargetInTheCorner() = showRide(workout, CoverRideView.LEVELS, "cover-ride-levels", ::levelsAreShown)

    /** The Flip's cover at a larger display size. */
    @Test
    @Config(qualifiers = "w340dp-h370dp-xhdpi")
    fun levelsFitALargerDisplaySize() = showRide(workout, CoverRideView.LEVELS, "cover-ride-levels-small", ::levelsAreShown)

    @Test fun rideShowsThePowerAndTheTimeToTheNextLevel() = showRide(workout, CoverRideView.TARGET, "cover-ride-target") {
        levels().assertDoesNotExist()
        compose.onNodeWithText(tr("next in {0}", "02:00")).assertIsDisplayed()
    }

    /** In the last level there is no next one: the time counts down to the end of the workout. */
    @Test
    fun theLastLevelCountsDownToTheEnd() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            val last = rideState(workout).copy(elapsedS = 1700, workoutS = 1700, secondsToNextPhase = null, upcoming = listOf(UpcomingStep(100, 0.5, 100, "")))
            s.onActivity { it.setContent { FitTheme { RideScreen(last, false, true, null, {}, {}, {}, CoverRideView.LEVELS) } } }
            compose.waitForIdle()
            shot("cover-ride-last-level")
            compose.onNodeWithText(tr("ends in {0}", "01:40")).assertIsDisplayed()
            fun SemanticsNodeInteraction.px() = fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }
            check(compose.onNodeWithText(tr("Finish")).px() <= compose.onRoot().px()) { "Finish is below the screen" }
        }
    }

    @Test fun aFreeRideHasNoLevelsToShow() = showRide(null, CoverRideView.LEVELS, "cover-ride-free") {
        levels().assertDoesNotExist()
        compose.onNodeWithText("220").assertIsDisplayed()
    }

    @Test
    fun theRideSettingsChooseWhatTheCoverShows() {
        val trainer = app.smartTrainer.controller
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription(tr("Ride")).performClick()
            compose.waitForIdle()
            compose.onNodeWithContentDescription(tr("Ride settings")).performClick()
            compose.waitForIdle()
            compose.onNodeWithText(tr("Training levels")).performScrollTo().performClick()
            compose.waitForIdle()
            compose.onNodeWithText(tr("Training levels")).assertIsSelected()
        }
        try {
            // Kept for the next start of the app, and used by the ride itself.
            trainer.startRide(workout)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription(tr("Training levels")).fetchSemanticsNodes().isNotEmpty() }
                shot("cover-ride-in-app")
                compose.onNodeWithText(tr("Finish")).assertIsDisplayed()
            }
        } finally {
            // To its very end: what is left would run after the test's Android is gone.
            runBlocking { trainer.stopRide().join() }
            trainer.clearRide()
        }
    }

    private fun shot(name: String) {
        val dir = System.getProperty("fittrack.screenshots")?.let(::File) ?: return
        dir.mkdirs()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
