package app.fittrack.plugin

import kotlinx.coroutines.flow.StateFlow

/**
 * What a device recorded while a workout went on and handed over later. The one form for every device, sport and
 * kind of value: who hands it over does not know the sport, and the sport does not know the device.
 */
data class DeviceRecording(
    /** Where the values come from, as shown to the person next to what they gave, such as "Band (Venu 3)". */
    val name: String,
    /**
     * By kind, in the unit of [Measurements], each from one source only, oldest first. STEPS are those of the
     * minute that begins at the point's time; everything else is the value at that moment.
     */
    val series: Map<Metric, List<SeriesRecord.Point>> = emptyMap(),
    /** The device's own GPS: empty without one, or when the person keeps its workout apart. Null when nobody looked. */
    val route: List<TrackPoint>? = null,
    /** The device itself. */
    val device: String = name,
    /** The device's own workouts that [Metric.SPEED] is from. */
    val copies: List<String> = emptyList(),
) {
    operator fun get(metric: Metric): List<SeriesRecord.Point> = series[metric].orEmpty()
    val heartRate: List<SeriesRecord.Point> get() = get(Metric.HEART_RATE)
    val isEmpty: Boolean get() = series.values.all { it.isEmpty() } && route.isNullOrEmpty()

    companion object {
        /** With nothing but a heart rate. */
        fun ofBeats(name: String, points: List<SeriesRecord.Point>, route: List<TrackPoint>? = null) = DeviceRecording(name, mapOf(Metric.HEART_RATE to points), route)
    }
}

/** What became of a [DeviceRecording] a plugin was handed for one of its workouts. */
sealed interface Combined {
    /** It says nothing new. */
    data object Unchanged : Combined

    /** The plugin stored the workout again itself, in place of the old record. */
    data object StoredAgain : Combined

    /** The workout with its new figures, for the host to keep next to the record as it was. */
    data class Figures(val session: SessionRecord) : Combined

    companion object {
        fun figures(session: SessionRecord?): Combined = session?.let(::Figures) ?: Unchanged
    }
}

/**
 * The recordings of every band, watch and ring, for a plugin that records workouts. The host hands them over by
 * itself through [SourcePlugin.addRecording]; this is for a button that asks for them, and for what it says.
 */
interface Recordings {
    /** True while there is a device that something can come from. */
    val connected: Boolean

    /** What the last [look] found, and for which workout. */
    val message: StateFlow<Message?>

    data class Message(val workoutId: String, val text: String)

    /** Asks the devices for what they recorded during a finished workout, now. */
    fun look(workoutId: String)

    fun clearMessage()

    /**
     * Values of [metric] a band or watch saved between two times, oldest first, for a plugin that has to know whether
     * one was worn. STEPS are by the minute, and only from a device KinAttic is connected to itself. Empty without any.
     */
    suspend fun measured(metric: Metric, fromMs: Long, toMs: Long): List<SeriesRecord.Point> = emptyList()
}

/**
 * What a device saved by itself can be read back from here, for any time span. The live side of the same device is
 * [SensorHub.register].
 */
interface RecordingSource {
    /** True when a device's data can be read. */
    val connected: Boolean

    /**
     * Values of [metric] between two times as they are saved, by where they come from: the device's name, or the
     * package of the app that passes them on. In the unit of [Measurements], STEPS by the minute. Empty when it has
     * none, null when they can't be read.
     */
    suspend fun recorded(metric: Metric, fromMs: Long, toMs: Long): Map<String, List<SeriesRecord.Point>>?

    /**
     * What to call the source named in [recorded], or in a workout's "source" tag, when it is known here: an app
     * that passes data on is given by its package. Null when it is not from this source.
     */
    fun nameOf(source: String): String? = null

    /** Asks for fresh data from the device; false when nothing can be asked. */
    fun requestSync(): Boolean

    /** What was saved with a workout this source copied into the activity log, or null when it isn't one of its own. */
    fun recordingOf(session: SessionRecord): DeviceRecording? = null

    /** A workout from this time was deleted: the device's copy of it goes too and stays away. */
    fun workoutDeleted(startEpochMs: Long, endEpochMs: Long) = Unit
}

/**
 * A plugin that knows a band, watch or ring. Everything the app does with one (cards on Home, heart rate and
 * routes for workouts, which page to open) goes through this, so a plugin for another one only has to say
 * what it knows. What it measures live goes through [SensorHub.register].
 */
interface WearablePlugin : SourcePlugin {
    /** What it measured and saved. */
    val recordings: RecordingSource

    /**
     * True when KinAttic is connected to the device itself, false when another app passes its data on. A direct
     * one is asked and shown first, as its data is finer.
     */
    val direct: Boolean

    /** The device as it is now, for the card on Home. */
    val shown: StateFlow<WearableShown>

    /** Since when a [direct] device is paired: from then on it no longer needs the other apps. Null without one. */
    val pairedSinceEpochMs: Long? get() = null

    /** True when a workout that saved its heart rate under this device name got it from here. Workouts keep only the name. */
    fun recorded(deviceName: String): Boolean
}

data class WearableShown(
    /** What to call it on its card. */
    val name: String,
    /** A device is paired, or an app's data can be read. */
    val connected: Boolean,
    /** The newest heart rate, live or saved. */
    val heartRate: Double? = null,
)

/** Several devices as one: the first that has something to say wins. [sources] are the ones turned on. */
class RecordingSources(private val sources: () -> List<RecordingSource>) : RecordingSource {
    override val connected get() = sources().any { it.connected }

    override suspend fun recorded(metric: Metric, fromMs: Long, toMs: Long): Map<String, List<SeriesRecord.Point>>? {
        var nothing: Map<String, List<SeriesRecord.Point>>? = null
        for (s in sources()) {
            val found = (if (s.connected) s.recorded(metric, fromMs, toMs) else null) ?: continue
            if (found.values.any { it.isNotEmpty() }) return found
            nothing = found
        }
        return nothing
    }

    override fun nameOf(source: String) = sources().firstNotNullOfOrNull { it.nameOf(source) }

    override fun requestSync() = sources().count { it.requestSync() } > 0
}
