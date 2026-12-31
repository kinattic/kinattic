package app.fittrack.shared.android

import app.fittrack.plugin.CommonActions
import android.content.Context
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Record
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.Recordings
import app.fittrack.plugin.ageYears
import app.fittrack.plugin.latestWeightKg
import app.fittrack.plugin.tr
import app.fittrack.shared.GpsFix
import app.fittrack.shared.HrZones
import app.fittrack.shared.Motion
import app.fittrack.shared.MovementState
import app.fittrack.shared.MovementTracker
import app.fittrack.plugin.TrackPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Runs one recording on the move, for any sport: GPS and the shared sensors feed the sport's
 * [MovementTracker], the screen gets a new snapshot every second, and the state is saved every ten
 * so it survives the app being closed. Main thread only.
 *
 * [E] is what the tracker reports (splits, goals), [T] the sport's tracker, [S] what the live screen shows.
 */
abstract class MovementController<E, T : MovementTracker<E>, S : Any>(
    protected val context: Context,
    private val records: () -> List<Record>,
    /** Monitoring devices shared by all activity plugins (heart rate straps, power meters, ...). */
    private val sensors: SensorHub?,
    protected val log: (String) -> Unit,
    protected val clock: () -> Long,
    /** Who holds the shared sensors while recording. */
    private val owner: String,
    /** What a band recorded, for workouts that no strap did. */
    val recordings: Recordings?,
) {
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    protected val coach by lazy { VoiceCoach(context) }

    @Volatile
    protected var tracker: T? = null
        private set
    val isRecording: Boolean get() = tracker != null

    private val _active = MutableStateFlow<S?>(null)
    val active: StateFlow<S?> = _active.asStateFlow()

    private val _route = MutableStateFlow<List<TrackPoint>>(emptyList())
    val route: StateFlow<List<TrackPoint>> = _route.asStateFlow()

    private val _gpsAccuracy = MutableStateFlow<Float?>(null)
    /** Accuracy of the latest fix, also before an outdoor start, for the "GPS ready" badge. Null while the GPS is off. */
    val gpsAccuracy: StateFlow<Float?> = _gpsAccuracy.asStateFlow()

    /** Every paired monitoring device, live. */
    val sensorDevices: StateFlow<List<SensorDevice>> = sensors?.devices ?: MutableStateFlow(emptyList())

    private val gps = GpsSource(context, clock, ::onFix)
    private var tickJob: Job? = null
    private var lastSaveMs = 0L
    private val saving = Any()

    // What the sport brings.
    protected abstract val voice: Boolean
    protected abstract fun snapshot(tracker: T, now: Long): S
    protected abstract fun onSensor(tracker: T, reading: SensorReading): List<E>
    /** What the coach says for an event, or null to stay quiet. */
    protected abstract fun phrase(event: E): String?
    /** The state as text, for [store] to keep. */
    protected abstract fun encode(tracker: T): String
    /** Keeps the recording in progress on disk; null when it is over. Called on a background thread while recording. */
    protected abstract fun store(state: String?)
    protected abstract fun usesGps(tracker: T): Boolean
    protected abstract fun startService()
    protected abstract fun stopService()
    /** More phone sensors than GPS (the step counter). */
    protected open fun onBegin() = Unit
    protected open fun onEnd() = Unit

    protected fun listenToSensors() {
        sensors?.let { hub -> scope.launch { hub.readings.filter { it.metric in SensorHub.FOR_WORKOUTS }.collect { r -> tracker?.let { handle(onSensor(it, r)) } } } }
        // A controller button linked in the settings: pause does what the button on the screen does, the rest is the sport's.
        sensors?.let { hub -> scope.launch { hub.actions.collect { a -> if (a.sport == owner) tracker?.let { if (a.action == CommonActions.PAUSE) { if (it.paused) resume() else pause() } else onAction(a.action) } } } }
    }

    fun now() = clock()

    fun hasLocationPermission() = GpsSource.allowed(context)

    /** False when no fix can come: location is not allowed, or turned off on the phone. */
    fun canUseGps() = GpsSource.available(context)

    /** Picks up a recording that was going when the app was killed. Time while it was dead is not moving time. */
    protected fun restore(t: T, state: MovementState, message: String) {
        // Also when it had paused by itself: it would turn the GPS on whenever the phone wakes the app, for a widget say.
        if (clock() - state.lastAccrueMs > 60_000) t.pause(state.lastAccrueMs)
        begin(t)
        log(message)
    }

    protected fun begin(t: T) {
        tracker = t
        sensors?.acquire(owner, SensorHub.FOR_WORKOUTS)
        sensors?.listen(owner, owner)
        followGps(t)
        onBegin()
        startService()
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isActive) {
                val now = clock()
                handle(t.tick(now))
                publish()
                if (now - lastSaveMs > 10_000) save()
                delay(1000 - now % 1000)
            }
        }
        publish()
    }

    /** On while [t] records outdoors. A pause turns it off: nothing counts then, and a forgotten one could last for days. */
    private fun followGps(t: T) {
        when {
            !usesGps(t) || t.paused -> stopGps()
            hasLocationPermission() -> gps.start { log(tr("GPS unavailable: {0}", it)) }
            else -> log(tr("No location permission: recording without GPS"))
        }
    }

    protected fun pauseRecording(words: String) { tracker?.let { it.pause(clock()); followGps(it) }; save(); publish(); say(words) }

    protected fun resumeRecording(words: String) { tracker?.let { it.resume(clock()); followGps(it) }; publish(); say(words) }

    /** Pauses by hand, in the sport's words; also when the recording had paused by itself. */
    abstract fun pause()

    /** An action of its own, other than pause, from a linked controller button. Its id is also the sport's mapping name: [owner]. */
    protected open fun onAction(id: String) = Unit

    abstract fun resume()

    fun discard() = stopRecording()

    protected fun stopRecording() {
        tickJob?.cancel(); tickJob = null
        stopGps()
        onEnd()
        sensors?.release(owner)
        // Together, so a save still under way can't bring back a workout that is over.
        synchronized(saving) { tracker = null; store(null) }
        _active.value = null
        _route.value = emptyList()
        stopService()
    }

    /** Starts the notification again when the screen becomes visible (Android may have refused it from the background). */
    fun ensureService() { if (tracker != null) startService() }

    /** Listens to GPS once the person chose to go outdoors, so the fix is ready at the start. Costs battery: never without that choice. */
    fun warmUpGps(on: Boolean) {
        if (tracker != null) return
        if (on) gps.start() else stopGps()
    }

    private fun stopGps() {
        gps.stop()
        _gpsAccuracy.value = null
    }

    protected fun say(words: String) { if (voice) coach.say(words) }

    protected fun handle(events: List<E>) { if (voice) events.forEach { e -> phrase(e)?.let(coach::say) } }

    protected fun publish() {
        val t = tracker ?: return
        _active.value = snapshot(t, clock())
        val route = t.route()
        if (route.size != _route.value.size) _route.value = route
    }

    private fun save() {
        val t = tracker ?: return
        lastSaveMs = clock()
        val state = encode(t)
        scope.launch { withContext(Dispatchers.IO) { synchronized(saving) { if (tracker === t) store(state) } } }
    }

    private fun onFix(fix: GpsFix) {
        _gpsAccuracy.value = fix.accuracyM
        tracker?.let { handle(it.onFix(fix)) }
    }

    // --- The person --------------------------------------------------------

    /** The latest weigh-in from anywhere in the app. */
    fun bodyWeightKg(): Double? = records().latestWeightKg()
    fun body(): HeartRateEnergy.Body? = HeartRateEnergy.bodyFrom(records(), LocalDate.now().year)
    fun maxHr(): Int = HrZones.maxHr(records().ageYears(LocalDate.now().year))
}
