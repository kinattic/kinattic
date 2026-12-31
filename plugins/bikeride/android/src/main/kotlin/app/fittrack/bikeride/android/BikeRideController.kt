package app.fittrack.bikeride.android

import app.fittrack.plugin.CommonActions
import app.fittrack.plugin.SportActions
import app.fittrack.plugin.SportAction
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.bikeride.BikeEnergy
import app.fittrack.bikeride.BikeEvent
import app.fittrack.bikeride.BikeGpx
import app.fittrack.bikeride.BikeJson
import app.fittrack.bikeride.BikeRides
import app.fittrack.bikeride.BikeSnapshot
import app.fittrack.bikeride.BikeTracker
import app.fittrack.bikeride.CompletedBikeRide
import app.fittrack.bikeride.RideGoal
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.Recordings
import app.fittrack.shared.BandHeartRate
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.Record
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SensorReading
import app.fittrack.shared.android.MovementController
import app.fittrack.shared.android.WorkoutNotificationService
import app.fittrack.plugin.SeriesRecord
import app.fittrack.shared.DistanceUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.TextStyle
import java.util.UUID

data class BikeSettings(
    val autoPause: Boolean = true,
    val voice: Boolean = true,
    val keepScreenOn: Boolean = true,
)

/**
 * Owns the outdoor ride in progress: GPS and every paired sensor feed a [BikeTracker]; finished rides
 * are saved and emitted, and topped up with the band's heart rate from Health Connect when no strap
 * recorded any. Main thread only.
 */
class BikeRideController(
    context: Context,
    private val repo: BikeRideRepository,
    private val settingsStore: PluginSettings,
    private val provenance: Provenance,
    private val emit: (Record) -> Unit,
    private val retract: (String) -> Unit,
    records: () -> List<Record>,
    sensors: SensorHub?,
    log: (String) -> Unit,
    recordings: Recordings? = null,
    clock: () -> Long = System::currentTimeMillis,
) : MovementController<BikeEvent, BikeTracker, BikeSnapshot>(context, records, sensors, log, clock, owner = "bikeride", recordings) {
    private val _lastFinished = MutableStateFlow<CompletedBikeRide?>(null)
    val lastFinished: StateFlow<CompletedBikeRide?> = _lastFinished.asStateFlow()

    private val _history = MutableStateFlow(repo.history())
    val history: StateFlow<List<CompletedBikeRide>> = _history.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<BikeSettings> = _settings.asStateFlow()

    init {
        repo.loadActive()?.let { state -> restore(BikeTracker(state), state, tr("Picked up ride {0}", state.name)) }
        listenToSensors()
    }

    // --- Starting and stopping ---------------------------------------------

    /** Whether the last ride was started outdoors, which the start card then opens on. It turns no GPS on by itself. */
    var lastOutdoor: Boolean = settingsStore.getString(KEY_OUTDOOR) == "true"
        set(value) { field = value; settingsStore.putString(KEY_OUTDOOR, value.toString()) }

    fun start(unit: DistanceUnit, goal: RideGoal = RideGoal.Free) {
        if (tracker != null) return
        lastOutdoor = true
        val now = clock()
        val t = BikeTracker.start(UUID.randomUUID().toString(), defaultName(now), unit, now, settings.value.autoPause, goal)
        // Devices already connected count from the start, even before their first reading.
        sensorDevices.value.filter { it.connected }.forEach { t.noteDevice(it.name) }
        begin(t)
        say(tr("Ride started"))
    }

    override fun pause() = pauseRecording(tr("Ride paused"))

    override fun resume() = resumeRecording(tr("Ride resumed"))

    /** Ends the ride, saves it and hands its records to the store. False when it was too short to keep. */
    fun finish(): Boolean {
        val t = tracker ?: return false
        val now = clock()
        val weight = bodyWeightKg()
        val body = body()
        val ride = t.finish(now, { moving, samples, hr, traces ->
            BikeEnergy.estimate(moving, samples, hr, traces, weight, body, t.state.elevGainM)
        }, weight)
        stopRecording()
        if (ride == null) return false
        store(ride)
        _lastFinished.value = ride
        log(tr("Finished {0}: {1} km in {2} s, {3} kcal ({4})", ride.name, "%.2f".format(I18n.locale, ride.distanceM / 1000), ride.movingS, ride.activeKcal.toInt(), ride.energySource))
        say(tr("Ride complete. {0} in {1}.", coach.distanceWords(ride.distanceM, ride.unit), coach.duration(ride.movingS.toDouble())))
        return true
    }

    private fun store(ride: CompletedBikeRide) {
        repo.save(ride)
        BikeRides.toRecords(ride, provenance, mapOf("ride_json" to repo.rideFile(ride.id).absolutePath)).forEach(emit)
        _history.value = (listOf(ride) + _history.value.filter { it.id != ride.id }).sortedByDescending { it.startMs }
    }

    fun clearSummary() { _lastFinished.value = null; recordings?.clearMessage() }

    fun deleteRide(id: String) {
        val r = _history.value.firstOrNull { it.id == id }
        repo.delete(id)
        retract(r?.recordId ?: id)
        _history.value = _history.value.filter { it.id != id }
        if (_lastFinished.value?.id == id) _lastFinished.value = null
    }

    /** Deletes the ride behind a session record: a ride updated later has a record id of its own. */
    fun deleteByRecordId(recordId: String) =
        deleteRide(_history.value.firstOrNull { it.recordId == recordId }?.id ?: recordId)

    /** Puts what a band measured together with the saved ride and stores it again. Null when nothing changes. */
    fun addBand(id: String, band: DeviceRecording, body: HeartRateEnergy.Body?): CompletedBikeRide? {
        val ride = _history.value.firstOrNull { it.id == id } ?: return null
        val updated = BikeRides.withBand(ride, band, body, clock()) ?: return null
        // The new record first: a ride that is gone for a moment would take the band's copy with it.
        store(updated)
        retract(ride.recordId)
        if (_lastFinished.value?.id == id) _lastFinished.value = updated
        return updated
    }

    /** Works the calories of one saved ride out again and keeps the result. Null when it is gone. */
    fun recalculate(id: String, bodies: BodyLog): SessionRecord? {
        val old = _history.value.firstOrNull { it.id == id } ?: return null
        val new = BikeRides.recalculate(old, bodies)
        if (new != old) {
            repo.save(new)
            _history.value = _history.value.map { if (it.id == id) new else it }
        }
        return BikeRides.toSession(new, provenance)
    }

    fun gpxFile(r: CompletedBikeRide): File = repo.gpxFile(r.id).apply { writeText(BikeGpx.write(r)) }

    // --- Settings -------------------------------------------------------------

    fun updateSettings(s: BikeSettings) {
        _settings.value = s
        settingsStore.putString(KEY_AUTO_PAUSE, s.autoPause.toString())
        settingsStore.putString(KEY_VOICE, s.voice.toString())
        settingsStore.putString(KEY_SCREEN_ON, s.keepScreenOn.toString())
    }

    private fun loadSettings() = BikeSettings(
        autoPause = settingsStore.getString(KEY_AUTO_PAUSE)?.toBooleanStrictOrNull() ?: true,
        voice = settingsStore.getString(KEY_VOICE)?.toBooleanStrictOrNull() ?: true,
        keepScreenOn = settingsStore.getString(KEY_SCREEN_ON)?.toBooleanStrictOrNull() ?: true,
    )

    // --- What the shared recorder asks for --------------------------------------

    override val voice get() = settings.value.voice
    override fun snapshot(tracker: BikeTracker, now: Long) = tracker.snapshot(now)
    override fun onSensor(tracker: BikeTracker, reading: SensorReading) = tracker.onSensorReading(reading)
    override fun encode(tracker: BikeTracker) = BikeJson.encodeLive(tracker.state)
    override fun store(state: String?) = repo.saveActive(state)
    override fun usesGps(tracker: BikeTracker) = true
    /** The location service needs the location permission; without it the ride records while the screen is on. */
    override fun startService() { if (hasLocationPermission()) WorkoutNotificationService.start<BikeRideService>(context) }
    override fun stopService() = WorkoutNotificationService.stop<BikeRideService>(context)

    override fun phrase(event: BikeEvent): String = when (event) {
        is BikeEvent.SplitDone -> {
            val unit = tracker?.state?.unit ?: DistanceUnit.KM
            tr("{0}. {1}. Average speed {2} {3}.", coach.distanceWords(event.totalM, unit), coach.duration(event.movingS), unit.speed(event.split.speedKmh).toInt(),
                if (unit == DistanceUnit.KM) tr("kilometres per hour") else tr("miles per hour"))
        }
        BikeEvent.AutoPaused -> tr("Auto paused")
        BikeEvent.AutoResumed -> tr("Resumed")
        BikeEvent.GoalHalfway -> tr("You're halfway there.")
        BikeEvent.GoalReached -> tr("Goal reached. Great ride.")
    }

    private fun defaultName(now: Long): String {
        val date = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
        val day = date.dayOfWeek.getDisplayName(TextStyle.FULL, I18n.locale)
        return when (date.hour) {
            in 5..11 -> tr("{0} morning ride", day)
            in 12..16 -> tr("{0} afternoon ride", day)
            in 17..21 -> tr("{0} evening ride", day)
            else -> tr("{0} night ride", day)
        }
    }

    companion object {
        /** Names the mapping of controller buttons of outdoor rides: the owner given to the movement controller. */
        const val SPORT = "bikeride"

        val actions: SportActions get() = SportActions(SPORT, tr("Outdoor rides"), listOf(SportAction(CommonActions.PAUSE, tr("Pause and go on"))))
        const val KEY_AUTO_PAUSE = "auto_pause"
        const val KEY_VOICE = "voice"
        const val KEY_OUTDOOR = "last_outdoor"
        const val KEY_SCREEN_ON = "keep_screen_on"
    }
}
