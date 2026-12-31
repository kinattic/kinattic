package app.fittrack.app

import app.fittrack.app.ui.ControllerButtonsSheet
import app.fittrack.homegym.android.GymController
import app.fittrack.run.android.RunController
import app.fittrack.smarttrainer.android.SmartTrainerController
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.plugin.Gesture
import app.fittrack.plugin.CommonActions
import app.fittrack.plugin.ButtonGestures
import app.fittrack.plugin.ButtonEvent
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fittrack.app.plugins.DeviceConversation
import app.fittrack.app.plugins.DeviceRadio
import app.fittrack.app.ui.DocsScreen
import app.fittrack.app.ui.ButtonChoice
import app.fittrack.app.ui.gestureLabel
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.InstalledPluginScreen
import app.fittrack.app.ui.cardChoices
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.plugin.DeviceRegistration
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.WorkoutControl
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.Effort
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.bikeride.BikeStatus
import app.fittrack.run.RunGoal
import app.fittrack.run.RunKind
import app.fittrack.run.RunStatus
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.android.MovementController
import app.fittrack.smarttrainer.ride.RidePhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** The Zwift Click plugin and a trainer ride, which know nothing of each other, with a pretend controller. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ControllerTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp
    private val trainer get() = app.smartTrainer.controller
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val pack = ContentPack.parse(File(root, "plugins/examples/zwift-click.fittrack").readText())
    private val scope = CoroutineScope(Dispatchers.Default)

    @After fun end() {
        scope.cancel()
        app.sensors.hub.release("gym")
        trainer.stopRide()
        waitFor("end of the ride") { trainer.ride.value.let { it == null || it.phase == RidePhase.FINISHED } }
        trainer.clearRide()
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val limit = System.currentTimeMillis() + 30_000
        while (!done()) {
            check(System.currentTimeMillis() < limit) { "no $what: ${trainer.ride.value?.run { "$phase at $targetW W" }}" }
            Thread.sleep(5)
        }
    }

    /** The plugin's code on a pretend controller, connected to the hub as the app does it. */
    private inner class Click(plugin: DevicePlugin) : DeviceRadio, DeviceConversation.Listener {
        val sent = CopyOnWriteArrayList<String>()
        /** What the hub was told, whether or not a workout wanted it. */
        val pressed = CopyOnWriteArrayList<String>()
        val hub: DeviceRegistration = app.sensors.hub.register(plugin.provenanceId).apply {
            offers(plugin.gives, plugin.precision, plugin.controls)
            show(listOf(SensorDevice("C", "Zwift Click", setOf(SensorKind.CONTROLLER), connected = true)))
        }
        private val presses = plugin.characteristics.getValue("presses").second
        private val talk = DeviceConversation(plugin, this, plugin.session(HashMap()), paired = true, on = this)

        init {
            // Installed, so the sports start from what its buttons used to do.
            ContentLibrary.install(pack)
            scope.launch { talk.run() }
            waitFor("greeting") { sent.isNotEmpty() }
            scope.launch { hub.wantedControls.collect { talk.wanted(emptySet(), it) } }
        }

        fun buttons(hex: String) = talk.notified(presses, DevicePlugin.bytes("23 08 $hex FF FF FF 0F"))
        /** The first two bytes of the bit map. */
        fun bitMap(twoBytes: String) = talk.notified(presses, DevicePlugin.bytes("23 08 $twoBytes FF FF 0F"))
        fun tap(hex: String) { buttons(hex); buttons(hex); buttons("FF") }

        override suspend fun subscribe(service: UUID, characteristic: UUID, indicate: Boolean) = Unit
        override suspend fun write(service: UUID, characteristic: UUID, bytes: ByteArray, withResponse: Boolean) { sent += bytes.joinToString("") { "%02X".format(it) } }
        override suspend fun read(service: UUID, characteristic: UUID) = ByteArray(0)
        override suspend fun bond() = Unit
        override fun properties(service: UUID, characteristic: UUID) = 0
        override fun reading(value: Double) = Unit
        override fun sensor(metric: Metric, value: Double) = Unit
        override fun press(control: WorkoutControl) { hub.press("C", control); pressed += control.name }
        override fun button(key: String, down: Boolean?) { hub.button("C", key, down); pressed += "$key $down" }
        override fun question(text: String?) = Unit
        override fun paired() = Unit
        override fun remember() = Unit
    }

    @Test fun `Y and B change the power of a ride by a step`() {
        val click = Click(InstalledPlugins.devices.read(pack).single())
        assertEquals("526964654F6E0203", click.sent.single())
        // Another workout runs that has no use for buttons: they do nothing.
        app.sensors.hub.acquire("gym", SensorHub.FOR_WORKOUTS)
        click.tap("BF")
        // Or it would count for the ride that starts next.
        waitFor("press in vain") { click.pressed.size == 2 }
        assertEquals(emptySet<WorkoutControl>(), click.hub.wantedControls.value)

        trainer.startRide(null)
        waitFor("ride") { click.hub.wantedControls.value.size == 3 && trainer.ride.value?.phase == RidePhase.RIDING }
        val before = trainer.ride.value!!.targetW
        click.tap("BF"); click.tap("BF")
        waitFor("more power") { trainer.ride.value!!.targetW == before + 20 }
        click.tap("DF")
        waitFor("less power") { trainer.ride.value!!.targetW == before + 10 }
        click.tap("EF")
        waitFor("pause") { trainer.ride.value?.phase == RidePhase.PAUSED }
        click.tap("EF")
        waitFor("going on") { trainer.ride.value?.phase == RidePhase.RIDING }

        trainer.stopRide()
        waitFor("end") { click.hub.wantedControls.value.isEmpty() }
        assertTrue("a controller measures nothing, so it is not among the ride's sensors", trainer.lastFinished.value?.sensorNames.orEmpty().none { "Click" in it })
        click.hub.show(emptyList())
    }

    @Test fun `each sport links buttons to its own actions, from its settings`() {
        val plugin = InstalledPlugins.devices.read(pack).single()
        val id = plugin.provenanceId
        // What 0.1.352 kept in the controller's settings is where the sports start.
        app.pluginAnswers.set(id, ButtonChoice.setting("Y"), "PAUSE")
        val click = Click(plugin)
        fun key(button: String, g: Gesture = Gesture.PRESS) = ButtonEvent.key(id, button, g)
        assertEquals(mapOf(CommonActions.PAUSE to listOf(key("Y")), CommonActions.POWER_DOWN to listOf(key("B"))), app.controllerMappings.of(SmartTrainerController.SPORT))
        assertEquals(mapOf(CommonActions.PAUSE to listOf(key("Y"))), app.controllerMappings.of(RunController.SPORT))
        assertEquals(emptyMap<String, List<String>>(), app.controllerMappings.of(GymController.SPORT))

        // "Press it now": the next button pressed is the one.
        compose.runOnUiThread { compose.activity.setContent { ControllerButtonsSheet(app, GymController.actions) {} } }
        compose.onNodeWithText(tr("Tick off the next set")).performClick()
        compose.onNodeWithText(tr("Press it now")).assertExists()
        compose.waitForIdle()
        click.bitMap("FF FD"); click.bitMap("FF FF")
        compose.waitUntil(10_000) { app.controllerMappings.of(GymController.SPORT)[GymController.TICK_SET] == listOf(key("Z")) }
        // A second button does the same: any number of buttons, of any controllers, can do one action.
        click.tap("BF")
        compose.waitUntil(10_000) { app.controllerMappings.of(GymController.SPORT)[GymController.TICK_SET] == listOf(key("Z"), key("Y")) }
        compose.runOnUiThread { compose.activity.setContent {} }
        compose.waitForIdle()

        // A long press of Z, on this one device only, raises the power on a ride by the power step of the ride settings; a short one does nothing there.
        app.controllerMappings.set(SmartTrainerController.SPORT, CommonActions.POWER_UP, ButtonEvent.key(ButtonEvent.device(id, "C"), "Z", Gesture.LONG))
        app.settingsOf(SmartTrainerPlugin.ID).putString(SmartTrainerController.KEY_POWER_STEP, "25")
        trainer.startRide(null)
        waitFor("ride") { click.hub.wantedControls.value.isNotEmpty() && trainer.ride.value?.phase == RidePhase.RIDING }
        val before = trainer.ride.value!!.targetW
        click.bitMap("FF FD"); Thread.sleep(ButtonGestures.LONG_MS + 300); click.bitMap("FF FF")
        waitFor("more power from a long Z") { trainer.ride.value!!.targetW == before + 25 }
        click.bitMap("FF FD"); click.bitMap("FF FF")
        Thread.sleep(ButtonGestures.LONG_MS + 300)
        assertEquals(before + 25, trainer.ride.value!!.targetW)
        // Y is pause on rides now, as it was chosen in 0.1.352.
        click.tap("BF")
        waitFor("pause from Y") { trainer.ride.value?.phase == RidePhase.PAUSED }
        trainer.stopRide()
        waitFor("end") { click.hub.wantedControls.value.isEmpty() }
        click.hub.show(emptyList())
    }

    @Test fun `A pauses a run and an outdoor ride and goes on`() {
        val click = Click(InstalledPlugins.devices.read(pack).single())
        fun check(what: String, controller: MovementController<*, *, *>, paused: () -> Boolean?) {
            compose.waitUntil(10_000) { controller.isRecording && click.hub.wantedControls.value.isNotEmpty() }
            click.tap("BF")
            click.tap("EF")
            compose.waitUntil("$what paused", 10_000) { paused() == true }
            click.tap("EF")
            compose.waitUntil("$what goes on", 10_000) { paused() == false }
            compose.runOnUiThread { controller.discard() }
            waitFor("end of the $what") { click.hub.wantedControls.value.isEmpty() }
        }
        compose.runOnUiThread { app.run.controller.start(RunKind.TREADMILL, RunGoal.Free) }
        check("run", app.run.controller) { app.run.controller.active.value?.let { it.status == RunStatus.PAUSED } }
        compose.runOnUiThread { app.bikeRide.controller.start(DistanceUnit.KM) }
        check("ride", app.bikeRide.controller) { app.bikeRide.controller.active.value?.let { it.status == BikeStatus.PAUSED } }
        click.hub.show(emptyList())
    }

    /** A controller with a pause button; what it is does not matter to either side. */
    private fun pauseButton() = app.sensors.hub.register("button").apply {
        offers(emptySet(), controls = setOf(WorkoutControl.PAUSE))
        show(listOf(SensorDevice("P", "Button", setOf(SensorKind.CONTROLLER), connected = true)))
    }

    @Test fun `pause works the same in a trainer ride and in a sport from a file`() {
        val button = pauseButton()
        // An older controller's buttons are named by their command; nothing is linked to one that is not installed.
        app.controllerMappings.set(SmartTrainerController.SPORT, CommonActions.PAUSE, ButtonEvent.key("button", "PAUSE", Gesture.PRESS))
        trainer.startRide(null)
        waitFor("ride") { button.wantedControls.value.isNotEmpty() && trainer.ride.value?.phase == RidePhase.RIDING }
        button.press("P", WorkoutControl.PAUSE)
        waitFor("pause") { trainer.ride.value?.phase == RidePhase.PAUSED }
        button.press("P", WorkoutControl.PAUSE)
        waitFor("going on") { trainer.ride.value?.phase == RidePhase.RIDING }
        trainer.stopRide()
        waitFor("end") { button.wantedControls.value.isEmpty() }

        ContentLibrary.install(ContentPack.parse(File(root, "plugins/examples/soccer.fittrack").readText()))
        val soccer = InstalledPlugins.sports.items.single()
        app.controllerMappings.set(soccer.provenanceId, CommonActions.PAUSE, ButtonEvent.key("button", "PAUSE", Gesture.PRESS))
        compose.runOnUiThread { app.liveSports.start(soccer, Effort.MODERATE, emptyMap()) }
        waitFor("match") { button.wantedControls.value == setOf(WorkoutControl.PAUSE) }
        button.press("P", WorkoutControl.PAUSE)
        compose.waitUntil(10_000) { app.liveSports.active.value?.paused == true }
        button.press("P", WorkoutControl.PAUSE)
        compose.waitUntil(10_000) { app.liveSports.active.value?.paused == false }
        compose.runOnUiThread { app.liveSports.discard() }
        button.show(emptyList())
    }

    @Test fun `the guide of an installed plugin is part of the app's guide and opens from its page`() {
        ContentLibrary.install(pack)
        var opened = ""
        val plugin = InstalledPlugin.list().single()
        compose.runOnUiThread { compose.activity.setContent { InstalledPluginScreen(app, plugin.id, onOpenGuide = { opened = it }) } }
        compose.onNodeWithContentDescription(tr("User guide")).performClick()
        assertEquals("user-guide.md#plugin-zwift-click-v2", opened)
        compose.runOnUiThread { compose.activity.setContent { DocsScreen(opened) {} } }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("That is up to each sport", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `a controller has a page to pair it, and no numbers anywhere`() {
        ContentLibrary.install(pack)
        val plugin = InstalledPlugin.list().single()
        compose.runOnUiThread { compose.activity.setContent { InstalledPluginScreen(app, plugin.id) } }
        compose.onNodeWithText("Zwift Click v2").assertExists()
        compose.onNodeWithText(tr("Pair a device")).assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText(tr("Add a reading")).fetchSemanticsNodes().isEmpty())
        assertTrue(cardChoices(listOf(plugin), emptySet()).none { it.id == plugin.id })
        assertTrue(app.promptInfo().none { it.pluginId == plugin.id })
    }

    @Test fun `a controller pairs several devices, each with a name, and each can be linked on its own`() {
        ContentLibrary.install(pack)
        val plugin = InstalledPlugins.devices.read(pack).single()
        val id = plugin.provenanceId
        val devices = app.installedDevices
        devices.pair(plugin, "AA", "Zwift Click")
        waitFor("first") { devices.all.value[plugin.id]?.size == 1 }
        devices.pair(plugin, "BB", "Zwift Click")
        devices.pair(plugin, "BB", "Zwift Click") // the same one again changes nothing
        waitFor("second") { devices.all.value[plugin.id]?.size == 2 }
        devices.rename(plugin, "AA", "Click left")
        devices.rename(plugin, "BB", "Click right")
        waitFor("names") { devices.all.value[plugin.id]?.map { it.shown } == listOf("Click left", "Click right") }

        val mappings = app.controllerMappings
        val c = mappings.controllers().single { it.id == id }
        assertEquals(listOf("Click left", "Click right"), c.devices.map { it.name })
        // Pressed on one of two, a button is linked on that device only.
        val pressed = ButtonEvent(id, "BB", "Zwift Click", "Y", Gesture.PRESS)
        assertEquals(pressed.deviceKey, mappings.keyFor(pressed))
        mappings.add(GymController.SPORT, GymController.SKIP_REST, pressed.deviceKey)
        mappings.add(GymController.SPORT, GymController.SKIP_REST, ButtonEvent.key(id, "A", Gesture.DOUBLE))
        assertEquals(listOf("Click right · Y · ${tr("Press")}", "Zwift Click v2 · A · ${tr("Double press")}"),
            mappings.of(GymController.SPORT)[GymController.SKIP_REST]!!.map { mappings.describe(it) { g -> gestureLabel(g) } })
        assertEquals(GymController.SKIP_REST, mappings.bindings(GymController.SPORT)[pressed.deviceKey])
        // The same button on another action leaves the first one.
        mappings.add(GymController.SPORT, GymController.TICK_SET, pressed.deviceKey)
        assertEquals(listOf(ButtonEvent.key(id, "A", Gesture.DOUBLE)), mappings.of(GymController.SPORT)[GymController.SKIP_REST])

        // Forgetting the first moves the second into its place, with its name.
        devices.forget(plugin, "AA")
        waitFor("one left") { devices.all.value[plugin.id]?.map { it.shown } == listOf("Click right") }
        assertEquals("BB", devices.devices.value[plugin.id]?.address)
        devices.forget(plugin)
        waitFor("none") { devices.all.value[plugin.id].isNullOrEmpty() }
    }
}
