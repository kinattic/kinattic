package app.fittrack.app.plugins

import app.fittrack.plugin.ButtonEvent
import app.fittrack.plugin.CommonActions
import app.fittrack.plugin.ControllerButton
import app.fittrack.plugin.Gesture
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.SportActions
import app.fittrack.plugin.WorkoutControl
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.InstalledPlugins
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** One paired device of a controller, for people with more than one of the same kind. [id] names it in mappings. */
data class ControllerDevice(val id: String, val address: String, val name: String)

/**
 * A controller that is installed and on, with the buttons the sports can link. [id] is the name it registered
 * under; [devices] are its paired devices, each of which can be linked on its own when there are several.
 */
data class ControllerInfo(val id: String, val name: String, val buttons: List<ControllerButton>, internal val plugin: DevicePlugin, val devices: List<ControllerDevice> = emptyList())

/**
 * Which controller buttons do which action, per sport: what each sport's "Controller buttons" settings keep. Saved
 * as action id to a list of [ButtonEvent] keys: any number of buttons, of any controllers, can do one action, and a
 * button does one action per sport. A key names a button of every device of a controller, or of one device only
 * (see [ButtonEvent.deviceKey]). A sport nobody set up yet starts from what the controllers used to do: a button
 * whose older command (from its plugin file, or its choice in 0.1.352) has an action of the same id in the sport.
 * Nothing here knows a controller or a sport by name: both come from what is installed.
 */
class ControllerMappings(
    private val store: PluginSettings,
    private val devicesOf: (pluginId: String) -> List<PairedDevice> = { emptyList() },
    private val sports: () -> List<SportActions>,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), ListSerializer(String.serializer()))
    /** How 0.1.354 kept them: one button per action. */
    private val older = MapSerializer(String.serializer(), String.serializer())
    private val _version = MutableStateFlow(0)
    /** Changes with every change, so pages follow. */
    val version: StateFlow<Int> get() = _version

    /** The controllers that are installed and on. */
    fun controllers(): List<ControllerInfo> = InstalledPlugins.devices.items.filter { it.isController }.map { p ->
        val buttons = p.buttons.map { ControllerButton(it.key, p.pack.text(it.label)) }.ifEmpty { p.controls.map { ControllerButton(it.name, legacyLabel(it)) } }
        val devices = devicesOf(p.id).map { ControllerDevice(ButtonEvent.device(p.provenanceId, it.address), it.address, it.shown) }
        ControllerInfo(p.provenanceId, p.label, buttons, p, devices)
    }

    /** Action id to the button events that do it, as the person set it, else as it starts. */
    fun of(sport: String): Map<String, List<String>> {
        val saved = store.getString(KEY + sport) ?: return defaults(sport)
        return runCatching { json.decodeFromString(serializer, saved) }.getOrNull()
            ?: runCatching { json.decodeFromString(older, saved).mapValues { listOf(it.value) } }.getOrDefault(emptyMap())
    }

    /** Adds [event] to the buttons of [action]; it leaves whatever action it did in this sport before. */
    fun add(sport: String, action: String, event: String) = change(sport) { now ->
        now.mapValues { (_, l) -> l - event }.toMutableMap().also { it[action] = it[action].orEmpty() + event }
    }

    /** Takes [event] off [action]. */
    fun remove(sport: String, action: String, event: String) = change(sport) { now -> now.toMutableMap().also { it[action] = it[action].orEmpty() - event } }

    /** Takes every button off [action]. */
    fun clear(sport: String, action: String) = change(sport) { now -> now - action }

    /** Links [action] to [event] alone, or to nothing. */
    fun set(sport: String, action: String, event: String?) {
        clear(sport, action)
        if (event != null) add(sport, action, event)
    }

    private fun change(sport: String, how: (Map<String, List<String>>) -> Map<String, List<String>>) {
        val now = how(of(sport)).filterValues { it.isNotEmpty() }
        store.putString(KEY + sport, json.encodeToString(serializer, now))
        _version.value++
    }

    /** Button event to action id, for the hub. */
    fun bindings(sport: String): Map<String, String> = of(sport).entries.flatMap { (action, events) -> events.map { it to action } }.toMap()

    /** The key to save for a button pressed on a device: that device alone when its controller has more than one. */
    fun keyFor(event: ButtonEvent): String =
        if ((controllers().firstOrNull { it.id == event.controller }?.devices?.size ?: 0) > 1) event.deviceKey else event.key

    /** What the person sees for an event: "Zwift Click v2 · Y · Long press", or "Click left · Y · Press". Null when its controller is gone. */
    fun describe(event: String, labelOf: (Gesture) -> String): String? {
        val (c, b, g) = ButtonEvent.parse(event) ?: return null
        val (id, address) = ButtonEvent.split(c)
        val controller = controllers().firstOrNull { it.id == id } ?: return null
        val name = if (address == null) controller.name else controller.devices.firstOrNull { it.address == address }?.name ?: return null
        val button = controller.buttons.firstOrNull { it.key == b }?.label ?: b
        return listOf(name, button, labelOf(g)).joinToString(" · ")
    }

    private fun defaults(sport: String): Map<String, List<String>> {
        val ids = sports().firstOrNull { it.sport == sport }?.actions?.map { it.id }.orEmpty().toSet()
        val out = LinkedHashMap<String, List<String>>()
        controllers().forEach { c ->
            val chosen = InstalledPlugins.savedButtons(c.id)
            c.buttons.forEach { b ->
                val command = when {
                    c.plugin.buttons.isEmpty() -> b.key
                    else -> chosen[b.key] ?: c.plugin.buttons.first { it.key == b.key }.default
                }
                val action = WorkoutControl.entries.firstOrNull { it.name == command }?.let(CommonActions::of)
                if (action != null && action in ids && action !in out) out[action] = listOf(ButtonEvent.key(c.id, b.key, Gesture.PRESS))
            }
        }
        return out
    }

    companion object {
        private const val KEY = "sport."
        /** How a button of an older controller file is called: by its command. */
        var legacyLabel: (WorkoutControl) -> String = { it.name }
    }
}
