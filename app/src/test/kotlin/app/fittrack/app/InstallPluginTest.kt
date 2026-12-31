package app.fittrack.app

import kotlinx.serialization.json.Json
import app.fittrack.pluginkit.LiveState
import app.fittrack.plugin.TrackPoint
import app.fittrack.shared.PageOrders
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.unit.dp
import app.fittrack.app.ui.DashboardScreen
import app.fittrack.insights.DashboardBuilder
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.namedColors
import app.fittrack.app.ui.pluginIcons
import app.fittrack.pluginkit.UiSpec
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.fittrack.app.manual.ManualActivityPlugin
import app.fittrack.app.ui.AddReadingDialog
import app.fittrack.app.ui.ImportContentDialog
import app.fittrack.app.ui.InstalledPluginScreen
import app.fittrack.app.ui.LiveSportCard
import app.fittrack.app.ui.PluginResults
import app.fittrack.app.ui.LogActivityDialog
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.planner.android.PlannerController
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.MarkerRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.savedResults
import app.fittrack.ui.FitCard
import app.fittrack.pluginkit.SportSession
import app.fittrack.sensors.android.SensorsPlugin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.os.Looper
import app.fittrack.app.plugins.DeviceConversation
import app.fittrack.app.plugins.DeviceRadio
import app.fittrack.app.plugins.DeviceRefused
import app.fittrack.app.plugins.LiveSports
import app.fittrack.app.plugins.SportRoutes
import app.fittrack.app.ui.HomeCardsScreen
import app.fittrack.app.ui.cardChoices
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.nutrition.NutritionPlugin
import app.fittrack.run.android.RunPlugin
import androidx.compose.ui.test.performTouchInput
import app.fittrack.plugin.Record
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.latest
import app.fittrack.pluginkit.Effort
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.robolectric.Shadows.shadowOf
import java.util.UUID
import java.io.File

/** Installing the example plugins on the phone and using them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class InstallPluginTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private fun text(name: String) = File(root, "plugins/examples/$name.fittrack").readText()

    private fun open(text: String) {
        compose.runOnUiThread { compose.activity.setContent { ImportContentDialog({ ContentPack.parse(text) }, {}, {}) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(tr("Install")).fetchSemanticsNodes().isNotEmpty() || compose.onAllNodesWithText(tr("Close")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `a good plugin installs after the preview`() {
        open(text("tennis"))
        assertTrue("nothing is installed before the user agrees", InstalledPlugins.sports.items.isEmpty())
        compose.onNodeWithText(tr("Passed all {0} checks", 18)).assertIsDisplayed()
        compose.onNodeWithText(tr("Install")).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText(tr("{0} is installed", "Tennis")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("example-tennis", InstalledPlugins.sports.items.single().id)
    }

    @Test fun `a plugin brings its Home card, tab and settings, and takes them away again`() {
        val tabs = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        fun tabCount() = compose.onAllNodes(tabs).fetchSemanticsNodes().size
        val before = tabCount()
        compose.runOnUiThread { ContentLibrary.install(ContentPack.parse(text("tennis"))) }
        compose.waitForIdle()
        assertEquals(before + 1, tabCount())
        // Its card on Home is there for the asking, and not before.
        assertTrue(compose.onAllNodes(hasText("Tennis") and hasText(tr("This week"), ignoreCase = true)).fetchSemanticsNodes().isEmpty())
        compose.runOnUiThread { app.homeCards.set("installed.example-tennis", true) }
        compose.waitForIdle()
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("Tennis") and hasText(tr("This week"), ignoreCase = true))
        compose.onNode(hasText("Tennis") and hasText(tr("This week"), ignoreCase = true)).assertIsDisplayed()
        val plugin = InstalledPlugins.sports.items.single()
        compose.runOnUiThread { app.logActivity(plugin.record("t", "Tennis", System.currentTimeMillis(), SportSession(60, 70.0), 490.0)) }
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("Tennis"))
        compose.waitUntil(5_000) { compose.onAllNodesWithText("490", substring = true).fetchSemanticsNodes().isNotEmpty() }

        // The tab opens the page, with the session in its list.
        compose.onNodeWithContentDescription("Tennis").performClick()
        compose.waitForIdle()
        // Below its "This week" card.
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("490 kcal"))
        compose.onNodeWithText("490 kcal").assertIsDisplayed()

        // The settings reach the formulas, and the switches hide what the user does not want.
        val answers = app.pluginAnswers
        compose.runOnUiThread { answers.set(plugin.provenanceId, "weeklyGoal", "4"); answers.setTab(plugin.provenanceId, false) }
        compose.waitForIdle()
        assertEquals("4", InstalledPlugins.savedSettings(plugin.provenanceId)["weeklyGoal"])
        assertEquals(before, tabCount())
        compose.runOnUiThread { answers.setTab(plugin.provenanceId, true) }
        compose.waitForIdle()
        assertEquals(before + 1, tabCount())
        compose.runOnUiThread { ContentLibrary.delete("example-tennis") }
        compose.waitForIdle()
        assertEquals(before, tabCount())
        assertEquals("the match stays", 1, ManualActivityPlugin.logged(app.records.live.value).size)
    }

    @Test fun `every plugin offers a Home card, off at first, and dragging sorts them`() {
        ContentLibrary.install(ContentPack.parse(text("tennis")))
        compose.waitForIdle()
        val all = cardChoices(InstalledPlugin.list(), emptySet()).map { it.id }
        assertEquals("installed.example-tennis", all.last())
        val cards = app.homeCards
        val bands = setOf(HealthConnectPlugin.ID)
        assertEquals("the band's card, whichever plugin it is connected to", bands, all.filter { cards.choice.value.shows(it) }.toSet())
        compose.runOnUiThread { listOf(HomeGymPlugin.ID, NutritionPlugin.ID, "installed.example-tennis").forEach { cards.set(it, true) } }
        compose.runOnUiThread { app.firstSteps.hide() }
        compose.waitForIdle()
        fun arranged() = HomeOrder.arrange(app.pageOrders, all)
        fun shown() = arranged().filter(cards.choice.value::shows) - bands
        assertEquals(listOf(HomeGymPlugin.ID, NutritionPlugin.ID, "installed.example-tennis"), shown())

        // Hold the gym's card on Home and pull it below the food card.
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText(tr("Gym")) and hasText(tr("This week"), ignoreCase = true))
        val gym = compose.onNode(hasText(tr("Gym")) and hasText(tr("This week"), ignoreCase = true))
        gym.performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, height / 10f)) }
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(NutritionPlugin.ID, HomeGymPlugin.ID, "installed.example-tennis"), shown())
        gym.assertIsDisplayed() // a drag is not a tap, so Home is still open

        // Kept for the next start, and cards that are not on Home keep their places.
        assertEquals(arranged(), HomeOrder.arrange(PageOrders(prefsSettings(app, PageOrders.PREFS)), all))
        val before = arranged()
        val moved = listOf(HomeGymPlugin.ID, "installed.example-tennis", NutritionPlugin.ID)
        val next = moved.iterator()
        compose.runOnUiThread { HomeOrder.save(app.pageOrders, before.map { if (it in moved) next.next() else it }) }
        assertEquals(moved, shown())
        assertEquals(before.filter { it !in moved }, arranged().filter { it !in moved })
    }

    @Test fun `the Home cards page switches cards on and off`() {
        compose.runOnUiThread { compose.activity.setContent { HomeCardsScreen(app) } }
        compose.onNodeWithContentDescription(tr("Run")).performClick()
        compose.waitForIdle()
        assertTrue(app.homeCards.choice.value.shows(RunPlugin.ID))
        compose.onNodeWithContentDescription(tr("Run")).performClick()
        compose.waitForIdle()
        assertTrue(!app.homeCards.choice.value.shows(RunPlugin.ID))
    }

    @Test fun `start cards follow the bottom bar, a new sport comes last`() {
        val day = DashboardBuilder().build(emptyList(), System.currentTimeMillis())
        ContentLibrary.install(ContentPack.parse(text("tennis")))
        val tennis = InstalledPlugin.list()
        var tabs by mutableStateOf(Tab.entries + tennis.map { it.tab!! })
        compose.runOnUiThread { compose.activity.setContent { Box(Modifier.requiredWidth(1600.dp)) { DashboardScreen(day, emptyMap(), {}, tabs = tabs, installed = tennis) } } }
        fun order() = listOf("Gym", "Ride", "Run", "Food", "Weigh in", "Tennis").associateWith { name ->
            compose.onAllNodes(hasText(tr(name)) and hasClickAction()).fetchSemanticsNodes().first { n -> n.config[SemanticsProperties.Text].size == 2 }.boundsInRoot.left
        }.entries.sortedBy { it.value }.map { it.key }
        compose.waitForIdle()
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText(tr("Strength"), ignoreCase = true) and hasText(tr("Gym")))
        assertEquals(listOf("Gym", "Ride", "Run", "Food", "Weigh in", "Tennis"), order())
        compose.runOnUiThread { tabs = listOf(Tab.DASHBOARD, tennis.single().tab!!, Tab.RUN, Tab.GYM, Tab.CYCLING, Tab.HISTORY, Tab.NUTRITION, Tab.WEIGH, Tab.PLANNER) }
        compose.waitForIdle()
        assertEquals(listOf("Tennis", "Run", "Gym", "Ride", "Food", "Weigh in"), order())
    }

    @Test fun `every icon and color a plugin may name exists, and own icons are drawn`() {
        assertEquals(UiSpec.icons, pluginIcons.keys)
        assertEquals(UiSpec.names, namedColors.keys)
        listOf("tennis", "thermometer").forEach { ContentLibrary.install(ContentPack.parse(text(it))) }
        InstalledPlugin.list().forEach { assertEquals("plugin", it.icon.name) }
        assertEquals(2, InstalledPlugin.list().size)
    }

    // One dialog with text fields per test: a second one never goes idle under Robolectric.

    @Test fun `tennis asks its questions and logs its calories`() {
        ContentLibrary.install(ContentPack.parse(text("tennis")))
        var saved: SessionRecord? = null
        val body = HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 36, 80.0, 180.0)
        compose.runOnUiThread { compose.activity.setContent { LogActivityDialog(80.0, body, onSave = { saved = it }, onDismiss = {}) } }
        compose.onNodeWithText("Tennis").performClick()
        compose.onNodeWithText("Doubles").performScrollTo().performClick()
        compose.onNodeWithText("Breaks (min)").performTextReplacement("15")
        compose.onNodeWithText(tr("Save")).performClick()
        // (4.5 MET - 1) x 80 kg x 45 min
        assertEquals(210.0, saved!!.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 0.0)
        assertEquals("installed.example-tennis", saved!!.provenance.pluginId)
        assertEquals("doubles", saved!!.tags["input.met"])

        compose.onNodeWithText(tr("Average heart rate (bpm, optional)")).performScrollTo().performTextReplacement("150")
        compose.onNodeWithText(tr("Save")).performClick()
        assertEquals(SportSession.heartRateKcal(150.0, 60, body)!!, saved!!.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 0.5)

        app.logActivity(saved!!)
        assertEquals("Tennis", app.pluginNames()[saved!!.provenance.pluginId])
        assertEquals(1, ManualActivityPlugin.logged(app.records.live.value).size)
    }

    @Test fun `a plugin that breaks a rule shows why and cannot be installed`() {
        open(text("tennis").replace("/ 60)", "/ 6)"))
        compose.onNodeWithText(tr("This plugin did not pass the checks, so it was not installed.")).assertIsDisplayed()
        compose.onNodeWithText("✕ " + tr("Calories are always possible for a person")).assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText(tr("Install")).fetchSemanticsNodes().isEmpty())
        assertTrue(ContentLibrary.state.value.packs.all { it.bundled || it.byDefault })
    }

    @Test fun `thermometer keeps readings from packets`() {
        ContentLibrary.install(ContentPack.parse(text("thermometer")))
        val plugin = InstalledPlugins.devices.items.single()
        val packet = DevicePlugin.bytes("00 81 01 00 FF") // 38.5 °C
        app.installedDevices.onPacket(plugin, "Thermo", packet, 1_000_000)
        app.installedDevices.onPacket(plugin, "Thermo", packet, 1_010_000) // too soon after the last one
        app.installedDevices.onPacket(plugin, "Thermo", ByteArray(3), 2_000_000)
        val r = app.records.live.value.filterIsInstance<MarkerRecord>().single()
        assertEquals(38.5, r.value, 0.0)
        assertEquals("Thermo", r.provenance.device)

        compose.runOnUiThread { compose.activity.setContent { InstalledPluginScreen(app, plugin.provenanceId) {} } }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("38.5 °C"))
        compose.onNodeWithText("38.5 °C").assertIsDisplayed()
    }

    /** A device that answers as in the example's tests, without Bluetooth. */
    private class FakeRadio(val answer: (UUID, ByteArray) -> Unit) : DeviceRadio {
        val subscribed = ArrayList<UUID>()
        override suspend fun subscribe(service: UUID, characteristic: UUID, indicate: Boolean) { subscribed += characteristic }
        override suspend fun write(service: UUID, characteristic: UUID, bytes: ByteArray, withResponse: Boolean) = answer(characteristic, bytes)
        override suspend fun read(service: UUID, characteristic: UUID) = ByteArray(0)
        override suspend fun bond() = Unit
        override fun properties(service: UUID, characteristic: UUID) = 8
    }

    private class Heard : DeviceConversation.Listener {
        val all = ArrayList<String>()
        override fun reading(value: Double) { all += "reading $value" }
        override fun sensor(metric: Metric, value: Double) { all += "$metric $value" }
        override fun press(control: app.fittrack.plugin.WorkoutControl) { all += "press $control" }
        override fun question(text: String?) { text?.let { all += "ask" } }
        override fun paired() { all += "paired" }
        override fun remember() { all += "remember" }
    }

    @Test fun `code pairs a device with its own handshake and hands on what it measures`(): Unit = runBlocking {
        ContentLibrary.install(ContentPack.parse(text("paired-sensor")))
        val plugin = InstalledPlugins.devices.items.single()
        val control = plugin.characteristics.getValue("control").second
        val data = plugin.characteristics.getValue("data").second
        val steps = plugin.spec.code!!.tests.first().steps
        val key = plugin.spec.code!!.tests.last().remembered.getValue("key")
        val memory = HashMap<String, String>()

        fun sensor(c: () -> DeviceConversation) = FakeRadio { _, b ->
            when (b[0].toInt()) {
                1 -> c().notified(control, DevicePlugin.bytes(steps.first { it.hex != null && it.on == "notify" }.hex!!))
                2 -> c().notified(control, byteArrayOf(2, if (memory["key"] == key) 0 else 1))
                3 -> c().notified(control, byteArrayOf(3) + ByteArray(16) { (16 + it).toByte() })
                4 -> c().notified(control, byteArrayOf(4, 0))
            }
        }

        suspend fun talk(paired: Boolean, code: String, body: suspend (DeviceConversation) -> Unit): Pair<Heard, Throwable?> = coroutineScope {
            lateinit var c: DeviceConversation
            val radio = sensor { c }
            val heard = Heard()
            val listener = object : DeviceConversation.Listener by heard {
                override fun question(text: String?) { heard.question(text); if (text != null) c.answer(code) }
            }
            c = DeviceConversation(plugin, radio, plugin.session(memory), paired, listener)
            val run = async { runCatching { c.run() }.exceptionOrNull() }
            val failed = runCatching { withTimeout(10_000) { c.awaitReady() } }.exceptionOrNull()
            if (failed == null) { withTimeout(10_000) { while (data !in radio.subscribed) delay(10) }; body(c); delay(100) }
            run.cancelAndJoin()
            heard to failed
        }

        val (wrong, why) = talk(paired = false, code = "1234") {}
        assertTrue(why is DeviceRefused)
        assertTrue("paired" !in wrong.all)
        val (first, none) = talk(paired = false, code = "4711") {}
        assertEquals(null, none)
        assertEquals(listOf("ask", "remember", "paired"), first.all)
        val packets = plugin.spec.code!!.tests.last().steps.filter { it.at == "data" && it.hex != null }.map { DevicePlugin.bytes(it.hex!!) }
        val (later, _) = talk(paired = true, code = "") { c -> packets.forEach { c.notified(data, it) } }
        assertEquals(listOf("HEART_RATE 142.0", "reading 58.0"), later.all)

        // The same sensor made to measure only when asked: what was wanted before it was ready is told afterwards.
        val asking = ContentPack.parse(text("paired-sensor").replaceFirst("\"api\": 3", "\"api\": 6").replaceFirst("\"function onPair() {\",", "\"function onWanted(what) { device.log('want ' + what.join()); }\", \"function onPair() {\","))
        val p = InstalledPlugins.devices.read(asking).single()
        val said = java.util.concurrent.CopyOnWriteArrayList<String>()
        lateinit var c: DeviceConversation
        c = DeviceConversation(p, sensor { c }, p.session(memory) { said += it }, true, Heard())
        c.wanted(setOf(Metric.HEART_RATE))
        val run = async { runCatching { c.run() } }
        withTimeout(10_000) {
            while (said.isEmpty()) delay(10)
            c.wanted(emptySet())
            while (said.size < 2) delay(10)
        }
        run.cancelAndJoin()
        assertEquals(listOf("want HEART_RATE", "want "), said.toList())
    }

    @Test fun `live values of a plugin's device reach every workout`() {
        val hub = app.sensors.hub
        val device = hub.register("installed.x")
        device.show(listOf(SensorDevice("X", "Heart sensor", setOf(SensorKind.HEART_RATE), connected = true)))
        device.give("X", Metric.HEART_RATE, 142.0)
        val end = System.currentTimeMillis() + 5_000
        while (hub.devices.value.none { it.latest[Metric.HEART_RATE] == 142.0 } && System.currentTimeMillis() < end) Thread.sleep(20)
        assertEquals(142.0, hub.devices.value.latest(Metric.HEART_RATE)!!, 0.0)
        device.show(emptyList())
    }

    @Test fun `a sport is tracked live, reads the sensors and is saved`() {
        var now = 1_800_000_000_000L
        val readings = MutableSharedFlow<SensorReading>(extraBufferCapacity = 8)
        val hub = object : SensorHub {
            override val devices = MutableStateFlow(emptyList<SensorDevice>())
            override val readings = readings
            var owners = 0
            override val wanted = MutableStateFlow(emptySet<Metric>())
            override val presses = MutableSharedFlow<app.fittrack.plugin.ControlPress>()
            override fun acquire(owner: String, wants: Set<Metric>, controls: Set<app.fittrack.plugin.WorkoutControl>) { owners++; wanted.value = wants }
            override fun release(owner: String) { owners-- }
            override fun register(owner: String) = error("not used")
        }
        ContentLibrary.install(ContentPack.parse(text("tennis")))
        val sport = InstalledPlugins.sports.items.single()
        val saved = ArrayList<Record>()
        compose.runOnUiThread {
            fun sports() = LiveSports(app, hub, { emptyList() }, { saved += it }, SportRoutes(app.filesDir), { now })
            sports().run {
                start(sport, Effort.MODERATE, mapOf("met" to "doubles"))
                assertEquals(1, hub.owners)
                assertTrue(Metric.HEART_RATE in hub.wanted.value && Metric.STEPS !in hub.wanted.value)
                now += 120_000
                togglePause()
                assertEquals(120L, active.value!!.seconds)
            }
            // The app was closed and opened again: the session is still there, and waits.
            now += 3_600_000
            sports().run {
                assertEquals(120L, active.value!!.seconds)
                assertTrue(active.value!!.paused)
                assertEquals(4.5, active.value!!.values["met"]!!, 0.0)
                togglePause()
                readings.tryEmit(SensorReading("a", "Strap", Metric.HEART_RATE, 140.0, now))
                shadowOf(Looper.getMainLooper()).idle()
                now += 1_000
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1_100)) // the clock's next second
                assertEquals(140.0, active.value!!.values["heartRate"]!!, 0.0)
                assertEquals(121L, active.value!!.seconds)
                now += 59_000
                assertTrue(finish())
                assertEquals(null, active.value)
            }
            assertEquals(null, sports().active.value)
        }
        val session = saved.first() as SessionRecord
        assertEquals(180L, session.activeSeconds)
        assertEquals("doubles", session.tags["input.met"])
        assertEquals(Metric.HEART_RATE, (saved[1] as SeriesRecord).metric)
    }

    @Test fun `the way of a sport from a file is kept, shown, saved in a backup and deleted with it`() {
        ContentLibrary.install(ContentPack.parse(text("soccer")))
        val sport = InstalledPlugins.sports.items.single()
        val end = System.currentTimeMillis() - 60_000
        val way = List(60) { TrackPoint(end - 600_000 + it * 10_000L, 52.5 + it * 1e-4, 13.4, 40.0) }
        val state = LiveState(sport.id, end - 600_000, Effort.MODERATE, countedMs = end, activeMs = 600_000, track = way)
        File(app.filesDir, "live-sport.json").writeText(Json.encodeToString(LiveState.serializer(), state))
        compose.runOnUiThread { assertTrue(LiveSports(app, app.sensors.hub, { emptyList() }, { app.records.append(it) }, SportRoutes(app.filesDir), { end }).finish()) }
        val session = app.records.live.value.filterIsInstance<SessionRecord>().single { it.provenance.pluginId == sport.provenanceId }
        assertEquals(way.map { it.lat }, app.routeOf(session).map { it.lat })
        assertEquals(way.map { it.t }, app.routeOf(session).map { it.t })
        // Saved again with new figures, it is still the same workout.
        assertEquals(60, app.routeOf(session.copy(id = session.id + "~2")).size)
        assertTrue(Backup.pluginFolders.any { it.name == "sport-routes" })
        app.deleteWorkout(session)
        assertTrue(app.routeOf(session).isEmpty())
    }

    @Test fun `start, pause and finish from the sport's page`() {
        ContentLibrary.install(ContentPack.parse(text("tennis")))
        val plugin = InstalledPlugin.list().single()
        compose.runOnUiThread { compose.activity.setContent { InstalledPluginScreen(app, plugin.id) {} } }
        compose.onNodeWithText(tr("Start")).performClick()
        compose.onNodeWithText(tr("Start {0}", "Tennis")).assertIsDisplayed()
        compose.onNodeWithText("Doubles").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Breaks", substring = true).fetchSemanticsNodes().isEmpty())
        compose.runOnUiThread { app.liveSports.start(plugin.sport!!, Effort.HARD, emptyMap()) }
        compose.onAllNodesWithText(tr("Cancel")).onFirst().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(tr("Pause")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(app.isBusy(plugin.id))
        compose.onNodeWithText("Hard minutes", substring = true, ignoreCase = true).assertIsDisplayed()
        compose.onNodeWithText(tr("Pause")).performClick()
        compose.onNodeWithText(tr("Resume")).assertIsDisplayed()
        compose.onNodeWithText(tr("Discard")).performClick()
        compose.onAllNodesWithText(tr("Discard")).onLast().performClick()
        compose.waitUntil(5_000) { app.liveSports.active.value == null }
        assertTrue(!app.isBusy(plugin.id))
    }

    @Test fun `a soccer match shows its statistics live and afterwards`() {
        ContentLibrary.install(ContentPack.parse(text("soccer")))
        val plugin = InstalledPlugin.list().single()
        var now = 1_800_000_000_000L
        val hub = object : SensorHub {
            override val devices = MutableStateFlow(emptyList<SensorDevice>())
            override val readings = MutableSharedFlow<SensorReading>()
            override val wanted = MutableStateFlow(emptySet<Metric>())
            override val presses = MutableSharedFlow<app.fittrack.plugin.ControlPress>()
            override fun acquire(owner: String, wants: Set<Metric>, controls: Set<app.fittrack.plugin.WorkoutControl>) = Unit
            override fun release(owner: String) = Unit
            override fun register(owner: String) = error("not used")
        }
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACTIVITY_RECOGNITION)
        val saved = ArrayList<Record>()
        lateinit var sports: LiveSports
        compose.runOnUiThread {
            sports = LiveSports(app, hub, { emptyList() }, { saved += it }, SportRoutes(app.filesDir), { now })
            sports.start(plugin.sport!!, Effort.MODERATE, mapOf("phone" to "outdoors"))
            val gps = shadowOf(app.getSystemService(android.location.LocationManager::class.java))
            repeat(90) { i ->
                gps.simulateLocation(android.location.Location("gps").apply {
                    latitude = 52.0 + i * 3.0 / 111_195; longitude = 13.0; accuracy = 4f; speed = 3f; time = now; elapsedRealtimeNanos = 1 + i * 1_000_000_000L
                })
                now += 1_000
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1_000))
            }
            compose.activity.setContent { sports.active.value?.let { androidx.compose.foundation.lazy.LazyColumn { item { LiveSportCard(it, sports) } } } }
        }
        compose.onNodeWithText("Top speed", ignoreCase = true, substring = true).assertExists()
        compose.onNodeWithText("Distance by speed", ignoreCase = true).assertExists()
        compose.runOnUiThread { assertTrue(sports.finish()) }
        val session = saved.first() as SessionRecord
        assertEquals(270.0, session.summary[Metric.DISTANCE]!!, 15.0)
        assertEquals(10.8, session.tags.getValue("result.topSpeed").toDouble(), 0.1)
        compose.runOnUiThread { compose.activity.setContent { FitCard { PluginResults(plugin.sport!!, plugin.sport!!.savedResults(session), plugin.color) } } }
        compose.onNodeWithText("Efforts", ignoreCase = true).assertExists()
    }

    @Test fun `soccer leaves the phone's GPS off unless asked`() {
        ContentLibrary.install(ContentPack.parse(text("soccer")))
        val plugin = InstalledPlugin.list().single()
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACTIVITY_RECOGNITION)
        val gps = shadowOf(app.getSystemService(android.location.LocationManager::class.java))
        compose.runOnUiThread { compose.activity.setContent { InstalledPluginScreen(app, plugin.id) {} } }
        compose.onNodeWithText(tr("Start")).performClick()
        compose.onNodeWithText("Not on me (band)").assertExists()
        compose.onNodeWithText("or only time and heart rate count", substring = true).assertExists()
        compose.onAllNodesWithText(tr("Cancel")).onFirst().performClick()
        compose.runOnUiThread {
            app.liveSports.start(plugin.sport!!, Effort.MODERATE, emptyMap())
            assertTrue(!app.liveSports.usesGps && app.liveSports.active.value!!.fromBand)
            assertTrue(gps.getRequestLocationUpdateListeners().isEmpty())
            app.liveSports.discard()
            app.liveSports.start(plugin.sport!!, Effort.MODERATE, mapOf("phone" to "outdoors"))
            assertTrue(app.liveSports.usesGps && !app.liveSports.active.value!!.fromBand)
            assertTrue(gps.getRequestLocationUpdateListeners().isNotEmpty())
            app.liveSports.discard()
        }
    }

    @Test fun `every plugin that is on offers its information for AI requests`() {
        val builtIn = app.promptInfo()
        assertEquals(builtIn.size, builtIn.map { it.id }.toSet().size)
        assertTrue(builtIn.all { it.onByDefault })
        // Bluetooth sensors only add to other plugins' workouts, and the assistant is who gets it: they have nothing of their own.
        assertEquals(app.plugins.map { it.manifest.id }.toSet() - SensorsPlugin.ID - PlannerController.ID, builtIn.map { it.pluginId }.toSet())
        builtIn.forEach { it.render(app.records.live.value, System.currentTimeMillis()) }

        ContentLibrary.install(ContentPack.parse(text("tennis")))
        ContentLibrary.install(ContentPack.parse(text("thermometer")))
        val installed = app.promptInfo().drop(builtIn.size)
        assertEquals(setOf("installed.example-tennis/sessions", "installed.example-thermometer/readings"), installed.map { it.id }.toSet())
        assertTrue(installed.none { it.onByDefault })
        app.setPluginOn(ManualActivityPlugin.ID, false)
        assertTrue(app.promptInfo().none { it.pluginId == ManualActivityPlugin.ID })
        app.setPluginOn(ManualActivityPlugin.ID, true)
    }

    @Test fun `typed readings must be in range`() {
        ContentLibrary.install(ContentPack.parse(text("thermometer")))
        val plugin = InstalledPlugins.devices.items.single()
        var typed = 0.0
        compose.runOnUiThread { compose.activity.setContent { AddReadingDialog(plugin, { typed = it }, {}) } }
        compose.onNodeWithText("Body temperature (°C)").performTextReplacement("50")
        compose.onNodeWithText(tr("Save")).performClick()
        assertEquals("out of range", 0.0, typed, 0.0)
        compose.onNodeWithText("Body temperature (°C)").performTextReplacement("37,9")
        compose.onNodeWithText(tr("Save")).performClick()
        assertEquals(37.9, typed, 0.0)
    }
}
