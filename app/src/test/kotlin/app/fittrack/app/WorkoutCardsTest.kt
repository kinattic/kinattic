package app.fittrack.app

import android.app.Application
import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.fittrack.bikeride.BikeJson
import app.fittrack.bikeride.CompletedBikeRide
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.RoutineExercise
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.bikeride.BikeRides
import app.fittrack.homegym.export.GymRecords
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Provenance
import app.fittrack.run.RunRecords
import app.fittrack.plugin.TrackPoint
import app.fittrack.plugin.tr
import app.fittrack.run.CompletedRun
import app.fittrack.run.MadeRuns
import app.fittrack.run.PlanDraft
import app.fittrack.run.RunDraft
import app.fittrack.run.Plans
import app.fittrack.run.RunJson
import app.fittrack.run.RunKind
import app.fittrack.run.RunWorkouts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Finished workouts on the phone: a walk and an outdoor ride with a route, and a treadmill run without one. */
internal object SampleRoutes {
    /** Named like the app names a treadmill run, and unlike the title of the Run tab's start card. */
    val treadmillRun get() = tr("{0} treadmill run", java.time.DayOfWeek.MONDAY.getDisplayName(java.time.format.TextStyle.FULL, app.fittrack.plugin.I18n.locale))

    fun write(app: FitTrackApp) {
        val now = System.currentTimeMillis()
        fun route(start: Long) = (0..60).map { TrackPoint(start + it * 30_000L, 48.1 + it * 0.0002, 11.5 + (it % 20) * 0.0003, 510.0) }
        fun file(path: String, text: String) = File(app.filesDir, path).apply { parentFile!!.mkdirs(); writeText(text) }
        fun run(id: String, name: String, kind: RunKind, hoursAgo: Int, track: Boolean) {
            val start = now - hoursAgo * 3_600_000L
            file("run/runs/$id.json", RunJson.encodeRun(CompletedRun(id, name, kind, start, start + 1_800_000, 1800, 4200.0, 12.0, 210.0, EnergySource.ESTIMATE, track = if (track) route(start) else emptyList())))
        }
        run("walk", tr("Walk"), RunKind.WALK, 3, track = true)
        run("treadmill", treadmillRun, RunKind.TREADMILL, 30, track = false)
        val start = now - 50 * 3_600_000L
        file("bikeride/rides/ride.json", BikeJson.encodeRide(CompletedBikeRide("ride", tr("Outdoor ride"), start, start + 1_800_000, 1800, 11_000.0, 40.0, 38.0, 260.0, EnergySource.ESTIMATE, track = route(start))))
    }
}

/** Every sport page: the same cards with share and star on the outside, Favorites first and finished workouts last. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class WorkoutCardsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun open(tab: Tab) {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[tab.ordinal].performClick()
        compose.waitForIdle()
    }

    /** The provider remembers the folders of the test before, which are gone. */
    @Suppress("UNCHECKED_CAST")
    @Before fun forgetFolders() = (androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null) as MutableMap<String, Any>).clear()

    @After fun close() { scenario?.close() }

    /** The list of the tab on screen; the tabs beside it exist too. */
    private val list get() = compose.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).let { n ->
        n[n.fetchSemanticsNodes().indexOfFirst { it.positionInRoot.x in 0f..100f }]
    }
    private fun scrollTo(text: String) { list.performScrollToNode(hasText(text)); compose.waitForIdle() }
    private fun top(text: String) = compose.onAllNodesWithText(text)[0].fetchSemanticsNode().positionInRoot.y

    /** What went to the share sheet, past the questions about permissions; null when nothing did. */
    @Suppress("DEPRECATION")
    private fun sent(): Intent? {
        compose.waitForIdle()
        return generateSequence { shadowOf(app as Application).nextStartedActivity }.firstOrNull { it.action == Intent.ACTION_CHOOSER }?.getParcelableExtra(Intent.EXTRA_INTENT)
    }

    /** The lowest button called [name] on the tab on screen. */
    private fun tapLast(name: String) = compose.onAllNodesWithContentDescription(name).let { n ->
        n[n.fetchSemanticsNodes().withIndex().filter { it.value.positionInRoot.x in 0f..1200f }.maxBy { it.value.positionInRoot.y }.index].performClick()
    }

    private fun routine() = Routine("r1", "Push day", listOf(RoutineExercise("bench_press_bb", 120, List(4) { SetEntry(60.0, 8) }), RoutineExercise("plank", 60, listOf(SetEntry(durationS = 60)))))

    @Test fun routineOpensStarsAndShares() {
        app.homeGym.controller.saveRoutine(routine())
        open(Tab.GYM)
        scrollTo(tr("Tap the star on any workout to keep it here."))
        scrollTo("Push day")
        tapLast(tr("Add to favorites"))
        compose.waitForIdle()
        assertEquals(setOf("r1"), app.homeGym.controller.favorites.ids.value)
        // Kept for the next start, in the plugin's own settings.
        assertEquals("r1", app.getSharedPreferences("plugin.${app.homeGym.manifest.id}", 0).getString("favorite_routines", null))
        scrollTo(tr("Favorites"))
        compose.onAllNodesWithText("Push day")[0].assertIsDisplayed()

        tapLast(tr("Share"))
        assertTrue(sent()!!.clipData!!.description.label.endsWith(".fittrack"))

        // A tap anywhere else on the card shows what is in the routine, ready to change or start.
        compose.onAllNodesWithText("Push day")[0].performClick()
        val c = app.homeGym.controller
        compose.onNodeWithText(c.catalog.value["bench_press_bb"]!!.name).assertExists()
        compose.onNodeWithText("60 kg", substring = true).assertExists()
        compose.onNodeWithText(tr("Start workout")).assertExists()

        // A change can be saved, and is not lost without asking.
        scrollTo(tr("Routine name"))
        compose.mainClock.autoAdvance = false
        fun step() = repeat(4) { compose.mainClock.advanceTimeBy(250); shadowOf(android.os.Looper.getMainLooper()).idle() }
        compose.onNodeWithText(tr("Routine name")).performTextInput("New ")
        step()
        compose.onNodeWithText(tr("Start workout")).assertDoesNotExist()
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }; step()
        compose.onNodeWithText(tr("Discard your changes?")).assertExists()
        compose.onNodeWithText(tr("Keep editing")).performClick(); step()
        compose.onNodeWithText(tr("Save")).performClick(); step()
        assertTrue(c.routines.value.single { it.id == "r1" }.name.contains("New "))
        compose.onNodeWithText(tr("Start workout")).assertExists()
    }

    @Test fun playStartsTheRoutine() {
        app.homeGym.controller.saveRoutine(routine())
        open(Tab.GYM)
        scrollTo("Push day")
        // Editing is on the open routine only.
        assertTrue(compose.onAllNodesWithText(tr("Edit")).fetchSemanticsNodes().isEmpty())
        compose.mainClock.autoAdvance = false
        tapLast(tr("Start"))
        assertEquals("r1", app.homeGym.controller.active.value?.routineId)
        compose.runOnUiThread { app.homeGym.controller.discard() }
        compose.mainClock.advanceTimeBy(1_000)
    }

    @Test fun runsAndPlansHaveFavorites() {
        val easy = RunWorkouts["easy-30"]!!
        val c = app.run.controller
        val planned = Plans.all.first()
        open(Tab.RUN)
        scrollTo(tr("Tap the star on any workout to keep it here."))
        scrollTo(easy.name)
        compose.runOnUiThread { c.favoriteRuns.toggle(easy.id); c.favoriteRuns.toggle(planned.workouts.first().id); c.favoritePlans.toggle(planned.id) }
        scrollTo(tr("Favorites"))
        compose.onAllNodesWithText(tr("Tap the star on any workout to keep it here.")).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        compose.onAllNodesWithText(planned.name)[0].assertIsDisplayed()
        // A run inside a plan can be a favorite as well.
        scrollTo(planned.workouts.first().name)
        compose.runOnUiThread { c.favoritePlans.toggle(planned.id) }
        assertTrue(c.favoritePlans.ids.value.isEmpty())
    }

    @Test fun aRouteIsSharedAfterSayingWhatItShows() {
        SampleRoutes.write(app)
        app.onCreate()
        open(Tab.RUN)
        scrollTo(tr("Recent runs and walks"))
        scrollTo(SampleRoutes.treadmillRun)
        assertTrue("finished runs come after the workouts", top(tr("Recent runs and walks")) < top(SampleRoutes.treadmillRun))
        // The treadmill run has no route, so the last share button belongs to the walk.
        tapLast(tr("Share"))
        compose.waitForIdle()
        assertNull("nothing leaves before the answer", sent())
        compose.onNodeWithText(tr("Share the route?")).assertExists()
        compose.onAllNodesWithText(tr("Share")).let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        val sent = sent()!!
        assertEquals("application/gpx+xml", sent.type)
        assertTrue(sent.clipData!!.description.label.contains("walk"))
    }

    @Test fun outdoorRidesShareTheirRoute() {
        SampleRoutes.write(app)
        app.onCreate()
        open(Tab.CYCLING)
        scrollTo(tr("Recent outdoor rides"))
        scrollTo(tr("Outdoor ride"))
        tapLast(tr("Share"))
        compose.waitForIdle()
        compose.onNodeWithText(tr("Share the route?")).assertExists()
        compose.onAllNodesWithText(tr("Share")).let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        assertEquals("application/gpx+xml", sent()!!.type)
    }

    /** What the plugins handed to the app when these workouts were recorded. */
    private fun records() {
        kotlinx.coroutines.runBlocking { app.records.awaitLoaded() }
        fun by(id: String) = Provenance(id, "1")
        app.records.appendAll(
            app.run.controller.history.value.flatMap { RunRecords.toRecords(it, by(app.run.manifest.id)) } +
                app.bikeRide.controller.history.value.flatMap { BikeRides.toRecords(it, by(app.bikeRide.manifest.id)) } +
                app.homeGym.controller.history.value.flatMap { GymRecords.toRecords(it, by(app.homeGym.manifest.id)) },
        )
    }

    /** Taps the trash can, which has to be at the top right beside [title], says no once, then deletes. */
    private fun deleteFromItsPage(title: String, label: String = tr("Delete workout"), question: String = tr("Delete {0}?", title), stillThere: () -> Boolean) {
        val trash = compose.onNodeWithContentDescription(label)
        val at = trash.fetchSemanticsNode().boundsInRoot
        val screen = app.resources.displayMetrics
        assertTrue("top right: $at", at.top < screen.heightPixels / 5 && at.right > screen.widthPixels * 0.9)
        trash.performClick()
        compose.onNodeWithText(question).assertExists()
        compose.onNodeWithText(tr("Cancel")).performClick()
        assertTrue(stillThere())
        trash.performClick()
        compose.onNodeWithText(tr("Delete")).performClick()
        compose.waitForIdle()
        assertTrue("deleted", !stillThere())
        compose.onNodeWithContentDescription(label).assertDoesNotExist()
    }

    /** What the user made is deleted at the top right as well, never at the bottom of its page. */
    @Test fun aRoutineIsDeletedAtTheTopRight() {
        val c = app.homeGym.controller
        c.saveRoutine(routine())
        open(Tab.GYM)
        scrollTo("Push day")
        compose.onAllNodesWithText("Push day")[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText(tr("Delete routine")).assertDoesNotExist()
        deleteFromItsPage("Push day", tr("Delete routine"), tr("Delete \"{0}\"?", "Push day")) { c.routines.value.any { it.id == "r1" } }
    }

    @Test fun anOwnTrainingPlanIsDeletedAtTheTopRight() {
        val id = MadeRuns.save(PlanDraft("Autumn", weeks = listOf(listOf(RunWorkouts["easy-30"]!!.copy(id = "")))))
        open(Tab.RUN)
        scrollTo("Autumn")
        compose.onAllNodesWithText("Autumn")[0].performClick()
        compose.waitForIdle()
        deleteFromItsPage("Autumn", tr("Delete training plan"), tr("Delete \"{0}\"?", "Autumn")) { MadeRuns.plan(id) != null }
    }

    /** The sheet of a run has the trash can after its star, and asks before the run goes. */
    @Test fun anOwnRunIsDeletedFromItsSheet() {
        val id = MadeRuns.save(RunDraft.starter().copy(name = "Track night"))
        open(Tab.RUN)
        scrollTo("Track night")
        compose.onAllNodesWithText("Track night")[0].performClick()
        compose.waitForIdle()
        val trash = compose.onNodeWithContentDescription(tr("Delete workout"))
        assertTrue(trash.fetchSemanticsNode().boundsInRoot.right > app.resources.displayMetrics.widthPixels * 0.9)
        trash.performClick()
        compose.onNodeWithText(tr("Delete \"{0}\"?", "Track night")).assertExists()
        assertTrue(MadeRuns.run(id) != null)
        compose.onNodeWithText(tr("Delete")).performClick()
        compose.waitForIdle()
        assertNull(MadeRuns.run(id))
        compose.onNodeWithContentDescription(tr("Delete workout")).assertDoesNotExist()
    }

    @Test fun aRunIsDeletedFromItsPage() {
        SampleRoutes.write(app)
        app.onCreate()
        records()
        open(Tab.RUN)
        scrollTo(SampleRoutes.treadmillRun)
        compose.onAllNodesWithText(SampleRoutes.treadmillRun).let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        deleteFromItsPage(SampleRoutes.treadmillRun) { app.run.controller.history.value.any { it.id == "treadmill" } }
        assertEquals(listOf("walk"), app.run.controller.history.value.map { it.id })
    }

    @Test fun anOutdoorRideIsDeletedFromItsPage() {
        SampleRoutes.write(app)
        app.onCreate()
        records()
        open(Tab.CYCLING)
        scrollTo(tr("Recent outdoor rides"))
        scrollTo(tr("Outdoor ride"))
        compose.onAllNodesWithText(tr("Outdoor ride")).let { n -> n[n.fetchSemanticsNodes().withIndex().maxBy { it.value.positionInRoot.y }.index] }.performClick()
        deleteFromItsPage(tr("Outdoor ride")) { app.bikeRide.controller.history.value.isNotEmpty() }
    }

    @Test fun aGymWorkoutIsDeletedFromItsPage() {
        val now = System.currentTimeMillis()
        File(app.filesDir, "homegym/history/w1.json").apply { parentFile!!.mkdirs() }
            .writeText(CompletedWorkout.toJson(CompletedWorkout("w1", "Leg day", null, now - 7_200_000, now - 3_600_000, 75.0, emptyList(), 300.0, 220.0)))
        app.onCreate()
        records()
        open(Tab.GYM)
        scrollTo("Leg day")
        compose.onAllNodesWithText("Leg day")[0].performClick()
        deleteFromItsPage("Leg day") { app.homeGym.controller.history.value.isNotEmpty() }
    }
}
