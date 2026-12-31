package app.fittrack.app.plugins

import android.content.Context
import app.fittrack.content.ContentLibrary
import app.fittrack.plugin.BandAddress
import app.fittrack.plugin.DeviceRegistration
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.WorkoutControl
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.CodeException
import app.fittrack.shared.android.GattClient
import kotlinx.coroutines.CancellationException
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.shared.android.BlePermissions
import app.fittrack.shared.android.DeviceLink
import app.fittrack.shared.android.LinkStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** The device paired with one installed plugin. */
data class PairedDevice(
    val address: String,
    val name: String,
    val connected: Boolean = false,
    val error: String? = null,
    /** Something the plugin's code asks the person, such as the code on the device's screen. */
    val question: String? = null,
    /** The plugin's code gave up; only [InstalledDevices.retry] or opening the app again starts it. */
    val stopped: Boolean = false,
    /** What the person calls it, such as "Click left", when they have more than one. */
    val label: String? = null,
) {
    /** What the app shows for it. */
    val shown: String get() = label ?: name
}

/**
 * Runs the device plugins people install from a file. The file describes the hardware or brings code
 * for its protocol; the app does the Bluetooth, asks the plugin what a packet says and stores the
 * readings. Paired devices are connected while the app is visible, as thermometers and the like only
 * wake up to send a reading. Those that give live values stay connected during a workout too, and
 * register with the shared [hub], where every activity finds them and says what it wants measured.
 * Bands and watches have more to say and are kept by [Watches].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InstalledDevices(
    private val context: Context,
    private val settings: (id: String) -> PluginSettings,
    private val save: (Record) -> Unit,
    private val hub: SensorHub,
    private val log: (String) -> Unit,
) {
    /**
     * One paired device of a plugin. A plugin pairs one device, a controller as many as the person likes: the first
     * is kept where it always was, the others under their address ([suffix]), so two Clicks can do different things.
     */
    private data class Slot(val plugin: DevicePlugin, val device: PairedDevice, val first: Boolean) {
        val id: String get() = if (first) plugin.id else plugin.id + "#" + device.address
        val suffix: String get() = if (first) "" else "." + device.address
    }

    private class Link(val plugin: DevicePlugin, val paired: PairedDevice, val link: DeviceLink, val watcher: Job) {
        var conversation: DeviceConversation? = null
        var job: Job? = null
        fun stop() { job?.cancel(); watcher.cancel(); link.stop() }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val links = HashMap<String, Link>()
    private val lastSaved = HashMap<String, Long>()
    private val lastPress = HashMap<String, Long>()
    private var visible = false
    /** Slots whose code gave up. */
    private val stopped = HashSet<String>()
    /** Plugins that give live values, by id, as the hub knows them. */
    private val shared = HashMap<String, Shared>()
    private class Shared(val hub: DeviceRegistration, val watcher: Job)

    /** Every paired device, by slot id. */
    private val slots = MutableStateFlow<Map<String, Slot>>(emptyMap())
    private val _devices = MutableStateFlow<Map<String, PairedDevice>>(emptyMap())
    /** The (first) paired device of each plugin, by plugin id. */
    val devices: StateFlow<Map<String, PairedDevice>> = _devices.asStateFlow()
    private val _all = MutableStateFlow<Map<String, List<PairedDevice>>>(emptyMap())
    /** All paired devices of each plugin, by plugin id: more than one only for controllers. */
    val all: StateFlow<Map<String, List<PairedDevice>>> = _all.asStateFlow()

    private val _weighIns = MutableSharedFlow<Double>(extraBufferCapacity = 8)
    /** Weights in kg as the scales among these devices send them. */
    val weighIns: SharedFlow<Double> = _weighIns.asSharedFlow()

    init {
        // Installing, updating, turning off or deleting a plugin starts or stops its device.
        scope.launch { ContentLibrary.state.collect { refresh() } }
    }

    /** Ends all work, also what is still queued, and waits for the step that is running. Only for when the app itself ends. */
    fun close() { runBlocking { withTimeoutOrNull(2_000) { scope.coroutineContext.job.cancelAndJoin() } } }

    fun setForeground(on: Boolean) { scope.launch { if (on && !visible) stopped.clear(); visible = on; refresh() } }

    /** Pairs a device: in place of the one before, or for a controller, next to the ones it has. */
    fun pair(plugin: DevicePlugin, address: String, name: String) {
        if (!plugin.isController || _all.value[plugin.id].isNullOrEmpty()) return change(plugin, "$address|$name")
        scope.launch {
            val store = settings(plugin.provenanceId)
            val more = moreOf(store)
            if (store.getString(KEY)?.substringBefore('|') == address || more.any { it.substringBefore('|') == address }) return@launch
            store.putString(KEY_MORE, (more + "$address|$name").joinToString("\n"))
            refresh()
        }
    }

    /** Forgets every device of the plugin. */
    fun forget(plugin: DevicePlugin) {
        scope.launch {
            val store = settings(plugin.provenanceId)
            moreOf(store).forEach { drop(store, it.substringBefore('|')) }
            store.putString(KEY_MORE, null)
        }
        change(plugin, null)
    }

    /** Forgets one device of the plugin; the next one takes the first place. */
    fun forget(plugin: DevicePlugin, address: String) {
        scope.launch {
            val store = settings(plugin.provenanceId)
            val more = moreOf(store)
            if (store.getString(KEY)?.substringBefore('|') == address) {
                val next = more.firstOrNull()
                if (next != null) {
                    val a = next.substringBefore('|')
                    store.putString(KEY, next)
                    store.putString(KEY_PAIRED, store.getString("$KEY_PAIRED.$a"))
                    store.putString(KEY_MEMORY, store.getString("$KEY_MEMORY.$a"))
                    store.putString(KEY_LABEL, store.getString("$KEY_LABEL.$a"))
                    drop(store, a)
                    store.putString(KEY_MORE, more.drop(1).joinToString("\n").ifEmpty { null })
                } else {
                    store.putString(KEY, null); store.putString(KEY_PAIRED, null); store.putString(KEY_MEMORY, null); store.putString(KEY_LABEL, null)
                }
            } else {
                drop(store, address)
                store.putString(KEY_MORE, more.filter { it.substringBefore('|') != address }.joinToString("\n").ifEmpty { null })
            }
            links.entries.filter { it.value.plugin.id == plugin.id }.map { it.key }.forEach { links.remove(it)?.stop() }
            stopped.removeAll { it == plugin.id || it.startsWith(plugin.id + "#") }
            refresh()
        }
    }

    /** What the person calls one device of a plugin; blank goes back to the device's own name. */
    fun rename(plugin: DevicePlugin, address: String, label: String) {
        scope.launch {
            val store = settings(plugin.provenanceId)
            val first = store.getString(KEY)?.substringBefore('|') == address
            store.putString(if (first) KEY_LABEL else "$KEY_LABEL.$address", label.trim().take(40).ifEmpty { null })
            refresh()
        }
    }

    private fun moreOf(store: PluginSettings) = store.getString(KEY_MORE)?.split('\n')?.filter { '|' in it }.orEmpty()

    private fun drop(store: PluginSettings, address: String) {
        listOf(KEY_PAIRED, KEY_MEMORY, KEY_LABEL).forEach { store.putString("$it.$address", null) }
    }

    /** Forgets whichever plugin's device this is, for lists that show all sensors together. */
    fun forget(address: String) {
        val a = BandAddress.deviceOf(address)
        slots.value.values.filter { it.device.address == a }.forEach { forget(it.plugin, it.device.address) }
    }

    /** Another device, or none: what the code kept about the old one goes. */
    private fun change(plugin: DevicePlugin, device: String?) {
        scope.launch {
            links.remove(plugin.id)?.stop()
            stopped -= plugin.id
            settings(plugin.provenanceId).run { putString(KEY, device); putString(KEY_PAIRED, null); putString(KEY_MEMORY, null); putString(KEY_LABEL, null) }
            refresh()
        }
    }

    /** Starts again after the plugin's code gave up. */
    fun retry(plugin: DevicePlugin) { scope.launch { stopped.removeAll { it == plugin.id || it.startsWith(plugin.id + "#") }; refresh() } }

    /** The answer to what the code of one of the plugin's devices asked. */
    fun answer(plugin: DevicePlugin, text: String, address: String? = null) {
        scope.launch { slotOf(plugin, address)?.let { links[it.id]?.conversation?.answer(text) } }
    }

    private fun slotOf(plugin: DevicePlugin, address: String?) =
        slots.value.values.firstOrNull { it.plugin.id == plugin.id && (address == null || it.device.address == address) }

    /** Stores a reading that was typed in. */
    fun add(plugin: DevicePlugin, value: Double, timeEpochMs: Long = System.currentTimeMillis()) =
        save(plugin.record(newId(), value, timeEpochMs))

    /** A packet from the paired device: stores the reading in it, if any. */
    internal fun onPacket(plugin: DevicePlugin, deviceName: String, packet: ByteArray, nowMs: Long = System.currentTimeMillis()) {
        plugin.decode(packet)?.let { onReading(plugin, deviceName, it, nowMs) }
    }

    internal fun onReading(plugin: DevicePlugin, deviceName: String, value: Double, nowMs: Long = System.currentTimeMillis()) {
        if (!plugin.accepts(value)) return
        // Devices that send continuously would fill the store.
        if (nowMs - (lastSaved[plugin.id] ?: 0L) < MIN_GAP_MS) return
        lastSaved[plugin.id] = nowMs
        save(plugin.record(newId(), value, nowMs, deviceName))
        if (plugin.isScale) _weighIns.tryEmit(value)
    }

    /** A button of the paired device. Faster than any thumb is a fault in the plugin's code. */
    internal fun onPress(plugin: DevicePlugin, address: String, control: WorkoutControl, nowMs: Long = System.currentTimeMillis()) {
        val key = plugin.id + "#" + address
        if (nowMs - (lastPress[key] ?: 0L) < PRESS_GAP_MS) return
        lastPress[key] = nowMs
        shared[plugin.id]?.hub?.press(address, control)
    }

    private fun newId() = "marker-" + UUID.randomUUID()

    private fun refresh() {
        val plugins = InstalledPlugins.devices.items.filter { it.connects && !it.isWatch }
        val paired = plugins.flatMap { p ->
            val store = settings(p.provenanceId)
            fun parse(saved: String?, label: String?) = saved?.split('|', limit = 2)?.takeIf { it.size == 2 }?.let { PairedDevice(it[0], it[1], label = label) }
            val first = parse(store.getString(KEY), store.getString(KEY_LABEL)) ?: return@flatMap emptyList()
            listOf(Slot(p, first, true)) + (if (p.isController) moreOf(store) else emptyList()).mapNotNull { m ->
                parse(m, store.getString("$KEY_LABEL.${m.substringBefore('|')}"))?.let { Slot(p, it, false) }
            }
        }.associateBy { it.id }
        val allowed = BlePermissions.hasBluetooth(context)
        fun mayConnect(s: Slot) = allowed && s.id !in stopped && (visible || wanted(s.plugin).isNotEmpty() || wantedControls(s.plugin).isNotEmpty())
        val plugged = paired.values.map { it.plugin }.distinctBy { it.id }
        // Known to the hub before anything connects, so it can say what is wanted.
        share(plugged)
        links.entries.toList().forEach { (id, l) ->
            val want = paired[id]
            // The pack is compared as a whole: an update can change how packets are read. A new label changes nothing.
            if (want == null || !mayConnect(want) || want.device.copy(label = null) != l.paired.copy(label = null) || want.plugin.pack != l.plugin.pack) {
                l.stop(); links -= id
            }
        }
        val before = slots.value
        slots.value = paired.mapValues { (id, v) ->
            before[id]?.takeIf { it.device.address == v.device.address && (id in links || id in stopped) }?.let { it.copy(plugin = v.plugin, device = it.device.copy(label = v.device.label)) } ?: v
        }
        publish()
        paired.forEach { (id, v) -> if (id !in links && mayConnect(v)) links[id] = connect(v) }
        share(plugged)
    }

    private fun publish() {
        val bySlot = slots.value.values
        _all.value = bySlot.groupBy { it.plugin.id }.mapValues { (_, l) -> l.sortedByDescending { it.first }.map { it.device } }
        _devices.value = bySlot.filter { it.first }.associate { it.plugin.id to it.device }
    }

    /** What workouts want from the device of a plugin. */
    private fun wanted(p: DevicePlugin): Set<Metric> = shared[p.id]?.hub?.wanted?.value.orEmpty()

    /** What workouts let the buttons of a plugin's device do. */
    private fun wantedControls(p: DevicePlugin): Set<WorkoutControl> = shared[p.id]?.hub?.wantedControls?.value.orEmpty()

    /** Tells the hub about the devices that give live values or have buttons. */
    private fun share(plugins: List<DevicePlugin>) {
        val now = plugins.filter { it.shares }.associateBy { it.id }
        (shared.keys - now.keys).forEach { id -> shared.remove(id)?.run { watcher.cancel(); hub.offers(emptySet()); hub.show(emptyList()) } }
        now.forEach { (id, p) ->
            val registration = shared.getOrPut(id) {
                val r = hub.register(p.provenanceId)
                Shared(r, scope.launch { combine(r.wanted, r.wantedControls, ::Pair).collect { (m, c) -> links[id]?.conversation?.wanted(m, c); refresh() } })
            }.hub
            registration.offers(p.gives, p.precision, p.controls)
            registration.show(_all.value[id].orEmpty().map { SensorDevice(it.address, it.shown, SensorKind.of(p.gives) + (if (p.controls.isEmpty()) emptySet() else setOf(SensorKind.CONTROLLER)), it.connected, it.error, precision = p.precision, freshMs = p.spec.code?.freshSeconds?.times(1_000L)) })
        }
    }

    /** Whether workouts have a use for the device itself, besides its stored readings. */
    private val DevicePlugin.shares get() = gives.isNotEmpty() || controls.isNotEmpty()

    private fun update(slot: String, change: (PairedDevice) -> PairedDevice) {
        val s = slots.value[slot] ?: return
        slots.value += slot to s.copy(device = change(s.device))
        publish()
        val p = s.plugin
        if (p.shares && p.id in shared) share(slots.value.values.map { it.plugin }.distinctBy { it.id })
    }

    private fun connect(slot: Slot): Link {
        val p = slot.plugin
        val d = slot.device
        val id = slot.id
        val link = DeviceLink(
            context, d.address, d.name, emptySet(), scope, log,
            setUp = { gatt -> if (p.spec.code != null) converse(slot, gatt) else gatt.subscribe(p.service!!, p.characteristic!!, p.indicate) },
            onNotification = { n ->
                if (p.spec.code != null) links[id]?.conversation?.notified(n.characteristic, n.value)
                else if (n.characteristic == p.characteristic) onPacket(p, d.name, n.value)
            },
            retryMs = if (p.controls.isEmpty()) DeviceLink.BACKOFF_MS else DeviceLink.QUICK_MS,
        )
        val watcher = scope.launch {
            link.status.collect { s ->
                val up = s.state == LinkStatus.State.CONNECTED
                if (id !in stopped) update(id) { it.copy(connected = up, error = s.error.takeIf { !up }) }
            }
        }
        link.start()
        return Link(p, d, link, watcher)
    }

    /** Starts the plugin's code on a new connection and waits until it has paired and is running. */
    private suspend fun converse(slot: Slot, gatt: GattClient) {
        val p = slot.plugin
        val d = slot.device
        val id = slot.id
        val l = links[id] ?: return
        l.job?.cancel()
        val store = settings(p.provenanceId)
        val keyPaired = KEY_PAIRED + slot.suffix
        val keyMemory = KEY_MEMORY + slot.suffix
        try {
            p.spec.code?.mtu?.let { gatt.requestMtu(it) }
            val memory = DeviceMemory.decode(store.getString(keyMemory))
            val session = try { p.session(memory, { n -> p.characteristics.getValue(n).let { (s, c) -> gatt.has(s, c) } }) { log("${p.id}: $it") } } catch (e: CodeException) { throw DeviceRefused(tr("The plugin's code has an error: {0}", e.message)) }
            val c = DeviceConversation(p, GattRadio(gatt), session, paired = store.getString(keyPaired) != null, object : DeviceConversation.Listener {
                override fun reading(value: Double) = onReading(p, d.name, value)
                override fun sensor(metric: Metric, value: Double) = shared[p.id]?.hub?.give(d.address, metric, value) ?: Unit
                override fun press(control: WorkoutControl) = onPress(p, d.address, control)
                override fun button(key: String, down: Boolean?) = shared[p.id]?.hub?.button(d.address, key, down) ?: Unit
                override fun question(text: String?) = update(id) { it.copy(question = text) }
                override fun paired() = store.putString(keyPaired, "1")
                override fun remember() = store.putString(keyMemory, DeviceMemory.encode(memory))
            })
            l.conversation = c
            c.wanted(wanted(p), wantedControls(p))
            l.job = scope.launch {
                try { c.run() } catch (e: CancellationException) { throw e } catch (e: DeviceRefused) { giveUp(id, e) } catch (e: Exception) {
                    log("${p.id}: ${e.message}")
                    gatt.disconnect() // the link connects again
                }
            }
            c.awaitReady()
        } catch (e: DeviceRefused) {
            giveUp(id, e)
            throw e
        }
    }

    private fun giveUp(slot: String, why: DeviceRefused) {
        if (!stopped.add(slot)) return
        update(slot) { it.copy(connected = false, error = why.message, question = null, stopped = true) }
        // Not from inside the link's own coroutine, which this ends.
        scope.launch { if (slot in stopped) links.remove(slot)?.stop() }
    }

    companion object {
        private const val KEY = "device"
        private const val KEY_PAIRED = "device.paired"
        private const val KEY_MEMORY = "device.memory"
        /** The controller's other devices, one "address|name" a line. */
        private const val KEY_MORE = "devices.more"
        private const val KEY_LABEL = "device.label"
        const val MIN_GAP_MS = 30_000L
        const val PRESS_GAP_MS = 80L
    }
}
