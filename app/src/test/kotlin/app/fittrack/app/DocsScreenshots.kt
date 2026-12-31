package app.fittrack.app

import kotlinx.coroutines.flow.MutableStateFlow
import app.fittrack.phone.android.PhoneState
import android.Manifest
import android.app.Application
import app.fittrack.app.plugins.HostContext
import app.fittrack.app.ui.PluginSwitches
import app.fittrack.phone.android.PhonePlugin
import app.fittrack.phone.android.StepRecording
import app.fittrack.phone.android.StepSpan
import app.fittrack.phone.android.ui.PhoneScreen
import app.fittrack.plugin.HostState
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf
import app.fittrack.app.plugins.SportRoutes
import app.fittrack.smarttrainer.android.WorkoutLibrary
import app.fittrack.app.ui.UpdateReportDialog
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.PluginConformance
import app.fittrack.pluginkit.PluginSections
import app.fittrack.ui.Appearance
import app.fittrack.ui.ThemeMode
import app.fittrack.pluginkit.SportSession
import app.fittrack.plugin.tr

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.longClick
import androidx.test.core.app.ApplicationProvider
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.plugin.EnergySource
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.homegym.export.GymRecords
import app.fittrack.smarttrainer.export.ActivityRecords
import app.fittrack.app.shell.FinishedWorkout
import app.fittrack.app.shell.Shell
import app.fittrack.homegym.catalog.MuscleGroup
import app.fittrack.homegym.workout.CompletedExercise
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.RoutineExercise
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.shared.health.WatchContent
import app.fittrack.shared.health.WatchMinute
import app.fittrack.shared.health.WatchStore
import app.fittrack.nutrition.Meal
import app.fittrack.nutrition.Nutrients
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.run.MadeRuns
import app.fittrack.run.PlanDraft
import app.fittrack.run.RunDraft
import app.fittrack.run.RunWorkouts
import app.fittrack.run.android.RunPlugin
import app.fittrack.scale.android.ScalePlugin
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.ride.TrackPoint as RidePoint
import app.fittrack.smarttrainer.workout.RideDraft
import app.fittrack.smarttrainer.workout.RideStep
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.fittrack.app.plugins.LiveSports
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.SensorTrace
import app.fittrack.plugin.SeriesRecord
import app.fittrack.pluginkit.LiveState
import app.fittrack.pluginkit.Tally
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fittrack.app.plugins.LiveSnapshot
import app.fittrack.app.shell.WorkoutCharts
import app.fittrack.app.ui.LiveSportCard
import app.fittrack.shared.health.WorkoutTrack
import app.fittrack.shared.BandHeartRate
import app.fittrack.pluginkit.BandReplay
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.TrackPoint
import app.fittrack.app.ui.StartSportDialog
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.SensorReading
import app.fittrack.pluginkit.LiveBody
import app.fittrack.pluginkit.LiveSport
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitTheme
import androidx.compose.material3.Surface
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.sin

/**
 * Renders the screenshots used by the user guide (docs/) and the quick start video, with a
 * month of made-up sample data. Skipped unless run with `-Pscreenshots=<output dir>`:
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*DocsScreenshots*' -Pscreenshots=$PWD/docs/images
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
open class DocsScreenshots {
    /** Subfolder for a translated run; empty for the English docs images. */
    protected open val folder = ""

    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    /** The pictures are in the dark look; -Ptheme=light renders all of them in the other one, to check it. */
    @Before fun look() { Appearance.mode = if (System.getProperty("fittrack.theme") == "light") ThemeMode.LIGHT else ThemeMode.DARK }

    private val outDir get() = System.getProperty("fittrack.screenshots")?.let { File(it, folder) }

    @Test
    fun captureGuideScreens() {
        val outDir = outDir
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()

        shot("home")
        scroll(); shot("home-week")
        scroll(); shot("home-weight")
        repeat(8) { compose.onRoot().performTouchInput { swipeDown(startY = bottom * 0.2f, endY = bottom * 0.9f, durationMillis = 200) } }
        settle()

        tab(Tab.PLANNER); shot("plan")
        tab(Tab.CYCLING); shot("ride")
        scroll(); shot("ride-workouts")
        tab(Tab.RUN); shot("run")
        scroll(); shot("run-plans")
        scrollTo(tr("START A RUN")); compose.onAllNodesWithText(tr("Walk"))[0].performClick(); settle(); shot("run-walk")
        tab(Tab.GYM); shot("train")
        scroll(); shot("train-routines")
        tab(Tab.NUTRITION); shot("food")
        compose.onAllNodesWithText(tr("Goals & body"))[0].performClick()
        settle(); shot("food-goals")
        scroll(); shot("food-goals-more")
        tab(Tab.HISTORY); shot("history")
        scroll(); shot("history-more")

        tab(Tab.DASHBOARD)
        ApplicationProvider.getApplicationContext<FitTrackApp>().sensors.hub.pair("C0:11:22:33:44:55", "Polar H10", setOf(SensorKind.HEART_RATE))
        // Robolectric's phone has no step counter, real ones do.
        ApplicationProvider.getApplicationContext<FitTrackApp>().phone.controller.let { phone ->
            @Suppress("UNCHECKED_CAST")
            val state = phone.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(phone) as MutableStateFlow<PhoneState>
            state.value = state.value.copy(hasCounter = true)
        }
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        settle(); shot("settings")
        scroll(); shot("settings-more")
        page("Pair a device"); shot("sources"); up()
        page("Backup"); shot("sources-backup"); up()

        compose.activity.onBackPressedDispatcher.onBackPressed()
        settle()
        tab(Tab.CYCLING)
        compose.onAllNodesWithText(tr("Devices"))[0].performClick()
        settle(); shot("devices")
    }

    /** The theme picker, and Home once it is on light. */
    @Test fun lightTheme() {
        val outDir = outDir
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        settle(); page("Look and language")
        compose.onNodeWithText(tr("Light theme")).performClick()
        settle(); shot("settings-theme")
        tab(Tab.DASHBOARD); shot("home-light")
    }

    // Settings sheets, one test each (a fresh app): their text fields keep animating, so after
    // opening one the clock is stepped by hand and the sheet's window is drawn over the screen.
    @Test fun settingsGym() {
        settings(Tab.GYM, "Gym settings", "settings-gym")
        compose.onNodeWithText(tr("Search sources")).performSemanticsAction(SemanticsActions.OnClick)
        repeat(3) { step() }
        layeredShot("search-sources")
    }
    @Test fun settingsFood() = settings(Tab.NUTRITION, "Food settings", "settings-food")
    @Test fun settingsPlanner() {
        settings(Tab.PLANNER, "Assistant settings", "settings-planner")
        compose.onAllNodes(hasScrollAction()).let { n -> n[n.fetchSemanticsNodes().size - 1] }.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 2900f) }; step()
        layeredShot("settings-planner-2")
    }

    /** All data with a band and a strap side by side, a source's own page, a day of it and one recording. */
    @Test fun collectedData() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        seed(app)
        installBand()
        val zone = ZoneId.systemDefault()
        fun at(daysAgo: Long, hour: Int, minute: Int = 0) = LocalDate.now(zone).minusDays(daysAgo).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
        val band = Provenance("app.fittrack.source.huaweiband", "1", "Huawei Band 4 Pro", Provenance.KIND_AGGREGATOR)
        val run = Provenance(RunPlugin.ID, "1", "phone", "gps")
        fun beat(i: Int) = 128.0 + 22 * sin(i / 90.0) + 3 * sin(i / 4.0)
        for (d in 27L downTo 1L) {
            app.records.append(SampleRecord(band, Metric.HEART_RATE_AVG, at(d, 0), 70.0 + d % 5, "hb-hravg-$d"))
            app.records.append(SampleRecord(band, Metric.HEART_RATE_MIN, at(d, 0), 50.0 + d % 4, "hb-hrmin-$d"))
            app.records.append(SampleRecord(band, Metric.HEART_RATE_MAX, at(d, 0), 150.0 + d % 9, "hb-hrmax-$d"))
            app.records.append(SampleRecord(band, Metric.STEPS, at(d, 0), 7600.0 + d * 931 % 4100, "hb-steps-$d"))
            if (d % 4 == 1L) {
                app.records.append(SeriesRecord(run.copy(device = "Polar H10", deviceKind = "ble_sensor"), Metric.HEART_RATE, (0 until 540).map { SeriesRecord.Point(at(d, 18) + it * 5000L, beat(it) + d % 7) }))
                app.records.append(SessionRecord(run, "strap-$d", ActivityType.RUNNING, tr("Easy run"), at(d, 18), at(d, 18, 45), 2700, mapOf(Metric.DISTANCE to 7400.0, Metric.ACTIVE_ENERGY_BURNED to 505.0)))
            }
        }
        // What the band keeps by the minute.
        WatchStore(File(app.filesDir, "huaweiband")).add(WatchContent(minutes = (0 until 1440).map { m ->
            val sleeping = m < 400 || m > 1390
            val running = m in 1080..1125
            WatchMinute(at(1, 0) / 1000 + m * 60L, steps = if (sleeping) 0 else if (running) 160 else if (m % 90 < 12) 70 else 0,
                heartRate = (if (sleeping) 54 else if (running) beat((m - 1080) * 12).toInt() + 2 else 74 + (9 * sin(m / 37.0)).toInt()) + m % 3)
        }))
        fun wait(text: String) = compose.waitUntil(20_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
        settle()
        compose.onNodeWithContentDescription(tr("Settings")).performClick(); settle(); scrollTo(tr("All data"))
        compose.onAllNodesWithText(tr("All data"))[0].performClick(); wait(tr("Latest values")); settle()
        shot("data-all")
        scrollTo(tr("Tap a source to hide or show it.")); shot("data-all-chart")
        scrollTo(tr("Day by day"))
        compose.onAllNodesWithText(tr("Easy run"), substring = true)[0].performClick(); wait(tr("Whole day")); settle()
        shot("data-day")
        scrollTo(tr("Easy run"))
        compose.onAllNodesWithText(tr("Easy run"))[0].performClick(); wait(tr("Workout")); settle()
        layeredShot("data-reading")
        compose.onNodeWithText(tr("Close")).performClick(); settle()
        back(); scrollTo(tr("By source"))
        // The names wrap onto rows of chips under it.
        scrollTo(tr("Huawei band"))
        compose.onAllNodesWithText(tr("Huawei band"))[0].performClick(); wait(tr("Open {0}", tr("Huawei band"))); settle()
        shot("data-source")
        compose.onAllNodesWithText(tr("Steps"))[0].performClick(); settle()
        scrollTo(tr("Day by day")); shot("data-source-steps")
    }

    private fun installBand() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        ContentLibrary.install(ContentPack.parse(File(root, "plugins/examples/huawei-band.fittrack").readText()))
    }

    /** The page of a Huawei band before one is paired. */
    @Test fun huaweiBand() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        installBand(); settle()
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        settle(); page("Pair a device"); scrollTo(tr("Huawei band"))
        compose.onAllNodesWithText(tr("Huawei band"))[0].performClick()
        settle(); shot("huawei-band-pair")
    }

    /** The question behind "Attach photo or file", over the Plan tab. */
    @Test fun attachMenu() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        seed(app)
        org.robolectric.Shadows.shadowOf(app.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY, true)
        settle()
        tab(Tab.PLANNER)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(tr("Attach photo or file")).performClick()
        step(); layeredShot("attach-menu")
    }

    /** What is being said in [voiceInput]. */
    protected open val spokenRequest = "Three runs and two gym sessions a week, and vegetarian meals"

    /** Dictating a request on the Plan tab. */
    @Test fun voiceInput() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        seed(app)
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        org.robolectric.shadows.ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        settle()
        tab(Tab.PLANNER)
        compose.onNodeWithContentDescription(tr("Speak instead of typing")).performClick()
        settle()
        val recognizer = org.robolectric.Shadows.shadowOf(org.robolectric.shadows.ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        compose.runOnUiThread {
            recognizer.triggerSupportResult(android.speech.RecognitionSupport.Builder().setInstalledOnDeviceLanguages(listOf("en-US", "es-US", "de-DE")).build())
            recognizer.triggerOnReadyForSpeech(android.os.Bundle())
            recognizer.triggerOnRmsChanged(5f)
            recognizer.triggerOnPartialResults(android.os.Bundle().apply {
                putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(spokenRequest))
            })
        }
        settle(); shot("voice-input")
    }

    /** The page of a trainer ride with the band's heart rate: a chart per value, a moment picked in them, and all in one chart. */
    @Test fun workoutCharts() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        SampleRide.add(app, System.currentTimeMillis() - 2 * 3_600_000)
        settle(); scrollTo(SampleRide.TITLE)
        compose.onAllNodesWithText(SampleRide.TITLE)[0].performClick()
        settle(); settle()
        layeredShot("workout-charts")
        val chart = compose.onAllNodes(SampleRide.chartOf(tr("Power")))[0]
        chart.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.3f, centerY)); moveTo(androidx.compose.ui.geometry.Offset(width * 0.545f, centerY)); up() }
        settle(); layeredShot("workout-charts-moment")
        compose.onAllNodesWithText(tr("Show averages"))[0].performClick()
        compose.onAllNodesWithText(tr("One chart"))[0].performClick()
        settle()
        compose.onAllNodes(hasScrollToNodeAction() and androidx.compose.ui.test.hasAnyDescendant(hasText(tr("One chart")))).let { it[it.fetchSemanticsNodes().size - 1] }.performScrollToNode(hasText(tr("Each line is stretched over its own range: compare the shapes, not the heights.")))
        settle(); layeredShot("workout-charts-together")
    }

    /** A run a strap, the phone and a band recorded together: what its numbers rest on, and its route. */
    @Test fun workoutMeasured() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        val start = System.currentTimeMillis() - 3 * 3_600_000L
        val end = start + 2_700_000L
        val run = Provenance(RunPlugin.ID, "1", "phone", "gps")
        val band = tr("Band ({0})", "Huawei Band 4 Pro")
        fun beat(s: Int) = 146.0 + 14 * sin(s / 420.0) + 3 * sin(s / 35.0) - 40 * kotlin.math.exp(-s / 90.0)
        app.records.appendAll(listOf(
            SeriesRecord(run.copy(device = "Polar H10", deviceKind = "ble_sensor"), Metric.HEART_RATE, (0..2700 step 5).map { SeriesRecord.Point(start + it * 1000L, beat(it)) }),
            SeriesRecord(run, Metric.SPEED, (0..2700 step 10).map { SeriesRecord.Point(start + it * 1000L, 9.9 + 0.8 * sin(it / 160.0)) }),
            SessionRecord(run, "sample-run", ActivityType.RUNNING, tr("Easy run"), start, end, 2700,
                mapOf(Metric.DISTANCE to 7420.0, Metric.ACTIVE_ENERGY_BURNED to 498.0, Metric.HEART_RATE_AVG to 145.0),
                tags = mapOf(EnergySource.TAG to EnergySource.HEART_RATE, EnergySource.DISTANCE_TAG to band, EnergySource.DEVICES_TAG to "Polar H10, $band")),
            SessionRecord(Provenance(HealthConnectPlugin.ID, "1", "Health Connect", Provenance.KIND_AGGREGATOR), "hc-ex-run~1", ActivityType.RUNNING, "Running",
                start + 15_000, end, 2685, emptyMap(), tags = mapOf("source" to "nodomain.freeyourgadget.gadgetbridge", "track" to "route")),
        ))
        app.plugin<HealthConnectPlugin>().controller.tracks.save(WorkoutTrack("run", points = (0..270).map { i ->
            val a = i / 270.0 * 2 * Math.PI
            WorkoutTrack.Point(start + i * 10_000L, 48.1 + 0.0052 * sin(a) + 0.0011 * sin(3 * a), 11.5 + 0.0105 * kotlin.math.cos(a) + 0.0012 * sin(5 * a))
        }))
        settle(); scrollTo(tr("Easy run"))
        compose.onAllNodesWithText(tr("Easy run"))[0].performClick()
        settle(); settle(); layeredShot("workout-measured")
    }

    /** A card held and dragged over the others on Home. */
    @Test fun dragCard() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        val at = compose.onAllNodesWithText(tr("Balance"), ignoreCase = true)[0].fetchSemanticsNode().boundsInRoot.center
        val root = compose.onRoot()
        root.performTouchInput { down(at); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100); move() }
        root.performTouchInput { repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, 26f)) } }
        compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle()
        shot("home-drag")
        root.performTouchInput { up() }
    }

    /** The ride editor, as opened from a ride in the ride settings, with one step open. */
    @Test fun rideEditor() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        val steps = RideDraft.starter(tr("Warm up"), tr("Cool down")).steps.toMutableList().apply { add(2, RideStep.Steady(600, 85)) }
        WorkoutLibrary(ApplicationProvider.getApplicationContext()).saveMade(RideDraft(tr("Threshold") + " 4 × 4", "", steps))
        settings(Tab.CYCLING, "Ride settings", "settings-ride")
        fun tap(text: String) { compose.onAllNodesWithText(text)[0].performSemanticsAction(SemanticsActions.OnClick); step() }
        tap(tr("Threshold") + " 4 × 4"); layeredShot("ride-editor")
        tap(tr("Intervals"))
        compose.onAllNodes(hasScrollAction()).let { n -> n[n.fetchSemanticsNodes().size - 1] }.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1500f) }
        step(); layeredShot("ride-editor-step")
    }

    /** A routine opened from its card, and finished runs with the question before a route is shared. */
    @Test fun workoutCards() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        SampleRoutes.write(app)
        app.onCreate()
        look() // starting the app again reads the theme setting
        seed(app)
        compose.activityRule.scenario.recreate()
        settle()
        tab(Tab.CYCLING); scrollTo(tr("Recent trainer rides")); scroll(); scroll(); shot("ride-recent")
        tab(Tab.RUN); scrollTo(tr("Recent runs and walks")); scroll(); scroll(); shot("run-recent")
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithContentDescription(tr("Share")).let { n ->
            n[n.fetchSemanticsNodes().withIndex().filter { it.value.positionInRoot.x in 0f..1200f }.maxBy { it.value.positionInRoot.y }.index]
        }.performClick()
        step(); layeredShot("share-route")
        compose.onNodeWithText(tr("Cancel")).performClick(); step()
        compose.mainClock.autoAdvance = true
        tab(Tab.GYM); scrollTo(food("Upper body"))
        compose.onAllNodesWithText(food("Upper body"))[0].performClick()
        settle(); shot("train-routine")
    }

    /** The run editor and the training plan editor, as opened from the run settings. */
    @Test fun runEditors() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        val easy = RunWorkouts["easy-30"]!!
        val fast = RunWorkouts["intervals-5x1k"]!!
        val long = RunWorkouts["long-60"]!!
        val id = MadeRuns.save(RunDraft.from(fast).copy(description = ""))
        val week = listOf(easy, MadeRuns.run(id)!!, long).map { it.copy(id = "") }
        val plan = "10K"
        MadeRuns.save(PlanDraft(plan, "", "Intermediate", listOf(week, week, listOf(week[0]))))
        settings(Tab.RUN, "Run settings", "settings-run")
        fun tap(text: String) { compose.onAllNodesWithText(text).let { n -> n[n.fetchSemanticsNodes().size - 1] }.performSemanticsAction(SemanticsActions.OnClick); step() }
        fun back() { compose.runOnUiThread { (org.robolectric.shadows.ShadowDialog.getShownDialogs().last { it.isShowing } as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }; step() }
        fun scrollPage(by: Float) { compose.onAllNodes(hasScrollAction()).let { n -> n[n.fetchSemanticsNodes().size - 1] }.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }; step() }
        tap(plan); layeredShot("plan-editor")
        tap(tr("+ Add a run")); layeredShot("plan-editor-pick"); back(); back()
        tap(fast.name); layeredShot("run-editor")
        tap(tr("Intervals")); scrollPage(1300f); layeredShot("run-editor-step")
    }

    /** The search in the settings, and the setting it leads to. */
    @Test fun settingsSearch() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        settle(); shot("settings")
        compose.onNodeWithContentDescription(tr("Search all settings")).performClick(); settle()
        val word = when (app.fittrack.plugin.I18n.activeTag) { "de" -> "Sprache"; "es-419" -> "voz"; else -> "voice" }
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput(word); settle(); shot("settings-search")
        compose.onNodeWithText(tr("Voice feedback")).performClick()
        repeat(4) { compose.waitForIdle(); Thread.sleep(250) }
        layeredShot("settings-found")
    }

    /** A trainer workout opened to ride it in another time. */
    @Test fun rideTime() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        val name = if (folder == "de") "Sweet Spot 3x10" else "Sweet spot 3x10"
        tab(Tab.CYCLING); scrollTo(name)
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithText(name)[0].performClick(); step()
        compose.onNodeWithText("45 min").performSemanticsAction(SemanticsActions.OnClick); step()
        layeredShot("ride-time")
        val chart = compose.onNodeWithContentDescription(tr("Power levels"))
        chart.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.2f, centerY)); moveTo(androidx.compose.ui.geometry.Offset(width * 0.3f, centerY)); moveTo(androidx.compose.ui.geometry.Offset(width * 0.38f, centerY)); up() }
        step(); layeredShot("ride-levels")
    }

    /** Two finished workouts picked on Home, to delete them together. */
    @Test fun pickedWorkouts() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        scrollTo(tr("Recent activity")); scroll()
        compose.onAllNodesWithText(tr("Easy run"))[0].performTouchInput { longClick() }
        settle()
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))[0].performClick()
        settle(); shot("home-pick")
    }

    /** The end of a gym workout, with the rest between its exercises. */
    @Test fun gymRest() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val catalog = ApplicationProvider.getApplicationContext<FitTrackApp>().homeGym.controller.catalog.value
        val start = LocalDate.now().atTime(18, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun exercise(id: String, muscle: MuscleGroup, kg: Double, vararg doneAtS: Int) = catalog[id]!!.let { e ->
            CompletedExercise(id, e.name, muscle, e.met, doneAtS.map { SetEntry(kg, 10, done = true, completedAtMs = start + it * 1000L) })
        }
        val workout = CompletedWorkout(
            "docs", food("Upper body"), null, start, start + 1_500_000, 81.6,
            listOf(
                exercise("bench_press_bb", MuscleGroup.CHEST, 60.0, 60, 190, 325), exercise("lat_pulldown", MuscleGroup.BACK, 55.0, 470, 600, 730),
                exercise("ohp_bb", MuscleGroup.SHOULDERS, 35.0, 890, 1010, 1130), exercise("curl_db", MuscleGroup.BICEPS, 12.5, 1255, 1365, 1470),
            ),
            178.0, 141.0,
        )
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        putInHistory(app.homeGym.controller, workout)
        app.records.appendAll(GymRecords.toRecords(workout, Provenance(HomeGymPlugin.ID, "1")))
        finished(app, workout.id)
        settle(); scrollTo(tr("Rest between exercises")); shot("train-rest")
    }

    /** The page of a workout that was completed just now. */
    private fun finished(app: FitTrackApp, id: String) {
        val shell = Shell(app, Navigator(Tab.DASHBOARD), FileSharing(app), MutableStateFlow(null))
        compose.runOnUiThread { compose.activity.setContent { FitTheme { Surface(Modifier.fillMaxSize(), color = FitColors.Background) { FinishedWorkout(shell, id, finished = true) {} } } } }
    }

    /** The page of the phone as a step counter, with a week of steps and three walks. */
    @Test fun phoneSteps() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        app.nutrition.setProfile(ProfileRecord.Sex.MALE, 1985, 180.0, 1.35)
        app.nutrition.logWeight(81.6, System.currentTimeMillis())
        shadowOf(app as Application).grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        // Errands of a few minutes each day, and a walk of its own on some.
        val spans = (0L..5L).flatMap { d ->
            fun walked(hour: Int, minutes: Int, perMinute: Int) = today.minusDays(d).atTime(hour, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().let { from ->
                (0 until minutes).map { StepSpan(from + it * 60_000L, from + it * 60_000L + 59_999, perMinute) }
            }
            (0..5).flatMap { walked(it, 5, 62 + ((d * 17 + it * 11) % 40).toInt()) } + if (d % 2 == 1L) walked(18, 27 + (d * 9).toInt(), 108) else emptyList()
        }.filter { it.toMs < now }
        val recording = object : StepRecording {
            override fun supported() = true
            override fun available() = true
            override suspend fun read(fromMs: Long, toMs: Long) = spans.filter { it.toMs > fromMs && it.fromMs < toMs }
        }
        val plugin = PhonePlugin(app, recording)
        plugin.attach(HostContext(app, plugin.manifest, app.records, app.sensors.hub, app.planner.assist, app.exchange) {})
        try {
            // Read last six days ago.
            val since = now - 6 * 86_400_000L
            File(app.noBackupFilesDir, "phone-recorded.txt").writeText("$since,$since")
            plugin.onHostState(HostState(enabled = true, visible = false))
            runBlocking { plugin.controller.collect(); plugin.controller.collect() }
            compose.runOnUiThread { compose.activity.setContent { FitTheme { Surface(Modifier.fillMaxSize(), color = FitColors.Background) { PhoneScreen(plugin, app.records.live) { PluginSwitches(app, listOf(PhonePlugin.ID)) } } } } }
            settle(); shot("phone-steps")
        } finally { plugin.close() }
    }

    /** A finished trainer ride about to be saved as a workout. */
    @Test fun rideToWorkout() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val start = LocalDate.now().atTime(18, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val targets = listOf(300 to 100, 300 to 170, 180 to 120, 300 to 190, 180 to 120, 240 to 210, 300 to 90).flatMap { (s, w) -> List(s) { w } }
        val ride = Activity(
            "docs-ride", "Indoor ride", "KICKR CORE", startEpochMs = start, endEpochMs = start + targets.size * 1000L, activeSeconds = targets.size.toLong(), distanceM = 14_800.0, ftpW = 200,
            points = targets.mapIndexed { i, w -> RidePoint(start + i * 1000L, targets[(i - 4).coerceAtLeast(0)] + (6 * sin(i * 0.9)).toInt(), 88, 30.0, i * 8.2, targetW = w) },
        )
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        app.smartTrainer.store.save(ride)
        app.records.appendAll(ActivityRecords.toRecords(ride, Provenance(SmartTrainerPlugin.ID, "1", "KICKR CORE", "smart_trainer")))
        finished(app, ride.id)
        settle(); scrollTo(tr("Save as workout"))
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(tr("Save as workout")).performSemanticsAction(SemanticsActions.OnClick)
        repeat(3) { step() }
        layeredShot("ride-save")
    }

    /** The exercise list searched by muscle and equipment. */
    @Test fun exerciseSearch() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        tab(Tab.GYM); scrollTo(food("Upper body"))
        compose.onAllNodesWithText(food("Upper body"))[0].performClick(); settle()
        compose.onNodeWithText(tr("+ Add exercises")).performClick(); settle()
        val words = when (folder) { "de" -> "Trapez Kettlebell"; "es" -> "trapecio kettlebell"; else -> "traps kettlebell" }
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput(words); settle(); shot("train-exercises")
    }

    /** A weigh-in in the history with the clothes taken off. */
    @Test fun weighedWithClothes() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        scrollTo(tr("Weight"))
        compose.onAllNodesWithText(tr("History ›"))[0].performClick(); settle()
        val weighIn = hasText("%.1f".format(app.fittrack.plugin.I18n.locale, 81.6), substring = true) and hasClickAction()
        val page = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        compose.onAllNodes(page)[0].performScrollToNode(weighIn)
        compose.onAllNodes(weighIn)[0].performClick(); settle()
        compose.onAllNodesWithContentDescription(tr("Weighed with clothes on"))[0].performScrollTo().performClick(); settle()
        compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.6f, durationMillis = 400) }
        settle(); shot("weigh-in-clothes")
    }

    /** The pop-up after an app update, with one plugin that was made for a newer version. */
    @Test fun afterAnUpdate() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        seed(app)
        settle()
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        fun example(name: String) = File(root, "plugins/examples/$name.fittrack").readText()
        val newer = example("thermometer").replaceFirst(Regex("\"api\"\\s*:\\s*\\d+"), "\"api\": ${PluginSections.API + 1}")
        // Both as an earlier version had installed them, past today's checks.
        ContentLibrary.start(app.filesDir, mayInstall = {})
        listOf(example("tennis"), newer).forEach { ContentLibrary.install(ContentPack.parse(it)) }
        prefsNamed(app, UpdateCheck.PREFS).putString(UpdateCheck.KEY_SEEN, """{"code":499,"name":"0.1.274"}""")
        val before = UpdateCheck(app, UpdateCheck.Version(500, "0.1.275"))
        before.rememberVersionBefore()
        ContentLibrary.start(app.filesDir, PluginConformance::require, before.refused.value.keys)
        before.run()
        compose.runOnUiThread { compose.activity.setContent { FitTheme { Surface(Modifier.fillMaxSize(), color = FitColors.Background) { UpdateReportDialog(before) } } } }
        settle(); layeredShot("app-updated")
    }

    /** The Help card at the end of the settings page and the user guide inside the app. */
    @Test fun userGuideInApp() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        settle(); scrollTo(tr("Quick start"));
        compose.onAllNodesWithText(tr("User guide"))[0].performClick()
        // Section 16 in whatever language the guide shows in.
        val section16 = (app.fittrack.content.LanguagePack.doc("user-guide.md")?.first ?: "## 16. How plugins work")
            .lines().first { it.startsWith("## 16.") }.removePrefix("## ")
        settle(); scrollTo(section16); shot("guide-in-app")
        compose.onNodeWithContentDescription(tr("Search the help")).performClick(); settle()
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput(tr("Weight")); settle(); shot("guide-search")
    }

    /** Plugin switches, content packs, a share button and the preview of an opened .fittrack file. */
    @Test fun pluginsAndSharing() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        settle(); page("Plugins"); shot("plugins")
        scrollTo(tr("Add from a .fittrack file")); scroll(); shot("plugins-packs")
        compose.onAllNodesWithContentDescription(tr("Details"))[0].performClick(); settle(); shot("plugins-pack-open")
        repeat(2) { compose.activity.onBackPressedDispatcher.onBackPressed(); settle() }

        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val uri = android.net.Uri.parse("content://files/example")
        org.robolectric.Shadows.shadowOf(compose.activity.contentResolver)
            .registerInputStream(uri, File(root, "docs/examples/Back and triceps.fittrack").inputStream())
        compose.runOnUiThread {
            val launch = compose.activity.intent
            MainActivity::class.java.getDeclaredMethod("onNewIntent", android.content.Intent::class.java).apply { isAccessible = true }
                .invoke(compose.activity, android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
            compose.activity.intent = launch
        }
        settle(); layeredShot("open-shared-file")
        compose.onAllNodesWithText(tr("Add"))[0].performClick()
        settle(); scroll(); shot("shared-routine")
    }

    /** The example language pack: preview with its coverage, the offer to switch, and the language picker. */
    @Test fun languagePack() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val uri = android.net.Uri.parse("content://files/language")
        org.robolectric.Shadows.shadowOf(compose.activity.contentResolver)
            .registerInputStream(uri, File(root, "docs/examples/portugues-brasil.fittrack").inputStream())
        compose.runOnUiThread {
            val launch = compose.activity.intent
            MainActivity::class.java.getDeclaredMethod("onNewIntent", android.content.Intent::class.java).apply { isAccessible = true }
                .invoke(compose.activity, android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
            compose.activity.intent = launch
        }
        settle(); settle(); layeredShot("language-pack-install")
        compose.onAllNodesWithText(tr("Install"))[0].performClick()
        settle(); layeredShot("language-pack-switch")
        compose.onAllNodesWithText(tr("Later"))[0].performClick(); settle()
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        settle(); page("Look and language"); scrollTo(tr("Add a language pack")); shot("language-picker")
    }

    /** The two example plugins, installed: preview, Home cards, pages and a refused one. */
    @Test fun installedPlugins() {
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        seed(app)
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        fun text(name: String) = File(root, "plugins/examples/$name.fittrack").readText()
        fun open(text: String, name: String) {
            val uri = android.net.Uri.parse("content://files/$name")
            org.robolectric.Shadows.shadowOf(compose.activity.contentResolver).registerInputStream(uri, text.byteInputStream())
            compose.runOnUiThread {
                val launch = compose.activity.intent
                MainActivity::class.java.getDeclaredMethod("onNewIntent", android.content.Intent::class.java).apply { isAccessible = true }
                    .invoke(compose.activity, android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
                compose.activity.intent = launch
            }
            settle(); settle()
        }
        open(text("tennis").replace("/ 60)", "/ 6)"), "broken"); layeredShot("plugin-refused")
        compose.onAllNodesWithText(tr("Close"))[0].performClick(); settle()
        open(text("thermometer"), "thermometer"); layeredShot("plugin-install")
        compose.onAllNodesWithText(tr("Install"))[0].performClick(); settle(); compose.onAllNodesWithText(tr("Close"))[0].performClick(); settle()
        open(text("tennis"), "tennis")
        compose.onAllNodesWithText(tr("Install"))[0].performClick(); settle(); compose.onAllNodesWithText(tr("Close"))[0].performClick(); settle()

        val now = System.currentTimeMillis()
        val tennis = InstalledPlugins.sports.items.single()
        compose.runOnUiThread { listOf(tennis.provenanceId, InstalledPlugins.devices.items.single().provenanceId, HomeGymPlugin.ID).forEach { app.homeCards.set(it, true) } }
        listOf(1 to "singles", 5 to "doubles", 12 to "singles", 19 to "practice").forEach { (days, how) ->
            val s = SportSession(75, 80.0, inputs = mapOf("met" to how, "breaks" to "10"))
            app.logActivity(tennis.record("tennis-$days", "Tennis", now - days * 86_400_000L, s, tennis.activeKcal(s)!!))
        }
        val thermometer = InstalledPlugins.devices.items.single()
        app.installedDevices.add(thermometer, 37.9, now - 5 * 3_600_000L)
        app.installedDevices.add(thermometer, 38.6, now - 60_000L)
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        settle(); page("Look and language"); page("Home cards"); shot("home-cards")
        repeat(3) { up() }
        scrollTo(thermometer.label); shot("plugin-home")
        compose.onAllNodesWithText(thermometer.label)[0].performClick(); settle(); shot("plugin-thermometer")
        compose.activity.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasContentDescription(tennis.label)) or
            (SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and androidx.compose.ui.test.hasContentDescription(tennis.label))).performClick()
        settle(); shot("plugin-tennis")
        // A match half an hour in, with a heart rate strap: written as the app would and picked up again.
        val began = now - 34 * 60_000L
        val strap = SensorTrace("strap", "Heart rate strap", Metric.HEART_RATE, (0 until 34 * 12).map { SeriesRecord.Point(began + it * 5_000L, 138.0 + 16 * kotlin.math.sin(it / 20.0)) })
        val state = LiveState(tennis.id, began, activeMs = 34 * 60_000L, countedMs = System.currentTimeMillis(), sensors = listOf(strap), kcal = 412.0, results = mapOf("hardMinutes" to Tally(sum = 9.0, minutes = 34.0)))
        File(app.filesDir, "live-sport.json").writeText(kotlinx.serialization.json.Json.encodeToString(LiveState.serializer(), state))
        val live = LiveSports(app, app.sensors.hub, { app.records.live.value }, {}, SportRoutes(app.filesDir))
        FitTrackApp::class.java.getDeclaredField("liveSports").apply { isAccessible = true }.set(app, live)
        val worn = app.sensors.hub.register("strap")
        worn.show(listOf(SensorDevice("strap", "Heart rate strap", setOf(SensorKind.HEART_RATE), connected = true)))
        compose.runOnUiThread { compose.activity.recreate() }
        settle()
        worn.give("strap", Metric.HEART_RATE, 146.0)
        Thread.sleep(300)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1_100, java.util.concurrent.TimeUnit.MILLISECONDS)
        compose.waitForIdle(); shot("plugin-live")
        compose.runOnUiThread { live.discard() }
        settle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription(tr("{0} settings", tennis.label)).performClick()
        step(); layeredShot("plugin-settings")
    }

    /** A made-up soccer match with the phone put away: the questions, the live values from the band, and what its GPS adds afterwards. */
    @Test
    fun captureSoccer() {
        val outDir = outDir
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        seed(app)
        settle()
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        compose.runOnUiThread { ContentLibrary.install(ContentPack.parse(File(root, "plugins/examples/soccer.fittrack").readText())) }
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACTIVITY_RECOGNITION)
        val soccer = InstalledPlugins.sports.items.single()
        val seconds = 68 * 60
        val now = System.currentTimeMillis()
        val random = java.util.Random(7)
        val who = LiveBody(81.0, HeartRateEnergy.bodyFrom(app.records.live.value, LocalDate.now().year))
        val band = "Huawei Band 4 Pro"
        val way = ArrayList<WorkoutTrack.Speed>()
        val beats = ArrayList<Pair<Long, Double>>()
        val match = LiveSport(soccer, LiveState(soccer.id, now - seconds * 1000L), who, emptyMap())
        var speed = 0.0; var goal = 0.0; var left = 0; var bpm = 96.0; var steps = 0.0
        repeat(seconds + 1) { i ->
            val t = now - (seconds - i) * 1000L
            if (left-- <= 0) {
                val dice = random.nextDouble()
                goal = when { dice < 0.18 -> 0.0; dice < 0.55 -> 4.8; dice < 0.84 -> 9.6; dice < 0.95 -> 16.0; dice < 0.985 -> 22.0; else -> 27.0 }
                left = if (goal > 20) 5 else 5 + random.nextInt(12)
            }
            speed += (goal - speed).coerceIn(-9.0, 7.5)
            bpm += (105 + speed * 5.2 + minOf(i, 900) * 0.022 - bpm) * 0.02
            way += WorkoutTrack.Speed(t, speed / 3.6)
            if (i % 5 == 0) {
                beats += t to Math.round(bpm).toDouble()
                match.onReading(SensorReading(BandHeartRate.DIRECT_ADDRESS, band, Metric.HEART_RATE, Math.round(bpm).toDouble(), t))
            }
            steps += when { speed < 1 -> 0.0; speed < 8 -> 1.8; else -> 2.7 }
            if (i % 10 == 0) match.onBandSteps(steps.toLong(), t)
            match.tick(t)
        }
        compose.runOnUiThread {
            compose.activity.setContent {
                FitTheme { Surface(color = FitColors.Background) { Column(Modifier.background(FitColors.Background).fillMaxSize().padding(16.dp)) {
                    LiveSportCard(LiveSnapshot(soccer, false, match.seconds, match.values(now)), app.liveSports)
                } } }
            }
        }
        settle(); shot("soccer-live")
        val stored = match.finish("live-soccer", now)!!
        val recording = DeviceRecording(band, mapOf(Metric.SPEED to way.map { SeriesRecord.Point(it.t, it.v * 3.6) }, Metric.HEART_RATE to beats.map { SeriesRecord.Point(it.first, it.second) }), listOf(TrackPoint(way[0].t, 0.0, 0.0, null)), copies = listOf("hb-ex-1"))
        (stored.drop(1) + BandReplay.run(soccer, stored.first() as SessionRecord, stored.filterIsInstance<SeriesRecord>(), recording, who, "live-soccer", emptyMap())!!).forEach { app.records.append(it) }
        compose.runOnUiThread { compose.activity.setContent { FitTheme { Surface(color = FitColors.Background) { WorkoutCharts(app, "live-soccer", onDelete = {}) } } } }
        settle(); settle(); shot("soccer-results")
        scroll(); shot("soccer-charts")
        compose.runOnUiThread { compose.activity.setContent { FitTheme { Surface(Modifier.fillMaxSize(), color = FitColors.Background) { StartSportDialog(soccer, hasBand = true, onStart = { _, _ -> }) {} } } } }
        settle(); layeredShot("soccer-start")
    }

    private fun settings(t: Tab, description: String, name: String) {
        val outDir = outDir
        assumeTrue("Run with -Pscreenshots=<dir>", outDir != null)
        outDir!!.mkdirs()
        seed(ApplicationProvider.getApplicationContext())
        settle()
        tab(t)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription(tr(description)).performClick()
        step()
        println("roots after opening $name: " + compose.onAllNodes(isRoot()).fetchSemanticsNodes().size)
        layeredShot(name)
    }

    /** The activity plus any dialog or sheet windows on top of it, in one picture. */
    private fun layeredShot(name: String) {
        val base = compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, true)
        val canvas = android.graphics.Canvas(base)
        // Every window's root view, oldest first; the activity's is the first one.
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        val views = global.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<*>
        val activityRoot = compose.activity.window.decorView
        val windows = views.filterIsInstance<android.view.View>().filter { it !== activityRoot && it.isShown }
        if (windows.isNotEmpty()) canvas.drawColor(android.graphics.Color.argb(140, 0, 0, 0))
        windows.forEach { v ->
            val loc = IntArray(2).also { v.getLocationOnScreen(it) }
            canvas.save(); canvas.translate(loc[0].toFloat(), loc[1].toFloat()); v.draw(canvas); canvas.restore()
        }
        File(outDir!!, "$name.png").outputStream().use { base.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun step() {
        repeat(8) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            compose.mainClock.advanceTimeBy(250)
            Thread.sleep(100)
        }
    }

    private fun tab(t: Tab) {
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[t.ordinal].performClick()
        settle()
    }

    /** Scrolls the screen's list (lazy or not) until the node with [text] is on screen. */
    private fun scrollTo(text: String) {
        val vertical = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        if (compose.onAllNodes(vertical).fetchSemanticsNodes().isNotEmpty()) compose.onAllNodes(vertical)[0].performScrollToNode(hasText(text))
        else compose.onAllNodesWithText(text)[0].performScrollTo()
        settle()
    }

    private fun scroll() {
        compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.25f, durationMillis = 400) }
        settle()
    }

    /** Lets the background dashboard maths and plugin flows catch up with the store. */
    /** Opens a page of the settings from the one before it. */
    private fun page(title: String) { scrollTo(tr(title)); compose.onAllNodesWithText(tr(title))[0].performClick(); settle() }
    private fun up() { compose.activity.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle() }

    private fun settle() {
        repeat(4) { compose.waitForIdle(); Thread.sleep(250) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(outDir!!, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Sample food and workout names in the run's language (food entries are user data, so the app doesn't translate them). */
    private fun food(en: String): String {
        val i = when (folder) { "es" -> 0; "de" -> 1; else -> return en }
        return FOODS[en]?.get(i) ?: en
    }

    private companion object {
        val FOODS = mapOf(
        "Oatmeal with banana" to listOf("Avena con plátano", "Haferbrei mit Banane"),
        "Chicken rice bowl" to listOf("Bowl de pollo con arroz", "Hähnchen-Reis-Bowl"),
        "Greek yogurt and berries" to listOf("Yogur griego con frutos rojos", "Griechischer Joghurt mit Beeren"),
        "Salmon, potatoes and salad" to listOf("Salmón, papas y ensalada", "Lachs, Kartoffeln und Salat"),
        "Scrambled eggs on toast" to listOf("Huevos revueltos con pan tostado", "Rührei auf Toast"),
        "Turkey wrap" to listOf("Wrap de pavo", "Putenwrap"),
        "Apple and almonds" to listOf("Manzana y almendras", "Apfel und Mandeln"),
        "Pasta with lean beef ragu" to listOf("Pasta con ragú de res magra", "Pasta mit magerem Rinderragout"),
        "Upper body" to listOf("Tren superior", "Oberkörper"),
        "Legs and core" to listOf("Piernas y abdomen", "Beine und Rumpf"),
        "Black coffee" to listOf("Café negro", "Schwarzer Kaffee"),
        )
    }

    // --- sample data: a 41-year-old cutting from 84 to 78 kg, riding, running and lifting ---

    protected fun seed(app: FitTrackApp) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun at(daysAgo: Long, hour: Int, minute: Int = 0) =
            today.minusDays(daysAgo).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

        val n = app.nutrition
        n.setProfile(ProfileRecord.Sex.MALE, 1985, 180.0, 1.35)
        // Weigh-ins: a steady downward trend with day-to-day noise.
        for (d in 34L downTo 0L step 1) {
            if (d % 3 == 1L) continue
            n.logWeight(84.2 - (34 - d) * 0.075 + sin(d * 1.7) * 0.25, at(d, 7, 10))
        }
        n.setWeightGoal(78.0, today.plusDays(70))
        n.setCalorieGoal(2200.0)

        // Two routines, and a favorite on every sport page.
        val gym = app.homeGym.controller
        fun sets(n: Int, reps: Int, kg: Double?) = List(n) { SetEntry(weightKg = kg, reps = reps) }
        gym.saveRoutine(Routine("sample-upper", food("Upper body"), listOf(
            RoutineExercise("bench_press_bb", 120, sets(4, 8, 60.0)), RoutineExercise("lat_pulldown", 90, sets(3, 10, 50.0)),
            RoutineExercise("ohp_bb", 90, sets(3, 8, 35.0)), RoutineExercise("curl_bb", 60, sets(3, 12, 25.0)))))
        gym.saveRoutine(Routine("sample-legs", food("Legs and core"), listOf(
            RoutineExercise("back_squat_bb", 150, sets(4, 6, 80.0)), RoutineExercise("leg_press", 120, sets(3, 10, 120.0)), RoutineExercise("plank", 60, List(3) { SetEntry(durationS = 60) }))))
        if ("sample-upper" !in gym.favorites.ids.value) {
            gym.favorites.toggle("sample-upper")
            app.run.controller.favoriteRuns.toggle("easy-30")
        }

        val scale = Provenance(ScalePlugin.ID, "1", "Renpho ES-20M", "scale")
        val t = at(0, 7, 12)
        listOf(
            Metric.BODY_WEIGHT to 81.6, Metric.BODY_FAT to 19.8, Metric.BMI to 25.2, Metric.MUSCLE_MASS to 62.1,
            Metric.BODY_WATER to 57.4, Metric.VISCERAL_FAT to 9.0, Metric.BONE_MASS to 3.3, Metric.BASAL_METABOLIC_RATE to 1752.0,
        ).forEach { (m, v) -> app.records.append(SampleRecord(scale, m, t, v)) }

        // Two weeks of food, plus today so far.
        val days = listOf(
            listOf(food("Oatmeal with banana") to Nutrients(420.0, 14.0, 72.0, 8.0), food("Chicken rice bowl") to Nutrients(690.0, 48.0, 78.0, 16.0),
                food("Greek yogurt and berries") to Nutrients(210.0, 18.0, 24.0, 4.0), food("Salmon, potatoes and salad") to Nutrients(720.0, 42.0, 55.0, 32.0)),
            listOf(food("Scrambled eggs on toast") to Nutrients(460.0, 26.0, 34.0, 22.0), food("Turkey wrap") to Nutrients(560.0, 36.0, 52.0, 20.0),
                food("Apple and almonds") to Nutrients(250.0, 6.0, 26.0, 14.0), food("Pasta with lean beef ragu") to Nutrients(780.0, 44.0, 96.0, 20.0)),
        )
        for (d in 13L downTo 1L) {
            val menu = days[(d % 2).toInt()]
            n.quickAdd(menu[0].first, menu[0].second, Meal.BREAKFAST, at(d, 8))
            n.quickAdd(menu[1].first, menu[1].second, Meal.LUNCH, at(d, 13))
            n.quickAdd(menu[2].first, menu[2].second, Meal.SNACK, at(d, 16, 30))
            n.quickAdd(menu[3].first, menu[3].second, Meal.DINNER, at(d, 20))
        }
        n.quickAdd(food("Oatmeal with banana"), days[0][0].second, Meal.BREAKFAST, at(0, 8))
        n.quickAdd(food("Black coffee"), Nutrients(5.0, 0.3, 0.0, 0.0), Meal.BREAKFAST, at(0, 8, 5))
        n.quickAdd(food("Chicken rice bowl"), days[0][1].second, Meal.LUNCH, at(0, 13))

        // Workouts from three plugins.
        fun session(plugin: String, id: String, type: ActivityType, title: String, daysAgo: Long, hour: Int, minutes: Long, summary: Map<Metric, Double>) {
            val start = at(daysAgo, hour)
            app.records.append(SessionRecord(Provenance(plugin, "1", deviceKind = "sample"), id, type, title, start, start + minutes * 60_000, minutes * 60, summary))
        }
        val rides = listOf("Sweet spot 3x10" to 61L, "Endurance 60" to 60L, "VO2 max 5x3" to 52L, "Recovery spin" to 35L)
        rides.forEachIndexed { i, (name, min) ->
            listOf(1L + i * 7, 4L + i * 7).forEach { d ->
                session(SmartTrainerPlugin.ID, "ride-$i-$d", ActivityType.CYCLING_INDOOR, name, d, 18, min,
                    mapOf(Metric.ACTIVE_ENERGY_BURNED to min * 10.5, Metric.POWER_AVG to 185.0 - i * 10, Metric.DISTANCE to min * 520.0, Metric.HEART_RATE_AVG to 142.0))
            }
        }
        listOf(2L, 6L, 9L, 13L, 16L, 20L, 23L, 27L).forEachIndexed { i, d ->
            val km = if (i % 2 == 0) 5.2 else 8.4
            session(RunPlugin.ID, "run-$d", ActivityType.RUNNING, if (i % 2 == 0) "Easy run" else "Long run", d, 7, (km * 5.6).toLong(),
                mapOf(Metric.DISTANCE to km * 1000, Metric.ACTIVE_ENERGY_BURNED to km * 68, Metric.SPEED_AVG to 10.7, Metric.HEART_RATE_AVG to 151.0))
        }
        listOf(3L, 5L, 10L, 12L, 17L, 19L, 24L, 26L).forEachIndexed { i, d ->
            session(HomeGymPlugin.ID, "gym-$d", ActivityType.STRENGTH, food(if (i % 2 == 0) "Upper body" else "Legs and core"), d, 19, 48,
                mapOf(Metric.ACTIVE_ENERGY_BURNED to 260.0, Metric.STRENGTH_VOLUME to 6400.0 + i * 150, Metric.SETS to 18.0, Metric.REPETITIONS to 172.0))
        }
        // Sleep and steps as if synced from a band through Health Connect.
        val hc = Provenance("app.fittrack.source.healthconnect", "1", "Huawei Band 4 Pro", Provenance.KIND_AGGREGATOR)
        for (d in 13L downTo 0L) {
            app.records.append(SampleRecord(hc, Metric.STEPS, at(d, 23, 59), 7800.0 + (d * 937 % 4200), "hc-steps-$d"))
            app.records.append(SampleRecord(hc, Metric.RESTING_HEART_RATE, at(d, 23, 59), 54.0 + d % 4, "hc-rhr-$d"))
            val start = at(d + 1, 23, 10)
            app.records.append(SessionRecord(hc, "hc-sleep-$d", ActivityType.SLEEP, "Sleep", start, start + 7 * 3_600_000L + (d % 3) * 900_000L,
                0, mapOf(Metric.SLEEP_DURATION to 420.0 + (d % 3) * 15, Metric.SLEEP_DEEP to 85.0, Metric.SLEEP_LIGHT to 240.0, Metric.SLEEP_REM to 95.0)))
        }
    }
}

/** The same screens in Latin American Spanish, into <dir>/es: the pictures of docs/es-419 (540 px wide). */
@Config(sdk = [35], qualifiers = "b+es+419-w400dp-h860dp-xxhdpi")
class DocsScreenshotsSpanish : DocsScreenshots() {
    override val folder = "es"
    override val spokenRequest = "Tres carreras y dos sesiones de gym por semana, y comidas vegetarianas"
}

/** The same screens in German, into <dir>/de: the pictures of docs/de (540 px wide). */
@Config(sdk = [35], qualifiers = "de-rDE-w400dp-h860dp-xxhdpi")
class DocsScreenshotsGerman : DocsScreenshots() {
    override val folder = "de"
    override val spokenRequest = "Drei Läufe und zwei Gym-Einheiten pro Woche, dazu vegetarisches Essen"
}
