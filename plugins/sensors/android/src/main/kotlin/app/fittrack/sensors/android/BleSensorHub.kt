package app.fittrack.sensors.android

import app.fittrack.shared.android.pluginScope
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.plugin.BandAddress
import app.fittrack.plugin.ActionPress
import app.fittrack.plugin.WorkoutNow
import app.fittrack.plugin.ButtonEvent
import app.fittrack.plugin.ButtonGestures
import app.fittrack.plugin.ControlPress
import app.fittrack.plugin.Gesture
import app.fittrack.plugin.DeviceRegistration
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorFusion
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.SensorPrecision
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.WorkoutControl
import app.fittrack.shared.BandHeartRate
import app.fittrack.shared.android.BlePermissions
import app.fittrack.shared.android.DeviceLink
import app.fittrack.shared.android.GattClient
import app.fittrack.shared.android.LinkStatus
import app.fittrack.shared.ble.CadenceCalculator
import app.fittrack.shared.ble.CscMeasurement
import app.fittrack.shared.ble.CyclingPowerMeasurement
import app.fittrack.shared.ble.DeviceRole
import app.fittrack.shared.ble.GattUuids
import app.fittrack.shared.ble.HeartRateMeasurement
import app.fittrack.shared.ble.MalformedPacket
import app.fittrack.shared.ble.WheelData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** What the person paired, as saved. */
data class PairedSensor(val address: String, val name: String, val kinds: Set<SensorKind>)

/**
 * The host's [SensorHub]. It connects every standard Bluetooth device the person paired (any number of
 * heart rate straps, power meters and cadence/speed sensors) and brings in the devices that plugins
 * connect themselves and [register]. Devices are connected while the app is open or a workout that wants
 * what they measure holds them, so a worn strap shows a live reading before the workout starts.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BleSensorHub(
    private val context: Context,
    private val settings: PluginSettings,
    private val log: (String) -> Unit,
) : SensorHub {
    private val scope = pluginScope(SensorsPlugin.ID, Dispatchers.Default.limitedParallelism(1))

    private val _paired = MutableStateFlow(load())
    val paired: StateFlow<List<PairedSensor>> = _paired.asStateFlow()

    private val _devices = MutableStateFlow(_paired.value.map { SensorDevice(it.address, it.name, it.kinds) })
    override val devices: StateFlow<List<SensorDevice>> = _devices.asStateFlow()

    private val _readings = MutableSharedFlow<SensorReading>(extraBufferCapacity = 64)
    override val readings: SharedFlow<SensorReading> = _readings.asSharedFlow()

    private val _presses = MutableSharedFlow<ControlPress>(extraBufferCapacity = 16)
    override val presses: SharedFlow<ControlPress> = _presses.asSharedFlow()

    private val _actions = MutableSharedFlow<ActionPress>(extraBufferCapacity = 16)
    override val actions: SharedFlow<ActionPress> = _actions.asSharedFlow()

    private val _buttons = MutableSharedFlow<ButtonEvent>(extraBufferCapacity = 16)
    override val buttons: SharedFlow<ButtonEvent> = _buttons.asSharedFlow()

    /** The workout going on, for devices that show it (API 16). The host keeps it up to date. */
    val liveWorkout = MutableStateFlow<WorkoutNow?>(null)

    /** What the person linked in a sport's settings: button event key to action id. Set by the host. */
    @Volatile var bindings: (sport: String) -> Map<String, String> = { emptyMap() }

    /** The sport of each workout listening to controllers. */
    private val listeners = mutableMapOf<String, String>()
    /** True while a settings page waits for "press it now": every gesture counts then. */
    private var learning = false

    /** What plugins offer, by the name they registered under. */
    private val offers = LinkedHashMap<String, Offer>()

    private val _needed = MutableStateFlow(false)
    /** True while a workout runs, whatever it wants measured. */
    val needed: StateFlow<Boolean> = _needed.asStateFlow()

    private val _wanted = MutableStateFlow<Set<Metric>>(emptySet())
    override val wanted: StateFlow<Set<Metric>> = _wanted.asStateFlow()

    /** The workouts going on and what each wants. */
    private val owners = mutableMapOf<String, Set<Metric>>()
    /** What each of them lets a controller do. */
    private val controls = mutableMapOf<String, Set<WorkoutControl>>()
    private var foreground = false
    private var enabled = true
    private val links = mutableMapOf<String, DeviceLink>()
    private val statusJobs = mutableMapOf<String, Job>()
    private val links_status = mutableMapOf<String, LinkStatus>()
    /** Latest value per device and metric, with its time, for [SensorDevice.latest]. */
    private val latest = mutableMapOf<String, MutableMap<Metric, Pair<Double, Long>>>()
    private val fusion = SensorFusion.Live()
    private val cadence = mutableMapOf<String, CadenceCalculator>()
    private val wheels = mutableMapOf<String, WheelSpeed>()

    init {
        // Drop readings that went stale (strap taken off, sensor asleep).
        scope.launch { while (isActive) { delay(1_000); publish() } }
    }

    override fun acquire(owner: String, wants: Set<Metric>, controls: Set<WorkoutControl>) { scope.launch { owners[owner] = wants; this@BleSensorHub.controls[owner] = controls; ask(); refresh() } }

    override fun release(owner: String) { scope.launch { owners -= owner; controls -= owner; listeners -= owner; ask(); refresh() } }

    override fun listen(owner: String, sport: String) { scope.launch { listeners[owner] = sport; ask() } }

    /** A settings page waits for a button to link: long and double presses are told apart for every button meanwhile. */
    fun learn(on: Boolean) { scope.launch { learning = on } }

    override fun register(owner: String): DeviceRegistration = Offer(owner).also { o ->
        scope.launch { offers.put(owner, o)?.let { old -> latest -= old.devices.values.map { it.address }.toSet() }; ask(); publish() }
    }

    /** Works out what the workouts want and tells each plugin its part. */
    private fun ask() {
        val wants = owners.values.flatten().toSet()
        _needed.value = owners.isNotEmpty()
        _wanted.value = wants
        val onWrist = offers.values.filter { it.precision == SensorPrecision.WRIST }.flatMap { it.metrics }.toSet()
        val allowed = controls.values.flatten().toSet()
        // A controller stays awake while any workout listens to buttons; which of them do something is the sport's affair.
        offers.values.forEach { o -> o.wantedControls.value = if (listeners.isNotEmpty()) o.controls else allowed intersect o.controls }
        offers.values.forEach { o -> o.wanted.value = (wants intersect o.metrics) - (if (o.precision == SensorPrecision.LATE) onWrist else emptySet()) }
    }

    /** One plugin's registration. Everything but [wanted] is only touched inside [scope]. */
    private inner class Offer(private val name: String) : DeviceRegistration {
        override val wanted = MutableStateFlow<Set<Metric>>(emptySet())
        override val wantedControls = MutableStateFlow<Set<WorkoutControl>>(emptySet())
        var metrics = emptySet<Metric>()
        var controls = emptySet<WorkoutControl>()
        var precision = SensorPrecision.EXACT
        /** By the address the plugin uses. */
        var devices = emptyMap<String, SensorDevice>()

        override fun offers(metrics: Set<Metric>, precision: SensorPrecision, controls: Set<WorkoutControl>) {
            scope.launch { this@Offer.metrics = metrics; this@Offer.precision = precision; this@Offer.controls = controls; ask() }
        }

        override fun show(devices: List<SensorDevice>) {
            scope.launch {
                val now = devices.associate { it.address to it.copy(address = BandAddress.of(it.precision, it.address)) }
                latest -= this@Offer.devices.values.map { it.address }.toSet() - now.values.map { it.address }.toSet()
                this@Offer.devices = now
                publish()
            }
        }

        override fun give(address: String, metric: Metric, value: Double) {
            scope.launch { if (enabled) devices[address]?.let { emit(it, metric, value, System.currentTimeMillis()) } }
        }

        override fun press(address: String, control: WorkoutControl) {
            scope.launch { if (enabled && control in wantedControls.value) devices[address]?.let { _presses.tryEmit(ControlPress(it.address, it.name, control)) } }
            // A controller of API 7 to 10 names its buttons by their command.
            button(address, control.name, null)
        }

        override val workout: StateFlow<WorkoutNow?> get() = liveWorkout

        override fun act(address: String, sport: String, action: String) {
            scope.launch {
                if (!enabled || sport !in listeners.values || liveWorkout.value?.sport != sport) return@launch
                if (liveWorkout.value?.actions?.none { it.id == action } != false) return@launch
                _actions.tryEmit(ActionPress(sport, action, devices[address]?.name ?: name))
            }
        }

        private val gestures = HashMap<String, ButtonGestures>()

        override fun button(address: String, key: String, down: Boolean?) {
            scope.launch {
                if (!enabled) return@launch
                val g = gestures.getOrPut(address) { gesturesOf(address) }
                when (down) { null -> g.tap(key); true -> g.down(key); false -> g.up(key) }
            }
        }

        private fun gesturesOf(address: String) = ButtonGestures(
            needs = { button ->
                if (learning) Gesture.entries.toSet()
                else listeners.values.toSet().flatMap { sport -> bindings(sport).keys.mapNotNull(ButtonEvent::parse) }
                    .filter { (c, b, _) -> (c == name || c == ButtonEvent.device(name, address)) && b == button }.map { it.third }.toSet()
            },
            schedule = { ms, task -> val job = scope.launch { delay(ms); task() }; { job.cancel() } },
            emit = { button, gesture ->
                val d = devices[address]
                if (d != null) {
                    val event = ButtonEvent(name, d.address, d.name, button, gesture)
                    _buttons.tryEmit(event)
                    listeners.values.toSet().forEach { sport ->
                        val linked = bindings(sport)
                        event.keys.firstNotNullOfOrNull { linked[it] }?.let { _actions.tryEmit(ActionPress(sport, it, d.name)) }
                    }
                }
            },
        )
    }

    /** Ends all work, also what is still queued, and waits for the step that is running. Only for when the app itself ends. */
    fun close() { runBlocking { withTimeoutOrNull(2_000) { scope.coroutineContext.job.cancelAndJoin() } } }

    /** Off keeps the pairings but connects to nothing, also during workouts. */
    fun setEnabled(on: Boolean) { scope.launch { enabled = on; refresh() } }

    /** The host calls this from onStart/onStop. */
    fun setForeground(visible: Boolean) { scope.launch { foreground = visible; refresh() } }

    /** Call again once Bluetooth permission is granted. */
    fun retry() { scope.launch { refresh() } }

    fun pair(address: String, name: String, kinds: Set<SensorKind>) = scope.launch {
        _paired.value = _paired.value.filter { it.address != address } + PairedSensor(address, name, kinds)
        save()
        refresh()
    }

    fun forget(address: String) = scope.launch {
        _paired.value = _paired.value.filter { it.address != address }
        save()
        refresh()
    }

    private fun refresh() {
        val wanted = if (enabled && BlePermissions.hasBluetooth(context))
            _paired.value.filter { p -> foreground || p.kinds.any { k -> k.metrics.any { it in _wanted.value } } }.associateBy { it.address } else emptyMap()
        for (address in links.keys.toList()) if (address !in wanted) {
            links.remove(address)?.stop()
            statusJobs.remove(address)?.cancel()
            links_status.remove(address)
            latest.remove(address)
        }
        for ((address, p) in wanted) {
            if (address in links) continue
            val roles = p.kinds.mapNotNull { it.role() }.toSet()
            val link = DeviceLink(
                context, address, p.name, roles, scope, log,
                setUp = { gatt -> setUp(gatt, p.kinds) },
                onNotification = { onPacket(p, it) },
            )
            links[address] = link
            statusJobs[address] = scope.launch { link.status.collect { links_status[address] = it; publish() } }
            link.start()
        }
        publish()
    }

    private suspend fun setUp(gatt: GattClient, kinds: Set<SensorKind>) {
        for (k in kinds) when (k) {
            SensorKind.HEART_RATE -> gatt.subscribe(GattUuids.HEART_RATE, GattUuids.HEART_RATE_MEASUREMENT)
            SensorKind.POWER -> gatt.subscribe(GattUuids.CYCLING_POWER, GattUuids.CYCLING_POWER_MEASUREMENT)
            SensorKind.CADENCE_SPEED -> gatt.subscribe(GattUuids.CYCLING_SPEED_CADENCE, GattUuids.CSC_MEASUREMENT)
            SensorKind.STEPS, SensorKind.CONTROLLER -> Unit // no standard sensor counts steps or has buttons
        }
    }

    private fun onPacket(p: PairedSensor, n: GattClient.Notification) {
        val now = System.currentTimeMillis()
        try {
            when (n.characteristic) {
                GattUuids.HEART_RATE_MEASUREMENT -> {
                    val m = HeartRateMeasurement.decode(n.value)
                    if (m.bpm > 0 && m.sensorContact != false) emit(p, Metric.HEART_RATE, m.bpm.toDouble(), now)
                }
                GattUuids.CYCLING_POWER_MEASUREMENT -> {
                    val m = CyclingPowerMeasurement.decode(n.value)
                    emit(p, Metric.POWER, m.powerW.toDouble(), now)
                    m.crank?.let { emit(p, Metric.CADENCE, cadence.getOrPut(p.address + "/p") { CadenceCalculator() }.update(it, now), now) }
                }
                GattUuids.CSC_MEASUREMENT -> {
                    val m = CscMeasurement.decode(n.value)
                    m.crank?.let { emit(p, Metric.CADENCE, cadence.getOrPut(p.address) { CadenceCalculator() }.update(it, now), now) }
                    m.wheel?.let { w -> wheels.getOrPut(p.address) { WheelSpeed() }.update(w, now)?.let { emit(p, Metric.SPEED, it, now) } }
                }
            }
        } catch (e: MalformedPacket) {
            log(tr("{0}: bad packet ({1})", p.name, e.message))
        }
    }

    private fun emit(p: PairedSensor, metric: Metric, value: Double, now: Long) = emit(SensorDevice(p.address, p.name, p.kinds), metric, value, now)

    private fun emit(d: SensorDevice, metric: Metric, value: Double, now: Long) {
        // Every step counter has a total of its own: nothing to combine, and nothing to show as a live value.
        if (metric == Metric.STEPS) { _readings.tryEmit(SensorReading(d.address, d.name, metric, value, now, freshMs = d.freshMs)); return }
        latest.getOrPut(d.address) { mutableMapOf() }[metric] = value to now
        val fused = fusion.add(d.address, metric, value, now, d.staleMs)
        _readings.tryEmit(SensorReading(d.address, d.name, metric, value, now, fused, d.freshMs))
        publish()
    }

    private val SensorDevice.staleMs: Long get() = freshMs ?: BandHeartRate.freshMs(address, STALE_MS)

    private fun publish() {
        val now = System.currentTimeMillis()
        val own = _paired.value.map { p ->
            val s = links_status[p.address]
            SensorDevice(
                address = p.address, name = p.name, kinds = p.kinds,
                connected = s?.state == LinkStatus.State.CONNECTED,
                error = s?.error?.takeIf { s.state != LinkStatus.State.CONNECTED },
            )
        }
        val offered = if (enabled) offers.values.flatMap { it.devices.values } else emptyList()
        _devices.value = (own + offered).map { d ->
            d.copy(latest = latest[d.address].orEmpty().filterValues { now - it.second <= d.staleMs }.mapValues { it.value.first })
        }
    }

    private fun load(): List<PairedSensor> = settings.getString(KEY_DEVICES).orEmpty().lines().mapNotNull { line ->
        val parts = line.split('|')
        if (parts.size != 3) return@mapNotNull null
        val kinds = parts[2].split(',').mapNotNull { k -> SensorKind.entries.firstOrNull { it.name == k } }.toSet()
        PairedSensor(parts[0], parts[1], kinds).takeIf { kinds.isNotEmpty() }
    }

    private fun save() {
        settings.putString(KEY_DEVICES, _paired.value.joinToString("\n") { "${it.address}|${it.name.replace('|', ' ')}|${it.kinds.joinToString(",") { k -> k.name }}" })
    }

    /** Speed from cumulative wheel revolutions, with a standard 700x25c wheel. */
    private class WheelSpeed(private val circumferenceM: Double = 2.105) {
        private var last: WheelData? = null
        fun update(w: WheelData, now: Long): Double? {
            val prev = last
            last = w
            if (prev == null) return null
            val revs = w.revolutions - prev.revolutions
            val ticks = (w.lastEventTime - prev.lastEventTime) and 0xFFFF
            if (revs <= 0 || ticks <= 0) return null
            val seconds = ticks.toDouble() / w.timeUnitsPerSecond
            return (revs * circumferenceM / seconds * 3.6).takeIf { it in 0.0..120.0 }
        }
    }

    companion object {
        const val KEY_DEVICES = "devices"
        const val STALE_MS = 5_000L

        fun SensorKind.role(): DeviceRole? = when (this) {
            SensorKind.HEART_RATE -> DeviceRole.HEART_RATE
            SensorKind.POWER -> DeviceRole.POWER_METER
            SensorKind.CADENCE_SPEED -> DeviceRole.CADENCE_SENSOR
            SensorKind.STEPS, SensorKind.CONTROLLER -> null
        }

        /** Serialized form of one device, for migrating older pairings into [KEY_DEVICES]. */
        fun line(address: String, name: String, kinds: Set<SensorKind>) = "$address|${name.replace('|', ' ')}|${kinds.joinToString(",") { it.name }}"
    }
}
