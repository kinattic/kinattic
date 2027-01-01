package app.fittrack.plugin

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * A source plugin turns some outside input (a BLE device, a health store, a photo)
 * into [Record]s. It never writes to storage itself: it hands records to
 * [PluginContext.emit] and the core decides where they go.
 *
 * This is for the plugins that are part of the app: Kotlin modules, for what needs the phone itself (Bluetooth
 * protocols, GPS, screens of their own). A plugin never depends on the app or on another plugin; what it needs
 * from them comes through [PluginContext]. When one of the calls below fails, the host carries on without the
 * answer, and a plugin whose [attach] fails stays off. Plugins people install as a file are something else: see
 * docs/plugin-api.md.
 */
interface SourcePlugin {
    /** Who it is, how it looks and where it is in the app. */
    val manifest: PluginManifest

    /** How far it is set up, for the settings. [records] are all live ones. Asked after [attach], and again on [changes]. */
    fun status(records: List<Record>): PluginStatus

    /**
     * What its card on Home shows, or null for what every sport shows: its last 7 days. Asked after [attach],
     * and again with new records and on [changes].
     */
    fun homeNumbers(records: List<Record>, nowMs: Long): CardNumbers? = null

    /** Another value whenever [status], [homeNumbers] or [lastSyncEpochMs] would answer differently for another reason than new records. */
    val changes: Flow<Any?> get() = emptyFlow()

    /** When it last fetched what a device or another app had saved; null for a plugin that does not fetch. */
    fun lastSyncEpochMs(): Long? = null

    /** Called once by the host. The plugin keeps [context] for its lifetime. */
    fun attach(context: PluginContext)

    /**
     * What this plugin can attach to a request to the AI planner, for the person to pick from.
     * Read after [attach]. Leave it empty when the plugin has nothing of its own to tell.
     */
    val promptInfo: List<PromptInfo> get() = emptyList()

    /**
     * What the person can set in this plugin right now, for the search on the settings page. Leave out what is not
     * there yet, such as the settings of a device nobody paired. Read after [attach]; null when there is nothing to set.
     */
    val options: PluginOptions? get() = null

    /**
     * What its workouts can do when a controller button linked to it is pressed (API 12), one list per sport it
     * records. The app adds "Controller buttons" for each to its settings; the workout listens with
     * [SensorHub.listen] under the same [SportActions.sport].
     */
    val controllerActions: List<SportActions> get() = emptyList()

    /**
     * What the plugin is recording right now, or null. The host shows it above the tabs, brings it back
     * when the app is opened and does not let the plugin be turned off meanwhile. Read after [attach].
     */
    val ongoing: StateFlow<OngoingActivity?> get() = NothingOngoing

    /**
     * The person turned the plugin on or off, or the app came to the front or left it. A plugin that is
     * off stays attached, so what it recorded can still be read; it stops scanning, connecting and syncing.
     */
    fun onHostState(state: HostState) = Unit

    /**
     * Deletes one of this plugin's sessions with everything it keeps about it, and withdraws the record.
     * False when the plugin keeps nothing of its own: the host then withdraws the record itself.
     */
    fun deleteSession(session: SessionRecord): Boolean = false

    /**
     * The person deleted a workout of another plugin. One that recorded the same time without being asked to drops its
     * own copy, which would show up in its place otherwise.
     */
    fun otherDeleted(startEpochMs: Long, endEpochMs: Long) = Unit

    /**
     * Deletes files that only belong to sessions which are not in [records] any more. The host asks now and then, off
     * the main thread, with every live record. What may still be shown somewhere has to stay.
     */
    fun dropUnused(records: List<Record>) = Unit

    /**
     * How to work the calories of saved workouts out again, by workout id: with today's formulas and the
     * person as they were that day ([bodies]). Each one returns the session with its new figure, or null
     * to leave it. [sessions] are this plugin's records.
     */
    fun recalculations(sessions: List<SessionRecord>, bodies: BodyLog): Map<String, suspend () -> SessionRecord?> = emptyMap()

    /**
     * A device recorded [session] too, and handed its data over later. Combine it with what this plugin
     * measured (see [SensorFusion]) and work the calories out once from the result; never add the two up.
     * Always start from the workout as it was recorded: this is called again whenever the device has more.
     */
    suspend fun addRecording(session: SessionRecord, recording: DeviceRecording, bodies: BodyLog): Combined = Combined.Unchanged

    /**
     * What a finished workout still has no (or not all) values of, and a device may have recorded. The host asks the
     * devices for it a few times after the workout ended.
     */
    fun lacks(session: SessionRecord): Set<Metric> = if (Metric.HEART_RATE_AVG in session.summary) emptySet() else setOf(Metric.HEART_RATE)

    /** The GPS route of a session, for its map and the altitude in its charts. Empty without one. */
    fun routeOf(session: SessionRecord): List<TrackPoint> = emptyList()

    /**
     * Finer readings between two times that the plugin keeps itself, beside its records: a band's heart rate
     * by the minute, where the records only have the day's average. For looking at a day; empty without any.
     */
    suspend fun readings(fromMs: Long, toMs: Long): List<SeriesRecord> = emptyList()

    /** The folders in the app's files where the plugin keeps data of its own, for backups. Asked before [attach]. */
    val dataFolders: List<DataFolder> get() = emptyList()

    /** What it has, in formats other apps read, for every backup. Read after [attach]. */
    fun exports(): List<ExportFile> = emptyList()

    /** Whether the person wants [activity] in miles, when this plugin has a setting for it; null when it has no say. */
    fun showsMiles(activity: ActivityType): Boolean? = null

    /** Release devices, stop jobs. The host may call [attach] again later. */
    fun detach()
}

/** A workout in progress. */
data class OngoingActivity(
    val title: String,
    val paused: Boolean,
    /** Time so far, for a plugin that reports it as it goes. */
    val seconds: Long = 0,
    /** Set when the clock simply runs from here, so the plugin need not report every second. */
    val sinceEpochMs: Long? = null,
    /**
     * What the workout shows right now, most important first, for a screen elsewhere, such as a watch (plugin API
     * 16). Texts are ready to show: translated, numbers formatted. Leave it empty when there is nothing to show.
     */
    val values: List<LiveValue> = emptyList(),
    /** The step of a planned workout it is in, or null without a plan. */
    val step: LiveStep? = null,
)

/** One number of a workout in progress: "Power", "212", "W". [target] is what it should be, when the workout says so. */
data class LiveValue(val label: String, val value: String, val unit: String = "", val target: String? = null)

/**
 * The step of a planned workout: its name ("Level 3 of 8", "Rest"), the seconds left in it, how far it is (0 to 1) and
 * what comes next. Texts are translated.
 */
data class LiveStep(val label: String, val secondsLeft: Long? = null, val part: Double? = null, val next: String? = null)

/**
 * The workout going on right now, for a device that shows it and offers its sport's actions (plugin API 16): a watch
 * app with the training screen. [sport] is what [SensorHub.listen] and the actions go by, [name] the sport's name to
 * show, [actions] what it does when asked (the same as for controller buttons).
 */
data class WorkoutNow(val sport: String, val name: String, val activity: OngoingActivity, val actions: List<SportAction> = emptyList())

data class HostState(
    /** The person has the plugin turned on. */
    val enabled: Boolean,
    /** The app is on screen. */
    val visible: Boolean,
)

/** What the host offers a plugin. */
interface PluginContext {
    /**
     * Hand a record to the core. Safe to call from any thread. Its provenance has to name this plugin: the
     * host refuses one in another plugin's name.
     */
    fun emit(record: Record)

    /** Withdraw a record this plugin emitted earlier, by its id. Those of other plugins stay. */
    fun retract(recordId: String)

    /**
     * Every live record in the shared store, from all plugins, oldest first,
     * with retracted ones already removed.
     */
    val records: StateFlow<List<Record>>

    /** Small key-value settings scoped to this plugin. */
    fun settings(): PluginSettings

    fun log(message: String)

    /**
     * Where devices and workouts meet: a plugin that records physical activity asks for measurements here, one
     * that is connected to a device offers it here. Null when the host has none.
     */
    val sensors: SensorHub? get() = null

    /** What bands and watches recorded during workouts, for a button that asks for it. Null when the host has none. */
    val recordings: Recordings? get() = null

    /** The host's AI provider for quick imports on "add new" screens. Null when the host has none. */
    val ai: AiAssist? get() = null
}

interface PluginSettings {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
    fun getInt(key: String, default: Int): Int = getString(key)?.toIntOrNull() ?: default
    fun putInt(key: String, value: Int) = putString(key, value.toString())
    fun getDouble(key: String, default: Double): Double = getString(key)?.toDoubleOrNull() ?: default
    fun putDouble(key: String, value: Double) = putString(key, value.toString())
}
