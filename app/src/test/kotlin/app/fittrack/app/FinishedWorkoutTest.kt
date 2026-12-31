package app.fittrack.app

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.fittrack.app.shell.FinishedWorkout
import app.fittrack.app.shell.Shell
import app.fittrack.bikeride.BikeRides
import app.fittrack.bikeride.BikeSplit
import app.fittrack.bikeride.CompletedBikeRide
import app.fittrack.bikeride.android.BikeRidePlugin
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.homegym.catalog.MuscleGroup
import app.fittrack.homegym.export.GymRecords
import app.fittrack.homegym.workout.CompletedExercise
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SensorTrace
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.TrackPoint
import app.fittrack.plugin.tr
import app.fittrack.run.CompletedRun
import app.fittrack.run.RunKind
import app.fittrack.run.RunRecords
import app.fittrack.run.Split
import app.fittrack.run.android.RunPlugin
import app.fittrack.shared.DistSample
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitTheme
import app.fittrack.ui.LocalShareContent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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

/** Puts a finished workout in the history of a sport's controller, as if it had been recorded. */
@Suppress("UNCHECKED_CAST")
internal fun putInHistory(controller: Any, workout: Any) {
    val history = controller.javaClass.getDeclaredField("_history").apply { isAccessible = true }.get(controller) as MutableStateFlow<List<Any>>
    history.value = listOf(workout) + history.value
}

/** Every sport shows a finished workout on the same page, with its charts on it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class FinishedWorkoutTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp
    private val start = System.currentTimeMillis() - 7_200_000

    private fun strap(minutes: Int) = SensorTrace("AA", "HRM 200", Metric.HEART_RATE, (0..minutes * 12).map { SeriesRecord.Point(start + it * 5_000L, 128 + 22 * sin(it / 9.0)) })
    private fun route(minutes: Int) = (0..minutes * 2).map { TrackPoint(start + it * 30_000L, 48.1 + it * 0.0007, 11.5 + 0.004 * sin(it / 6.0), 510.0 + it) }
    private fun samples(minutes: Int, kmh: Double) = (0..minutes * 6).map { DistSample(start + it * 10_000L, it * 10.0 * (kmh + sin(it / 50.0)) / 3.6, it * 10.0) }

    private fun gym(id: String = "gym"): CompletedWorkout {
        val catalog = app.homeGym.controller.catalog.value
        fun exercise(id: String, vararg sets: SetEntry) = catalog[id]!!.let { CompletedExercise(id, it.name, MuscleGroup.CHEST, it.met, sets.toList()) }
        fun reps(s: Int) = SetEntry(60.0, 10, done = true, completedAtMs = start + s * 1000L)
        fun held(s: Int) = SetEntry(durationS = 60, done = true, completedAtMs = start + s * 1000L)
        return CompletedWorkout(
            id, "Back, biceps and core", null, start, start + 900_000, 80.0,
            listOf(exercise("bench_press_bb", reps(60), reps(150)), exercise("plank", held(300), held(420)), exercise("curl_db", reps(560))),
            120.0, 95.0, 128, 150, EnergySource.HEART_RATE, sensors = listOf(strap(15)),
        )
    }

    private fun by(plugin: String, kind: String? = null) = Provenance(plugin, "1", deviceKind = kind)

    /** Puts a workout of every sport on the phone, as its plugin saves it, and answers their record ids by title. */
    private fun everySport(): Map<String, String> {
        runBlocking { app.records.awaitLoaded() }
        val gym = gym()
        val run = CompletedRun(
            "run", "Morning run", RunKind.OUTDOOR, start, start + 1_800_000, 1700, 5000.0, 42.0, 310.0, EnergySource.HEART_RATE, 141, 163, 168, 4700,
            splits = (1..5).map { Split(it, 1000.0, 330.0 + it * 5, 8.0, 140 + it) }, track = route(30), samples = samples(30, 10.5), sensors = listOf(strap(30)),
        )
        val ride = CompletedBikeRide(
            "outdoor", "Outdoor ride", start, start + 1_800_000, 1750, 12_000.0, 90.0, 41.0, 280.0, EnergySource.HEART_RATE, 135, 158,
            splits = (1..2).map { BikeSplit(it, 5000.0, 740.0, 24.3, 137) }, track = route(30), samples = samples(30, 24.0), sensors = listOf(strap(30)),
        )
        putInHistory(app.homeGym.controller, gym); putInHistory(app.run.controller, run); putInHistory(app.bikeRide.controller, ride)
        val trainer = SampleRide.add(app, start)
        app.smartTrainer.store.save(Activity(trainer.id, trainer.title, "KICKR CORE", startEpochMs = start, endEpochMs = trainer.endEpochMs, activeSeconds = trainer.activeSeconds, distanceM = 18_600.0, ftpW = 200, points = emptyList()))
        app.records.appendAll(GymRecords.toRecords(gym, by(HomeGymPlugin.ID)) + RunRecords.toRecords(run, by(RunPlugin.ID)) + BikeRides.toRecords(ride, by(BikeRidePlugin.ID)))
        app.records.appendAll(listOf(
            SessionRecord(by(HealthConnectPlugin.ID, Provenance.KIND_AGGREGATOR), "hc-ex-7~1", ActivityType.WALKING, "Walk from the band", start - 9_000_000, start - 7_200_000, 1800, mapOf(Metric.DISTANCE to 2100.0, Metric.ACTIVE_ENERGY_BURNED to 90.0)),
            SessionRecord(by("app.fittrack.manual"), "logged", ActivityType.OTHER, "Climbing", start - 20_000_000, start - 16_400_000, 3600, mapOf(Metric.ACTIVE_ENERGY_BURNED to 400.0)),
        ))
        return mapOf(gym.name to gym.id, run.name to run.recordId, ride.name to ride.recordId, trainer.title to trainer.id, "Walk from the band" to "hc-ex-7~1", "Climbing" to "logged")
    }

    private fun there(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes()
    private fun place(text: String) = there(text).first().boundsInRoot

    /** A screen as high as the longest page, so everything on it is laid out. */
    @Config(qualifiers = "w400dp-h3000dp-mdpi")
    @Test fun everySportHasTheSamePage() {
        val workouts = everySport()
        val shell = Shell(app, Navigator(Tab.DASHBOARD), FileSharing(compose.activity), MutableStateFlow(null))
        var shown by mutableStateOf("")
        compose.runOnUiThread { compose.activity.setContent { FitTheme { CompositionLocalProvider(LocalShareContent provides {}) {
            Surface(Modifier.fillMaxSize(), color = FitColors.Background) { key(shown) { if (shown.isNotEmpty()) FinishedWorkout(shell, shown) {} } }
        } } } }
        val left = HashSet<Float>()
        workouts.forEach { (title, id) ->
            shown = id
            compose.waitUntil(10_000) { there(title).isNotEmpty() && (id == "logged" || id.startsWith("hc") || there(tr("Heart rate")).isNotEmpty()) }
            compose.waitForIdle()
            shot("finished-" + id.substringBefore('~'))
            left += place(title).left
            assertEquals(title, 1, compose.onAllNodesWithContentDescription(tr("Delete workout")).fetchSemanticsNodes().size)
            // The same three numbers first, whatever the sport.
            listOf("Time", "Active", "Avg HR").forEach { assertTrue("$title: $it", there(tr(it).uppercase()).isNotEmpty()) }
            assertTrue(title, place(tr("Time").uppercase()).top > place(title).bottom)
            if (id == "logged" || id.startsWith("hc")) return@forEach
            assertEquals("$title: share", 1, compose.onAllNodesWithContentDescription(tr("Share")).fetchSemanticsNodes().size)
            // The made-up trainer ride doesn't say what its calories rest on.
            val measured = there(tr("How this was measured")).firstOrNull()?.boundsInRoot?.top ?: place(tr("Recorded by the band at the same time")).top
            val chart = compose.onNode(SampleRide.chartOf(tr("Heart rate"))).fetchSemanticsNode().boundsInRoot
            assertTrue(title, measured > place(tr("Time").uppercase()).bottom && chart.top > measured)
            // What only one sport has comes below the charts.
            listOf("Rest between exercises", "Splits").flatMap { there(tr(it)) }.forEach { assertTrue(title, it.boundsInRoot.top > chart.bottom) }
        }
        assertEquals("titles start at one margin", 1, left.size)
    }

    /** The gym's own list leads to the same page, charts included, and back returns to the list. */
    @Test fun aGymWorkoutOpenedOnTheGymTabHasItsCharts() {
        everySport()
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[Tab.GYM.ordinal].performClick()
        compose.waitForIdle()
        scrollTo("Back, biceps and core")
        compose.onAllNodesWithText("Back, biceps and core").let { it[it.fetchSemanticsNodes().indexOfFirst { n -> n.positionInRoot.x in 0f..1200f }] }.performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(SampleRide.chartOf(tr("Heart rate"))).fetchSemanticsNodes().isNotEmpty() }
        val names = app.homeGym.controller.catalog.value
        scrollTo(tr("Rest between exercises"))
        compose.onNodeWithText("${names["bench_press_bb"]!!.name} → ${names["plank"]!!.name}").assertExists()
        compose.onNodeWithText("1:30").assertExists()
        compose.onNodeWithText(tr("Average {0} · total {1}", "1:40", "3:20")).assertExists()
        scrollTo(tr("Save as routine"))
        compose.onNodeWithText(tr("Save as routine")).performClick()
        assertTrue(app.homeGym.controller.routines.value.any { it.name == "Back, biceps and core" && it.exercises.size == 3 })

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertTrue(there(tr("Workout history")).isNotEmpty())
    }

    /** One finished just now says so and closes with Done. */
    @Test fun aWorkoutJustFinishedEndsWithDone() {
        val c = app.homeGym.controller
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[Tab.GYM.ordinal].performClick()
        compose.runOnUiThread { c.startEmpty(); c.addExercises(listOf("plank")); c.toggleSet(0, 0); assertTrue(c.finish()) }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(tr("Workout complete").uppercase(), substring = true)).fetchSemanticsNodes().isNotEmpty() }
        scrollTo(tr("Done"))
        compose.onNodeWithText(tr("Done")).performClick()
        compose.waitForIdle()
        assertEquals(null, c.lastFinished.value)
        assertTrue(compose.onAllNodes(hasText(tr("Workout complete").uppercase(), substring = true)).fetchSemanticsNodes().isEmpty())
    }

    private fun scrollTo(text: String) {
        val lists = compose.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        lists[lists.fetchSemanticsNodes().indexOfFirst { it.positionInRoot.x in 0f..100f }].performScrollToNode(hasText(text))
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        val dir = System.getProperty("fittrack.screenshots") ?: return
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
