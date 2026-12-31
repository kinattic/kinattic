package app.fittrack.app

import java.io.File
import app.fittrack.content.ContentPack
import app.fittrack.content.ContentLibrary
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import app.fittrack.app.ui.DataPlace
import app.fittrack.healthconnect.android.HcState
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.healthconnect.android.HealthConnectReader
import app.fittrack.insights.DataSource
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.run.android.RunPlugin
import app.fittrack.sensors.android.SensorsPlugin
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** The pages that show what each source collected. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class CollectedDataTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val yesterday = LocalDate.now().minusDays(1)
    private fun at(h: Int, m: Int = 0) = yesterday.atTime(h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Before fun aRunWithAStrapAndADayFromABand() {
        val hc = Provenance(HealthConnectPlugin.ID, "1", "Band", Provenance.KIND_AGGREGATOR)
        app.records.append(SampleRecord(hc, Metric.HEART_RATE_AVG, at(0), 71.0, "a"))
        app.records.append(SampleRecord(hc, Metric.STEPS, at(0), 6_321.0, "s"))
        val run = Provenance(RunPlugin.ID, "1", "phone", "gps")
        app.records.append(SeriesRecord(run.copy(device = "Polar H10", deviceKind = "ble_sensor"), Metric.HEART_RATE, (0 until 120).map { SeriesRecord.Point(at(18) + it * 5_000L, 140.0 + it % 10) }))
        app.records.append(SessionRecord(run, "run-1", ActivityType.RUNNING, "Evening jog", at(18), at(18, 10), 600, mapOf(Metric.DISTANCE to 2_000.0)))
    }

    private fun waitFor(text: String) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun scrollTo(text: String) { compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText(text, substring = true)); compose.waitForIdle() }
    private fun tap(text: String) { scrollTo(text); compose.onAllNodesWithText(text, substring = true)[0].performClick(); compose.waitForIdle() }
    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    private fun openSettings() { compose.onNodeWithContentDescription("Settings").performClick(); compose.waitForIdle() }

    @Test fun allDataLeadsFromADayToTheReadingAndItsWorkout() {
        openSettings()
        tap("All data")
        waitFor("Latest values")
        scrollTo("Day by day")
        // The band and the strap side by side, each with its own number.
        scrollTo("Polar H10"); scrollTo("71 bpm")
        tap("Evening jog")
        waitFor("Whole day")
        tap("Evening jog")
        waitFor("Measured by")
        compose.onAllNodesWithText("Saved by")[0].assertExists()
        waitFor("120 readings")
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Workout").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Evening jog").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        waitFor("Slide a finger over the charts")
    }

    @Test fun severalTypesOfDataShowTogether() {
        openSettings()
        tap("All data")
        waitFor("Latest values")
        fun chip(name: String) = hasText(name) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(chip("Steps")); compose.waitForIdle()
        compose.onNode(chip("Heart rate")).assertIsSelected()
        compose.onNode(chip("Steps")).performClick(); compose.waitForIdle()
        // Both stay on, each with its own chart, and the days list both.
        compose.onNode(chip("Heart rate")).assertIsSelected()
        compose.onNode(chip("Steps")).assertIsSelected()
        scrollTo("6,321 steps"); scrollTo("71 bpm")
        // The last one on stays on: there is always a chart.
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(chip("Steps")); compose.waitForIdle()
        compose.onNode(chip("Steps")).performClick(); compose.waitForIdle()
        compose.onNode(chip("Heart rate")).performClick(); compose.waitForIdle()
        compose.onNode(chip("Heart rate")).assertIsSelected()
    }

    @Test fun aSourceThatIsOffKeepsItsPage() {
        app.setPluginOn(HealthConnectPlugin.ID, false)
        openSettings()
        tap("All data")
        waitFor("Latest values")
        compose.onNodeWithText("Band and watch (Health Connect) (turned off)").performClick()
        waitFor("turned off, so nothing new")
        scrollTo("6,321 steps")
        compose.onAllNodesWithText("6,321 steps", substring = true)[0].assertIsDisplayed()
        back()
        waitFor("By source")
    }

    @Test fun healthConnectCanBeDisconnectedAndConnectedAgain() {
        val hc = app.plugin<HealthConnectPlugin>().controller
        openSettings()
        tap("All data")
        waitFor("Latest values")
        compose.onAllNodesWithText("Band and watch (Health Connect)")[0].performClick()
        waitFor("Open Band and watch")
        tap("Disconnect")
        waitFor("Disconnect Health Connect?")
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(app.isOn(HealthConnectPlugin.ID))
        tap("Disconnect")
        waitFor("Disconnect Health Connect?")
        compose.onAllNodesWithText("Disconnect").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        waitFor("turned off, so nothing new")
        assertFalse(app.isOn(HealthConnectPlugin.ID))
        assertFalse("no card on Home", app.hasBand(HealthConnectPlugin.ID))
        assertFalse("the band's app is left alone", hc.requestBandSync())
        tap("Turn on again")
        waitFor("Open Band and watch")
        assertTrue(app.hasBand(HealthConnectPlugin.ID))
    }

    /** As on a phone that allowed it: the page offers to disconnect, and then to connect. */
    @Test fun thePageOfHealthConnectSaysWhetherItIsConnected() {
        val hc = app.plugin<HealthConnectPlugin>().controller
        openSettings()
        tap("All data")
        waitFor("Latest values")
        compose.onAllNodesWithText("Band and watch (Health Connect)")[0].performClick()
        waitFor("Open Band and watch")
        tap("Open Band and watch")
        waitFor("HEALTH CONNECT")
        // Once it has looked and found no Health Connect here, as if there was one.
        compose.waitUntil(15_000) { hc.state.value.availability != HcState.Availability.CHECKING }
        compose.waitForIdle()
        @Suppress("UNCHECKED_CAST")
        val state = hc.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(hc) as MutableStateFlow<HcState>
        state.value = HcState(HcState.Availability.AVAILABLE, granted = HealthConnectReader.ALL_PERMISSIONS, lastSyncEpochMs = at(8))
        waitFor("Sync now")
        assertTrue(hc.connected)
        compose.onNodeWithText("Disconnect").performClick()
        waitFor("Disconnect Health Connect?")
        compose.onAllNodesWithText("Disconnect").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        waitFor("Disconnected, so nothing new comes in")
        assertFalse(app.isOn(HealthConnectPlugin.ID))
        compose.onNodeWithText("Connect").performClick()
        compose.waitUntil(15_000) { app.isOn(HealthConnectPlugin.ID) }
    }

    @Test fun theDataOfASensorIsWhatItMeasuredInWorkouts() {
        openSettings()
        tap("All data")
        waitFor("Latest values")
        compose.onAllNodesWithText("Bluetooth sensors")[0].performClick()
        waitFor("Open Bluetooth sensors")
        scrollTo("Polar H10")
    }

    @Test fun workoutSensorsAreToldApartByName() {
        fun of(name: String?, plugin: String = RunPlugin.ID, kind: String = "ble_sensor") = app.sourceOf(Provenance(plugin, "1", name, kind))
        assertEquals(DataSource(SensorsPlugin.ID, "Polar H10"), of("Polar H10"))
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        ContentLibrary.install(ContentPack.parse(File(root, "plugins/examples/huawei-band.fittrack").readText()))
        try {
            compose.waitUntil(10_000) { app.watches.all.value.isNotEmpty() }
            listOf("Huawei Band 4 Pro", "Band (Huawei Band 4 Pro)", "Pulsera (HUAWEI Band 4)").forEach { assertEquals(it, DataSource("app.fittrack.source.huaweiband"), of(it)) }
            listOf("Band (Gadgetbridge)", "Pulsera (Huawei Health)").forEach { assertEquals(it, DataSource(HealthConnectPlugin.ID), of(it)) }
        } finally { ContentLibrary.delete("huawei-band") }
        assertEquals(DataSource(RunPlugin.ID), of("phone", kind = "gps"))
        assertEquals("a strap during an installed sport", DataSource(SensorsPlugin.ID, "Polar H10"), of("Polar H10", "installed.tennis"))
    }

    @Test fun aDaysPlaceSurvivesItsText() {
        val p = DataPlace("", "pack:a/temperature", LocalDate.of(2026, 12, 23))
        assertEquals(p, DataPlace.decode(p.encode()))
        assertNull(DataPlace.decode("x"))
    }
}
