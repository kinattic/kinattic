package app.fittrack.app.plugins

import app.fittrack.plugin.CommonActions
import kotlinx.coroutines.CancellationException
import android.content.Context
import android.util.Log
import app.fittrack.content.ContentLibrary
import app.fittrack.insights.ManualActivity
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Record
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.WorkoutControl
import app.fittrack.plugin.latestWeightKg
import app.fittrack.plugin.writeSafely
import app.fittrack.shared.android.GpsSource
import app.fittrack.shared.android.StepSource
import app.fittrack.shared.android.WorkoutNotificationService
import app.fittrack.pluginkit.Effort
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.LiveBody
import app.fittrack.pluginkit.LiveSpec
import app.fittrack.pluginkit.LiveSport
import app.fittrack.pluginkit.LiveState
import app.fittrack.pluginkit.SportPlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** What the screen shows of a session in progress. */
data class LiveSnapshot(
    val plugin: SportPlugin, val paused: Boolean, val seconds: Long, val values: Map<String, Double>,
    /** Which of the phone's own sensors take part. */
    val phoneGps: Boolean = false, val phoneSteps: Boolean = false,
) {
    /** The phone is put away, so movement is up to a band. */
    val fromBand: Boolean get() = !phoneGps && !phoneSteps && plugin.spec.live?.accepts.orEmpty().any { it == LiveSpec.GPS || it == LiveSpec.STEPS }
}

/**
 * Tracks one session of an installed sport while it is played. Reads every paired and connected
 * source of the data the sport accepts, hands it to the plugin once a second and shows and stores
 * what comes back. It goes on with the screen off and survives the app being closed. Main thread only.
 */
class LiveSports(
    private val context: Context,
    private val hub: SensorHub,
    private val records: () -> List<Record>,
    private val save: (Record) -> Unit,
    private val routes: SportRoutes,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val file = File(context.filesDir, "live-sport.json")
    private val json = Json { ignoreUnknownKeys = true }

    private val gps = GpsSource(context, clock) { live?.onFix(it.timeEpochMs, it.lat, it.lon, it.accuracyM, it.speedMps, it.altitudeM) }
    private val steps = StepSource(context) { live?.onStepCount(it, clock()) }

    private var live: LiveSport? = null

    /** What a plan wants to start: its page asks the questions with these answers filled in. */
    class Planned(val provenanceId: String, val effort: Effort, val inputs: Map<String, String>)
    val planned = MutableStateFlow<Planned?>(null)
    private var ticker: Job? = null
    private var savedMs = 0L

    private val _active = MutableStateFlow<LiveSnapshot?>(null)
    val active: StateFlow<LiveSnapshot?> = _active.asStateFlow()

    init {
        val saved = runCatching { json.decodeFromString(LiveState.serializer(), file.readText()) }.getOrNull()
        val plugin = saved?.let { s -> InstalledPlugins.sports.items.firstOrNull { it.id == s.packId } }
        // A session that cannot go on is dropped: failing here every time would keep the app from opening.
        val restored = if (saved == null || plugin == null) null else guarded("restore") { LiveSport(plugin, saved, body()).also { it.restored(clock()); it.values(clock()) } }
        if (restored != null) begin(restored) else file.delete()
        scope.launch { hub.readings.collect { r -> guarded("reading") { live?.onReading(r) } } }
        scope.launch {
            // A controller button linked in the sport's settings. The hub also passes on the actions of other workouts.
            hub.actions.collect { a -> if (a.sport == live?.plugin?.provenanceId && a.action == CommonActions.PAUSE) togglePause() }
        }
        // A sport that is turned off or deleted while it is played: keep what was recorded.
        scope.launch { ContentLibrary.state.collect { live?.let { l -> if (InstalledPlugins.sports.items.none { it.id == l.plugin.id }) finish() } } }
    }

    fun hasLocation() = GpsSource.allowed(context)

    fun hasSteps() = StepSource.allowed(context)

    fun start(plugin: SportPlugin, effort: Effort, inputs: Map<String, String>) {
        if (live != null) return
        begin(LiveSport(plugin, LiveState(plugin.id, clock(), effort, inputs), body()))
    }

    private fun begin(l: LiveSport) {
        live = l
        readMarkers(l)
        hub.acquire(OWNER, l.wants)
        if (WorkoutControl.PAUSE in l.plugin.controls) hub.listen(OWNER, l.plugin.provenanceId)
        followGps(l)
        if (l.usesPhoneSteps) steps.start()
        WorkoutNotificationService.start<LiveSportService>(context)
        keep()
        publish()
        ticker = scope.launch {
            while (isActive) {
                delay(1000 - clock() % 1000)
                guarded("tick") {
                    val now = clock()
                    l.tick(now)
                    publish()
                    if (now - savedMs > 10_000) { keep(); readMarkers(l) }
                }
            }
        }
    }

    /** The phone's GPS is off during a pause: nothing counts then, and a forgotten one could last for days. */
    private fun followGps(l: LiveSport) {
        if (l.usesPhoneGps && !l.state.paused) gps.start { Log.w("live", "GPS unavailable: $it") } else gps.stop()
    }

    /** A sport from a file must not take the app down with it: a second that fails is skipped. */
    private inline fun <T> guarded(what: String, call: () -> T): T? =
        runCatching(call).onFailure { if (it is CancellationException) throw it else Log.w("live", "$what failed", it) }.getOrNull()

    private fun body(): LiveBody {
        val all = records()
        return LiveBody(all.latestWeightKg() ?: ManualActivity.DEFAULT_WEIGHT_KG, HeartRateEnergy.bodyFrom(all, LocalDate.now().year))
    }

    /** Readings of device plugins the sport accepts, such as a body temperature, as long as they are from the last hours. */
    private fun readMarkers(l: LiveSport) {
        if (l.live.markers.isEmpty()) return
        val wanted = l.live.markers.toSet()
        val devices = InstalledPlugins.devices.items.filter { d -> d.markerNames.any { it in wanted } }
        val all = records()
        l.markers = devices.flatMap { d -> d.readings(all).takeLast(1).flatMap { r -> d.markerNames.intersect(wanted).map { it to r } } }
            .filter { clock() - it.second.timeEpochMs < MARKER_MS }
            .groupBy({ it.first }, { it.second }).mapValues { (_, r) -> r.maxBy { it.timeEpochMs }.value }
    }

    /** False while the phone's GPS stays off, also for a sport that would accept it. */
    val usesGps: Boolean get() = live?.usesPhoneGps == true

    fun togglePause() {
        val l = live ?: return
        if (l.state.paused) l.resume(clock()) else l.pause(clock())
        followGps(l)
        keep()
        publish()
    }

    /** Stores the session. False when it was too short to keep. */
    fun finish(): Boolean {
        val l = live ?: return false
        val done = l.finish("live-" + UUID.randomUUID(), clock())
        // Before the record, which the pages look for the route of.
        (done?.firstOrNull() as? SessionRecord)?.let { routes.save(it, l.state.track) }
        stop()
        done?.forEach(save)
        return done != null
    }

    fun discard() = stop()

    /** Starts the notification again when the app is opened (Android may have refused it from the background). */
    fun ensureService() { if (live != null) WorkoutNotificationService.start<LiveSportService>(context) }

    private fun stop() {
        ticker?.cancel(); ticker = null
        gps.stop()
        steps.stop()
        hub.release(OWNER)
        live = null
        file.delete()
        _active.value = null
        WorkoutNotificationService.stop<LiveSportService>(context)
    }

    private fun publish() {
        val l = live ?: return
        _active.value = LiveSnapshot(l.plugin, l.state.paused, l.seconds, l.values(clock()), l.usesPhoneGps, l.usesPhoneSteps)
    }

    private fun keep() {
        val l = live ?: return
        savedMs = clock()
        runCatching {
            file.writeSafely(json.encodeToString(LiveState.serializer(), l.state))
        }.onFailure { Log.w("live", "Session not saved: ${it.message}") }
    }

    companion object {
        private const val OWNER = "installed-sport"
        private const val MARKER_MS = 12 * 3_600_000L
    }
}
