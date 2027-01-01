package app.fittrack.smarttrainer.android

import app.fittrack.plugin.CommonActions
import app.fittrack.plugin.SportActions
import app.fittrack.plugin.SportAction
import app.fittrack.shared.ble.LiveReadings
import app.fittrack.shared.ble.PairedDevice
import app.fittrack.shared.android.pluginScope
import java.time.temporal.ChronoUnit
import java.time.LocalTime
import kotlinx.coroutines.flow.update
import app.fittrack.shared.android.WorkoutNotificationService
import app.fittrack.shared.android.DeviceLink
import app.fittrack.shared.android.GattClient
import app.fittrack.shared.android.LinkStatus
import app.fittrack.shared.android.ScannedDevice
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SensorTrace
import app.fittrack.plugin.connectedWith
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.shared.ble.CscMeasurement
import app.fittrack.shared.ble.CyclingPowerMeasurement
import app.fittrack.shared.ble.DeviceRole
import app.fittrack.shared.ble.GattUuids
import app.fittrack.shared.ble.HeartRateMeasurement
import app.fittrack.smarttrainer.ble.IndoorBikeData
import app.fittrack.shared.ble.MalformedPacket
import app.fittrack.shared.ble.toHex
import app.fittrack.smarttrainer.export.ActivityRecords
import app.fittrack.smarttrainer.export.RideEnergy
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.ride.RideEngine
import app.fittrack.smarttrainer.ride.RidePhase
import app.fittrack.smarttrainer.ride.RideSettings
import app.fittrack.smarttrainer.ride.RideState
import app.fittrack.smarttrainer.workout.Cue
import app.fittrack.smarttrainer.workout.Workout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Owns the BLE links and the ride. All state is touched on one thread
 * ([scope] is single-threaded), so the ride engine needs no locking.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SmartTrainerController(
    private val context: Context,
    private val settings: PluginSettings,
    private val store: ActivityStore,
    private val provenanceFor: (String?) -> Provenance,
    private val emit: (Record) -> Unit,
    log: (String) -> Unit,
    /** Shared heart rate straps, power meters and cadence sensors; this plugin only pairs the trainer itself. */
    private val sensors: SensorHub? = null,
    /** Body facts for heart rate based energy when a ride has no power reading. */
    private val body: () -> HeartRateEnergy.Body? = { null },
    /** The newest weigh-in from any plugin. */
    private val latestWeightKg: () -> Double? = { null },
) {
    private val scope = pluginScope(SmartTrainerPlugin.ID, Dispatchers.Default.limitedParallelism(1))
    private var enabled = true

    private val _journal = MutableStateFlow<List<String>>(emptyList())
    /** What was said between phone and trainer lately, for finding out why something doesn't work. */
    val journal: StateFlow<List<String>> = _journal.asStateFlow()

    private val log: (String) -> Unit = { line ->
        log(line)
        _journal.update { (it + "${LocalTime.now().truncatedTo(ChronoUnit.SECONDS)} $line").takeLast(JOURNAL_LINES) }
    }
    private var bikeDataShown = false

    private val _paired = MutableStateFlow(loadPaired())
    /** Which device fills each role. */
    val paired: StateFlow<Map<DeviceRole, PairedDevice>> = _paired.asStateFlow()

    private val _links = MutableStateFlow<Map<String, LinkStatus>>(emptyMap())
    /** Connection status by device address. */
    val links: StateFlow<Map<String, LinkStatus>> = _links.asStateFlow()

    private val _live = MutableStateFlow(LiveReadings())
    val live: StateFlow<LiveReadings> = _live.asStateFlow()

    private val _ride = MutableStateFlow<RideState?>(null)
    val ride: StateFlow<RideState?> = _ride.asStateFlow()

    private val _lastFinished = MutableStateFlow<Activity?>(null)
    val lastFinished: StateFlow<Activity?> = _lastFinished.asStateFlow()

    private val _targetProblem = MutableStateFlow<TargetProblem?>(null)
    /** Why the trainer does not follow the target of the current ride, or null while it does. */
    val targetProblem: StateFlow<TargetProblem?> = _targetProblem.asStateFlow()

    /** Set by the plugin to play sounds at phase changes. */
    var onCue: (Cue) -> Unit = {}

    private val activeLinks = mutableMapOf<String, DeviceLink>()
    private val statusJobs = mutableMapOf<String, Job>()
    private var trainer: FtmsTrainer? = null
    private var engine: RideEngine? = null
    private var tickJob: Job? = null
    private var pausedByDisconnect = false

    /** What every shared sensor recorded during the current ride. */
    private var rideTraces: List<SensorTrace> = emptyList()

    private fun sensorConnected(kind: SensorKind) = sensors?.devices?.value?.connectedWith(kind)?.isNotEmpty() == true

    private fun onSensor(r: SensorReading) {
        val now = System.currentTimeMillis()
        val e = engine
        when (r.metric) {
            Metric.HEART_RATE -> { e?.onHeartRate(HeartRateMeasurement(r.fused.toInt(), null, null, emptyList()), now); updateLive(hr = r.fused.toInt(), source = DeviceRole.HEART_RATE) }
            Metric.POWER -> { e?.onSensorPower(r.fused, now); updateLive(power = r.fused.toInt(), source = DeviceRole.POWER_METER) }
            Metric.CADENCE -> { e?.onSensorCadence(r.fused, now); updateLive(cadence = r.fused.toInt(), source = DeviceRole.CADENCE_SENSOR) }
            else -> {}
        }
        if (e != null && e.current.phase == RidePhase.RIDING) rideTraces = SensorRecorder.add(rideTraces, r)
    }

    private val meterCadence = app.fittrack.shared.ble.CadenceCalculator()
    private val cscCadence = app.fittrack.shared.ble.CadenceCalculator()

    // ---------------- devices ----------------

    fun connectPaired() = scope.launch { rebuildLinks() }

    /** Off keeps the pairing but drops the connection until it is turned on again. */
    fun setEnabled(on: Boolean) = scope.launch {
        if (enabled == on) return@launch
        enabled = on
        rebuildLinks()
    }

    fun pair(role: DeviceRole, device: ScannedDevice) = scope.launch {
        if (role !in ownRoles) return@launch
        _paired.value = _paired.value + (role to PairedDevice(device.address, device.name))
        savePaired()
        rebuildLinks()
    }

    fun unpair(role: DeviceRole) = scope.launch {
        _paired.value = _paired.value - role
        savePaired()
        rebuildLinks()
    }

    /** One link per address, covering every role that address fills. */
    private fun rebuildLinks() {
        val wanted = if (enabled) _paired.value.entries.groupBy({ it.value.address }, { it.key }) else emptyMap()
        for (address in activeLinks.keys.toList()) {
            val link = activeLinks.getValue(address)
            if (wanted[address]?.toSet() != link.roles) {
                link.stop()
                activeLinks.remove(address)
                statusJobs.remove(address)?.cancel()
                if (DeviceRole.TRAINER in link.roles) { trainer?.close(); trainer = null }
            }
        }
        _links.value = _links.value.filterKeys { it in wanted }
        for ((address, roles) in wanted) {
            if (address in activeLinks) continue
            val name = _paired.value.getValue(roles.first()).name
            val link = DeviceLink(
                context, address, name, roles.toSet(), scope, log,
                setUp = { gatt -> setUp(gatt, roles.toSet()) },
                onNotification = { onPacket(it) },
                onConnected = { if (DeviceRole.TRAINER in roles) onTrainerUp() },
                onDisconnected = { if (DeviceRole.TRAINER in roles) onTrainerDown() },
            )
            activeLinks[address] = link
            statusJobs[address] = scope.launch { link.status.collect { s -> _links.value = _links.value + (address to s) } }
            link.start()
        }
    }

    private suspend fun setUp(gatt: GattClient, roles: Set<DeviceRole>) {
        for (role in roles) when (role) {
            DeviceRole.TRAINER -> {
                trainer?.close()
                trainer = null
                bikeDataShown = false
                val t = FtmsTrainer(gatt, scope, log) { _targetProblem.value = it }
                try { t.setUp() } catch (e: Throwable) { t.close(); throw e }
                trainer = t
            }
            DeviceRole.POWER_METER -> gatt.subscribe(GattUuids.CYCLING_POWER, GattUuids.CYCLING_POWER_MEASUREMENT)
            DeviceRole.CADENCE_SENSOR -> gatt.subscribe(GattUuids.CYCLING_SPEED_CADENCE, GattUuids.CSC_MEASUREMENT)
            DeviceRole.HEART_RATE -> gatt.subscribe(GattUuids.HEART_RATE, GattUuids.HEART_RATE_MEASUREMENT)
        }
    }

    private fun onPacket(n: GattClient.Notification) {
        val now = System.currentTimeMillis()
        try {
            when (n.characteristic) {
                GattUuids.INDOOR_BIKE_DATA -> {
                    val d = IndoorBikeData.decode(n.value)
                    // One packet per connection and ride tells which values the trainer sends.
                    if (!bikeDataShown) { bikeDataShown = true; log("bike data ${n.value.toHex()}") }
                    engine?.onTrainerData(d, now)
                    updateLive(power = d.powerW, cadence = d.cadenceRpm?.toInt(), hr = d.heartRateBpm, source = DeviceRole.TRAINER)
                }
                GattUuids.CYCLING_POWER_MEASUREMENT -> {
                    val m = CyclingPowerMeasurement.decode(n.value)
                    engine?.onPowerMeter(m, now)
                    val cad = m.crank?.let { meterCadence.update(it, now).toInt() }
                    updateLive(power = m.powerW, cadence = cad, source = DeviceRole.POWER_METER)
                }
                GattUuids.CSC_MEASUREMENT -> {
                    val m = CscMeasurement.decode(n.value)
                    engine?.onCadenceSensor(m, now)
                    m.crank?.let { updateLive(cadence = cscCadence.update(it, now).toInt(), source = DeviceRole.CADENCE_SENSOR) }
                }
                GattUuids.HEART_RATE_MEASUREMENT -> {
                    val m = HeartRateMeasurement.decode(n.value)
                    engine?.onHeartRate(m, now)
                    updateLive(hr = m.bpm, source = DeviceRole.HEART_RATE)
                }
                GattUuids.FTMS_STATUS -> log(tr("FTMS status {0}", n.value.toHex()))
            }
        } catch (e: MalformedPacket) {
            log(tr("bad packet on {0}: {1} ({2})", n.characteristic, n.value.toHex(), e.message))
        }
    }

    /** Dedicated sensors win over the trainer's own numbers, as in the ride engine. */
    private fun updateLive(power: Int? = null, cadence: Int? = null, hr: Int? = null, source: DeviceRole) {
        val p = _paired.value
        val cur = _live.value
        _live.value = LiveReadings(
            powerW = if (power != null && (source != DeviceRole.TRAINER || (DeviceRole.POWER_METER !in p && !sensorConnected(SensorKind.POWER)))) power else cur.powerW,
            cadenceRpm = if (cadence != null && (source != DeviceRole.TRAINER || (DeviceRole.POWER_METER !in p && DeviceRole.CADENCE_SENSOR !in p && !sensorConnected(SensorKind.POWER) && !sensorConnected(SensorKind.CADENCE_SPEED)))) cadence else cur.cadenceRpm,
            heartRate = if (hr != null && (source != DeviceRole.TRAINER || !sensorConnected(SensorKind.HEART_RATE))) hr else cur.heartRate,
        )
    }

    private fun onTrainerDown() {
        val e = engine ?: return
        if (e.current.phase == RidePhase.RIDING) {
            pausedByDisconnect = true
            e.onTrainerDisconnected(System.currentTimeMillis())
            _ride.value = e.current
        }
    }

    private fun onTrainerUp() {
        val e = engine ?: return
        if (pausedByDisconnect) {
            pausedByDisconnect = false
            e.onTrainerReconnected(System.currentTimeMillis())
            _ride.value = e.current
        }
        // It may have connected after the ride began, or while it was paused.
        trainer?.setTargetPower(e.current.targetW)
    }

    // ---------------- ride ----------------

    fun rideSettings() = RideSettings(
        ftpW = settings.getInt(KEY_FTP, 200),
        stepW = settings.getInt(KEY_POWER_STEP, 10).coerceIn(1, 50),
        // The newest weigh-in from anywhere in the app; the stored weight only until there is one.
        riderWeightKg = latestWeightKg() ?: settings.getDouble(KEY_WEIGHT, 70.0),
    )

    /** Records a weigh-in, shared with the dashboard and every other plugin. */
    fun logWeight(kg: Double) {
        settings.putDouble(KEY_WEIGHT, kg)
        emit(SampleRecord(provenanceFor(null).copy(deviceKind = "manual_entry"), Metric.BODY_WEIGHT, System.currentTimeMillis(), kg))
    }

    fun startRide(workout: Workout?) = scope.launch {
        if (engine != null && engine?.current?.phase != RidePhase.FINISHED) return@launch
        _lastFinished.value = null
        val e = RideEngine(
            settings = rideSettings(),
            workout = workout,
            onTargetChanged = { w -> trainer?.setTargetPower(w) },
            onCue = { cue -> onCue(cue) },
        )
        e.trainerName = _paired.value[DeviceRole.TRAINER]?.name
        _paired.value.filterKeys { it != DeviceRole.TRAINER }.values.forEach { e.sensorNames += it.name }
        sensors?.devices?.value?.filter { d -> d.kinds.any { it.metrics.isNotEmpty() } }?.forEach { e.sensorNames += it.name }
        sensors?.acquire(OWNER, SensorHub.FOR_WORKOUTS)
        sensors?.listen(OWNER, SPORT)
        rideTraces = emptyList()
        engine = e
        pausedByDisconnect = false
        _targetProblem.value = null
        bikeDataShown = false
        log("ride starts, target ${e.current.targetW} W" + if (trainer == null) ", trainer not connected" else "")
        e.start(System.currentTimeMillis())
        _ride.value = e.current
        WorkoutNotificationService.start<RideService>(context)
        tickJob = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                delay(1000 - now % 1000)
                _ride.value = e.tick(System.currentTimeMillis())
            }
        }
    }

    fun adjust(up: Boolean) = scope.launch { engine?.let { it.adjust(up, rideSettings().stepW); _ride.value = it.current } }

    /** Goes on with the next step of the workout right away, as asked from a controller button or a watch. */
    fun nextStep() = scope.launch { engine?.let { if (it.next(System.currentTimeMillis())) _ride.value = it.current } }

    fun togglePause() = scope.launch {
        val e = engine ?: return@launch
        val now = System.currentTimeMillis()
        when (e.current.phase) {
            RidePhase.RIDING -> e.pause(now)
            RidePhase.PAUSED -> { pausedByDisconnect = false; e.resume(now) }
            else -> {}
        }
        _ride.value = e.current
    }

    fun stopRide() = scope.launch {
        val e = engine ?: return@launch
        tickJob?.cancel()
        val activity = e.stop(System.currentTimeMillis(), UUID.randomUUID().toString())
        _ride.value = e.current
        engine = null
        sensors?.release(OWNER)
        // On its own, so that a trainer slow to answer does not hold up saving the ride.
        trainer?.let { t -> scope.launch { t.stop() } }
        if (activity.points.isNotEmpty()) {
            store.save(activity)
            val energy = RideEnergy.estimate(activity, body())
            val provenance = provenanceFor(activity.trainerName)
            ActivityRecords.toRecords(
                activity, provenance, activeKcal = energy?.activeKcal, energySource = energy?.source,
                devices = listOfNotNull(activity.trainerName) + SensorRecorder.deviceNames(rideTraces),
            ).forEach(emit)
            // Each shared sensor's own trace, attributed to that device.
            SensorRecorder.toSeries(rideTraces, provenance).forEach(emit)
        }
        _lastFinished.value = activity
        WorkoutNotificationService.stop<RideService>(context)
    }

    /** Leave the summary screen. */
    fun clearRide() { _ride.value = null; _lastFinished.value = null }

    fun close() {
        activeLinks.values.forEach { it.stop() }
        activeLinks.clear()
        scope.cancel()
    }

    init {
        // Last in the class so every property above is set before readings arrive.
        sensors?.let { hub -> scope.launch { hub.readings.filter { it.metric in SensorHub.FOR_WORKOUTS }.collect { onSensor(it) } } }
        // A controller button linked to an action in the ride settings does what +, - and pause on the ride screen do.
        sensors?.let { hub ->
            scope.launch {
                hub.actions.filter { it.sport == SPORT }.collect { a ->
                    log("${a.deviceName}: ${a.action}")
                    when (a.action) { CommonActions.POWER_UP -> adjust(up = true); CommonActions.POWER_DOWN -> adjust(up = false); CommonActions.PAUSE -> togglePause(); NEXT_STEP -> nextStep() }
                }
            }
        }
    }

    // ---------------- persistence ----------------

    private fun loadPaired(): Map<DeviceRole, PairedDevice> = ownRoles.mapNotNull { role ->
        settings.getString("device.${role.name}")?.split('|', limit = 2)?.takeIf { it.size == 2 }
            ?.let { role to PairedDevice(it[0], it[1]) }
    }.toMap()

    private fun savePaired() {
        ownRoles.forEach { role ->
            settings.putString("device.${role.name}", _paired.value[role]?.let { "${it.address}|${it.name}" })
        }
    }

    companion object {
        private const val JOURNAL_LINES = 200
        const val KEY_FTP = "ftp"
        /** How far Raise target and Lower target go, on the screen and from a controller. */
        const val KEY_POWER_STEP = "power_step"
        const val KEY_WEIGHT = "weight"
        const val KEY_MILES = "miles"
        const val KEY_COVER_VIEW = "cover_view"
        private const val OWNER = "smarttrainer"
        /** What a controller can do in a ride on the trainer. */
        /** Names the ride's mapping of controller buttons: never change it. */
        const val SPORT = "smarttrainer"

        val actions: SportActions get() = SportActions(SPORT, tr("Trainer rides"), listOf(
            SportAction(CommonActions.POWER_UP, tr("Power up")),
            SportAction(CommonActions.POWER_DOWN, tr("Power down")),
            SportAction(CommonActions.PAUSE, tr("Pause and go on")),
            SportAction(NEXT_STEP, tr("Next interval")),
        ))

        /** Skips to the next step of the workout. Saved in mappings: never rename it. */
        const val NEXT_STEP = "next_step"

        /**
         * Roles this plugin pairs itself. Heart rate, power meters and cadence sensors are shared sensors.
         * Kept here, not as an instance property, because the constructor reads it (via
         * loadPaired) before later instance properties are initialised.
         */
        private val ownRoles = listOf(DeviceRole.TRAINER)
    }
}
