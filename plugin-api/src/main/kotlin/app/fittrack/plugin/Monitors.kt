package app.fittrack.plugin

import app.fittrack.plugin.tr

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/**
 * Where devices and workouts meet. A plugin that is connected to a device puts it here with [register];
 * a plugin that records a workout says with [acquire] what it wants measured. Neither knows the other:
 * the hub tells each device what is wanted from it, and passes its readings on to every workout.
 *
 * Bluetooth straps, power meters and cadence sensors that speak the standard protocols are connected by
 * the host itself.
 */
interface SensorHub {
    /** Every device on offer with its live state. */
    val devices: StateFlow<List<SensorDevice>>

    /** Each decoded reading from any connected device, as it arrives. */
    val readings: SharedFlow<SensorReading>

    /** What the workouts going on want measured, all together. Empty when there is none, or it wants nothing. */
    val wanted: StateFlow<Set<Metric>>

    /** Buttons pressed on connected controllers. Only for those listening right now: a press never counts later. */
    val presses: SharedFlow<ControlPress>

    /**
     * [owner] (e.g. a running workout) wants [wants] measured from now on, also in the background. Only
     * devices that measure some of it are connected and asked to. Call it again to want something else.
     * [controls] is what the workout lets a controller do; it gets nothing else in [presses].
     */
    fun acquire(owner: String, wants: Set<Metric>, controls: Set<WorkoutControl> = emptySet())

    fun release(owner: String)

    /**
     * From API 12: [owner]'s workout of [sport] wants the actions the person linked to controller buttons in that
     * sport's settings, from now until [release]. They arrive in [actions]; keep only those of your [sport].
     */
    fun listen(owner: String, sport: String) = Unit

    /** Actions of the sports listening, from the buttons linked to them. Never kept for later. */
    val actions: SharedFlow<ActionPress> get() = kotlinx.coroutines.flow.MutableSharedFlow()

    /** Every button event of every controller, whether or not a sport uses it: for "press it now" in the settings. */
    val buttons: SharedFlow<ButtonEvent> get() = kotlinx.coroutines.flow.MutableSharedFlow()

    /**
     * A plugin offers the devices it is connected to itself, under a name of its own such as its plugin id.
     * Registering again under the same name replaces the earlier registration.
     */
    fun register(owner: String): DeviceRegistration

    companion object {
        /** What a workout can use from the devices worn or ridden during it. */
        val FOR_WORKOUTS: Set<Metric> = setOf(Metric.HEART_RATE, Metric.POWER, Metric.CADENCE, Metric.SPEED)
    }
}

/**
 * The commands a controller can send to a workout: the whole vocabulary between the two, which never name
 * each other. docs/plugin-api.md, "Commands", is the contract for both sides.
 *
 * - The controller says which commands it has ([DeviceRegistration.offers]) and sends one with
 *   [DeviceRegistration.press], once per press.
 * - The workout says which it takes ([SensorHub.acquire]), collects [SensorHub.presses] and does what the
 *   button with that meaning on its own screen does. Its limits stay its own.
 * - The hub passes on a command only while a workout takes it. It is never kept, repeated or answered.
 *
 * The names are in plugin files, so never rename one. A new one needs a new API number.
 */
enum class WorkoutControl {
    /** One step more or less target power. The workout sets the size of the step. */
    POWER_UP, POWER_DOWN,
    /** Pause; when paused, go on. */
    PAUSE,
}

/** A button on a controller was pressed. */
data class ControlPress(val address: String, val deviceName: String, val control: WorkoutControl)

/** A plugin's side of [SensorHub]: what its devices can do, which are there, and what they measure. */
interface DeviceRegistration {
    /** What workouts want from this plugin's devices right now: measure and [give] that, and nothing when it is empty. */
    val wanted: StateFlow<Set<Metric>>

    /** What workouts let this plugin's controllers do right now. */
    val wantedControls: StateFlow<Set<WorkoutControl>>

    /**
     * What the plugin's devices can measure when asked, also while they are out of reach. Empty when none
     * is paired or the plugin is off. A plugin whose values are [SensorPrecision.LATE] is only asked for
     * what no other plugin has a [SensorPrecision.WRIST] device for.
     */
    fun offers(metrics: Set<Metric>, precision: SensorPrecision = SensorPrecision.EXACT, controls: Set<WorkoutControl> = emptySet())

    /** The devices to show to workouts now, in place of those from before. Addresses only have to differ within the plugin. */
    fun show(devices: List<SensorDevice>)

    /**
     * A value just measured by one of the devices in [show]. STEPS is the device's running total of the
     * day; everything else is the value right now.
     */
    fun give(address: String, metric: Metric, value: Double)

    /** A button was pressed on one of the devices in [show]. Dropped when no workout wants it. */
    fun press(address: String, control: WorkoutControl)

    /** From API 12: a button of a device in [show] went down ([down] true) or came up. Null: a press of a device that does not say when it comes up. */
    fun button(address: String, key: String, down: Boolean?) = Unit

    /**
     * From API 16: the workout going on and what its sport offers, for a device that shows it, such as an app on a
     * watch. Null when no workout runs.
     */
    val workout: StateFlow<WorkoutNow?> get() = NoWorkout

    /**
     * From API 16: the person asked a device that shows [workout] for one of its actions, such as pause. Done when
     * [sport] is still the one going on; the sport decides how far it goes, as for a controller button.
     */
    fun act(address: String, sport: String, action: String) = Unit
}

private val NoWorkout: StateFlow<WorkoutNow?> = kotlinx.coroutines.flow.MutableStateFlow(null)

/** How far a device's heart rate can be trusted. The best one that has something to say counts. */
enum class SensorPrecision {
    /** Feels every beat or every turn: a chest or arm strap, a power meter. */
    EXACT,
    /** Live, but from the wrist: a band or watch. Stands back while a strap has a value. */
    WRIST,
    /** Values a band or watch saved, which arrive minutes late. */
    LATE,
}

/** What a sensor measures; one device can do several (a power meter with cadence). */
@Serializable
enum class SensorKind(val label: String, val metrics: Set<Metric>) {
    HEART_RATE(tr("Heart rate"), setOf(Metric.HEART_RATE)),
    POWER(tr("Power"), setOf(Metric.POWER, Metric.CADENCE)),
    CADENCE_SPEED(tr("Cadence / speed"), setOf(Metric.CADENCE, Metric.SPEED)),
    STEPS(tr("Steps"), setOf(Metric.STEPS)),
    /** Measures nothing: its buttons do something in a workout, see [WorkoutControl]. */
    CONTROLLER(tr("Buttons"), emptySet());

    companion object {
        /** The kinds a device that measures [metrics] is shown as. */
        fun of(metrics: Set<Metric>): Set<SensorKind> = metrics.mapNotNull {
            when (it) {
                Metric.HEART_RATE -> HEART_RATE
                Metric.POWER -> POWER
                Metric.CADENCE, Metric.SPEED -> CADENCE_SPEED
                Metric.STEPS -> STEPS
                else -> null
            }
        }.toSet()
    }
}

data class SensorDevice(
    val address: String,
    val name: String,
    val kinds: Set<SensorKind>,
    val connected: Boolean = false,
    val error: String? = null,
    /** Latest fresh value per metric (HEART_RATE, POWER, CADENCE, SPEED); empty when nothing is fresh. */
    val latest: Map<Metric, Double> = emptyMap(),
    val precision: SensorPrecision = SensorPrecision.EXACT,
    /** How long a value counts as current, for a device that reports less often than every few seconds. */
    val freshMs: Long? = null,
)

/** One value from one device. Metrics: HEART_RATE (bpm), POWER (W), CADENCE (rpm), SPEED (km/h), STEPS (total of the day). */
data class SensorReading(
    val address: String,
    val deviceName: String,
    val metric: Metric,
    val value: Double,
    val timeEpochMs: Long,
    /** [value] combined with what the other connected devices say about the same thing right now, see [SensorFusion]. */
    val fused: Double = value,
    /** How long the value counts as current, when the device said so ([SensorDevice.freshMs]). */
    val freshMs: Long? = null,
)

/** Connected devices that measure [kind]. */
fun List<SensorDevice>.connectedWith(kind: SensorKind): List<SensorDevice> = filter { it.connected && kind in it.kinds }

/**
 * The address of a device says how precise it is, because recordings are saved with nothing but the
 * address: "band-direct:AA:BB" is a wrist device. Without the part after the colon the address is from
 * a recording made before devices registered themselves; those have to stay readable.
 */
object BandAddress {
    /** Live, from a band or watch some plugin is connected to. */
    const val DIRECT = "band-direct"
    /** What the band saved, read back after a workout. The name is in saved files. */
    const val SAVED = "health-connect"
    /** Saved minutes that arrive late while a workout runs. The name is in saved files. */
    const val DELAYED = "band-gadgetbridge"

    /** What a device is called among the shared sensors and in recordings, from its own [address]. */
    fun of(precision: SensorPrecision, address: String): String = when (precision) {
        SensorPrecision.EXACT -> address
        SensorPrecision.WRIST -> "$DIRECT:$address"
        SensorPrecision.LATE -> "$DELAYED:$address"
    }

    /** The device's own address again. */
    fun deviceOf(address: String): String = address.removePrefix("$DIRECT:").removePrefix("$DELAYED:")

    fun isDirect(address: String) = address == DIRECT || address.startsWith("$DIRECT:")
    fun isDelayed(address: String) = address == DELAYED || address.startsWith("$DELAYED:")
    fun isBand(address: String) = rank(address) > 0

    /** How much a value from [address] counts beside others, lower is better; used by SensorFusion in shared/core. */
    fun rank(address: String) = when { address == SAVED || isDirect(address) -> 1; isDelayed(address) -> 2; else -> 0 }
}

/** One heart rate reading kept by an activity plugin while it records. */
@Serializable
data class HeartRatePoint(val timeEpochMs: Long, val bpm: Int)

/** Session tag ([SessionRecord.tags]) saying what an activity's ACTIVE_ENERGY_BURNED was computed from. */
object EnergySource {
    const val TAG = "energy_source"
    const val POWER = "power"
    const val HEART_RATE = "heart_rate"
    /** Activity type and duration only (MET tables), no intensity data. */
    const val ESTIMATE = "estimate"

    /** True when [new] rests on less than [old] did, so an older figure should stay. */
    fun isWeaker(new: String?, old: String?): Boolean = rank(new) < rank(old)
    private fun rank(source: String?) = listOf(ESTIMATE, HEART_RATE, POWER).indexOf(source)

    /** Session tag listing the monitoring devices that recorded data, comma separated. */
    const val DEVICES_TAG = "devices"

    /** Session tag naming the band the distance and route come from, when they are not the phone's. */
    const val DISTANCE_TAG = "distance_from"
}

/** Everything one device recorded for one metric during an activity. */
@Serializable
data class SensorTrace(
    val address: String,
    val deviceName: String,
    val metric: Metric,
    val points: List<SeriesRecord.Point> = emptyList(),
)
