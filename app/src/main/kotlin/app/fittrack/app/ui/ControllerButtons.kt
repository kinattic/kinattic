package app.fittrack.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.plugins.ControllerInfo
import app.fittrack.plugin.ButtonEvent
import app.fittrack.plugin.Gesture
import app.fittrack.plugin.SportAction
import app.fittrack.plugin.SportActions
import app.fittrack.plugin.WorkoutControl
import app.fittrack.plugin.tr
import app.fittrack.ui.FitColors
import app.fittrack.ui.SettingChoice
import app.fittrack.ui.SettingHeading
import app.fittrack.ui.SettingLink
import app.fittrack.ui.SettingNote
import app.fittrack.ui.SettingsSheet

/** Names of the commands of plugin files of API 7 to 11, for the buttons of older controller files. */
object ButtonChoice {
    private const val PREFIX = "button."
    /** Where 0.1.352 kept a button's choice, in the controller's own settings. Read once, to carry it over. */
    fun setting(key: String) = PREFIX + key
    fun key(setting: String) = setting.removePrefix(PREFIX)

    fun label(command: String): String = when (WorkoutControl.entries.firstOrNull { it.name == command }) {
        null -> tr("Nothing")
        WorkoutControl.POWER_UP -> tr("Power up")
        WorkoutControl.POWER_DOWN -> tr("Power down")
        WorkoutControl.PAUSE -> tr("Pause and go on")
    }
}

fun gestureLabel(g: Gesture): String = when (g) {
    Gesture.PRESS -> tr("Press")
    Gesture.LONG -> tr("Long press")
    Gesture.DOUBLE -> tr("Double press")
}

/** "Controller buttons" in the settings of the sports among [ids] that have actions, before their switches. */
@Composable
internal fun ControllerButtonsEntries(app: FitTrackApp, ids: List<String>) {
    val sports = remember(ids) { ids.flatMap(app::sportActionsOf) }
    if (sports.isEmpty()) return
    val version by app.controllerMappings.version.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<SportActions?>(null) }
    sports.forEach { s ->
        val linked = remember(version, s) { app.controllerMappings.of(s.sport).keys.count { id -> s.actions.any { it.id == id } } }
        SettingLink(
            if (sports.size > 1) tr("Controller buttons: {0}", s.title) else tr("Controller buttons"),
            if (linked == 0) tr("No button linked yet") else tr("{0} of {1} actions on a button", linked, s.actions.size),
            tr("Choose"), FitColors.Accent,
        ) { open = s }
    }
    open?.let { ControllerButtonsSheet(app, it) { open = null } }
}

/** The actions of one sport, each with the controller buttons that do it, and how far the actions with a step go. */
@Composable
internal fun ControllerButtonsSheet(app: FitTrackApp, sport: SportActions, onDismiss: () -> Unit) {
    val mappings = app.controllerMappings
    val version by mappings.version.collectAsStateWithLifecycle()
    val devices by app.installedDevices.all.collectAsStateWithLifecycle()
    val controllers = remember(version, devices) { mappings.controllers() }
    val now = remember(version, devices) { mappings.of(sport.sport) }
    var picking by remember { mutableStateOf<SportAction?>(null) }
    SettingsSheet(tr("Controller buttons"), onDismiss, inner = true) {
        SettingNote(tr("Link buttons of your controllers to what they should do in {0}. One action can have buttons on several controllers. A button does one thing here, and can do something else in another sport.", sport.title))
        if (controllers.isEmpty()) SettingNote(tr("No controller yet. Add one, such as the Zwift Click v2, under Settings, Plugins, and pair it on its page."))
        sport.actions.forEach { a ->
            val linked = now[a.id].orEmpty().mapNotNull { mappings.describe(it, ::gestureLabel) }
            SettingLink(a.label, linked.joinToString(", ").ifEmpty { tr("No button") }, tr("Choose"), FitColors.Accent) { picking = a }
        }
    }
    picking?.let { a -> ButtonPicker(app, sport, a, controllers) { picking = null } }
}

/**
 * The buttons of one action: those linked, each with Remove, and a new one, pressed on a controller or chosen from
 * the lists. A controller with several paired devices offers each one, and all of them together.
 */
@Composable
private fun ButtonPicker(app: FitTrackApp, sport: SportActions, action: SportAction, controllers: List<ControllerInfo>, onDismiss: () -> Unit) {
    val hub = app.sensors.hub
    val mappings = app.controllerMappings
    val version by mappings.version.collectAsStateWithLifecycle()
    val linked = remember(version) { mappings.of(sport.sport)[action.id].orEmpty() }
    // While this is open, any press, long press or double press of any controller adds that button.
    DisposableEffect(Unit) { hub.learn(true); onDispose { hub.learn(false) } }
    LaunchedEffect(Unit) { hub.buttons.collect { e -> mappings.add(sport.sport, action.id, mappings.keyFor(e)) } }
    /** Where a button can come from: each controller, and each of its devices when it has several. */
    val sources = remember(controllers) {
        controllers.flatMap { c ->
            if (c.devices.size > 1) listOf(Source(c.id, tr("{0}: every device", c.name), c)) + c.devices.map { Source(it.id, it.name, c) }
            else listOf(Source(c.id, c.name, c))
        }
    }
    var source by remember { mutableStateOf(sources.firstOrNull()) }
    var button by remember { mutableStateOf(source?.controller?.buttons?.firstOrNull()?.key) }
    var gesture by remember { mutableStateOf(Gesture.PRESS) }
    SettingsSheet(action.label, onDismiss, inner = true) {
        if (linked.isEmpty()) SettingNote(tr("No button"))
        linked.forEach { e ->
            SettingLink(mappings.describe(e, ::gestureLabel) ?: e, "", tr("Remove"), FitColors.Accent) { mappings.remove(sport.sport, action.id, e) }
        }
        SettingHeading(tr("Press it now"))
        SettingNote(if (controllers.isEmpty()) tr("No controller yet. Add one, such as the Zwift Click v2, under Settings, Plugins, and pair it on its page.")
            else tr("Press, hold or double press a button on any of your controllers to add it. It has to be awake and connected."))
        if (sources.isNotEmpty()) {
            SettingHeading(tr("Or choose it"))
            if (sources.size > 1) SettingChoice(tr("Controller"), sources, source ?: sources.first(), { it.name }) { source = it; button = it.controller.buttons.firstOrNull()?.key }
            source?.controller?.let { c -> if (c.buttons.isNotEmpty()) SettingChoice(tr("Button"), c.buttons.map { it.key }, button ?: c.buttons.first().key, { k -> c.buttons.first { it.key == k }.label }) { button = it } }
            SettingChoice(tr("How"), Gesture.entries, gesture, ::gestureLabel) { gesture = it }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (linked.isNotEmpty()) OutlinedButton(onClick = { mappings.clear(sport.sport, action.id) }) { Text(tr("No button")) }
            val s = source
            val b = button
            Button(enabled = s != null && b != null, onClick = { if (s != null && b != null) mappings.add(sport.sport, action.id, ButtonEvent.key(s.id, b, gesture)) }) { Text(tr("Add")) }
        }
    }
}

private data class Source(val id: String, val name: String, val controller: ControllerInfo)
