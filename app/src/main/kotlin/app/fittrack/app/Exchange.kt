package app.fittrack.app

import android.util.Log
import app.fittrack.app.plugins.guarded
import app.fittrack.insights.ManualActivity
import app.fittrack.insights.Records
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.Combined
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.EnergyRevisionRecord
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.Recordings
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.BandReplay
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.LiveBody
import app.fittrack.pluginkit.LiveSpec
import app.fittrack.pluginkit.SportPlugin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.coroutines.CoroutineContext

/**
 * Where what devices recorded reaches the workouts of every sport, built in or from a file. There is one way for it:
 *
 * - Whenever the activity log changes (a workout ended, a band synced) it looks for workouts a device recorded too and
 *   hands the [DeviceRecording] to the plugin that owns the workout, which works distance and calories out once from
 *   everything (see SourcePlugin.addRecording). Nothing is added up. Workouts from before are done as well, the first time.
 * - After a workout the devices are asked a few times for what it still lacks, as they need a moment to sync.
 * - A button can ask right away ([look]).
 *
 * Neither side knows the other.
 */
@OptIn(FlowPreview::class)
class Exchange(private val app: FitTrackApp, private val scope: CoroutineScope, private val now: () -> Long = System::currentTimeMillis) : Recordings {
    private val timelines = WorkoutTimelines(app)
    private val settings = prefsSettings(app, PREFS)
    private val one = Mutex()
    private val asking = HashMap<String, Job>()

    private val _message = MutableStateFlow<Recordings.Message?>(null)
    override val message: StateFlow<Recordings.Message?> = _message.asStateFlow()

    override val connected: Boolean get() = app.bandSource.connected

    override fun clearMessage() { _message.value = null }

    private fun say(id: String, text: String) { _message.value = Recordings.Message(id, text) }

    fun start() {
        scope.launch {
            app.records.awaitLoaded()
            app.records.live.debounce(SETTLE_MS).conflate().collect { records ->
                run(records)
                Records.directWorkouts(records).filter { '~' !in it.id && it.endEpochMs > now() - JUST_ENDED_MS }.forEach(::askLater)
            }
        }
    }

    override suspend fun measured(metric: Metric, fromMs: Long, toMs: Long): List<SeriesRecord.Point> =
        app.bandSource.recorded(metric, fromMs, toMs).orEmpty().values.maxByOrNull { it.size }.orEmpty().sortedBy { it.timeEpochMs }

    // ---- asking ----

    override fun look(workoutId: String) {
        if (!connected) { say(workoutId, tr("Connect your band first (Settings › Devices).")); return }
        scope.launch(Dispatchers.Main) {
            say(workoutId, tr("Looking for your band's heart rate…"))
            var found = lookOnce(workoutId)
            if (found == Look.NOTHING && app.bandSource.requestSync()) { delay(SYNC_MS); found = lookOnce(workoutId) }
            when (found) {
                Look.UNREADABLE -> say(workoutId, tr("KinAttic can't read your band's heart rate. Check the band in Settings › Devices."))
                Look.NOTHING -> say(workoutId, tr("No new heart rate from your band for this workout yet. Sync the band, then try again."))
                Look.ADDED -> Unit
            }
        }
    }

    private enum class Look { ADDED, NOTHING, UNREADABLE }

    /** Hands over what there is for one workout, whether it was looked at before or not. */
    private suspend fun lookOnce(id: String): Look = withContext(Dispatchers.Default) {
        one.withLock {
            val records = app.records.live.value
            val s = session(id, records)?.let { widened(it, records) } ?: return@withLock Look.NOTHING
            val found = timelines.recordingFor(s, records, movement = replayed(s) != null)
            val recording = found.recording ?: return@withLock if (found.readable) Look.NOTHING else Look.UNREADABLE
            var result: Combined = Combined.Unchanged
            attempt(s) { result = handOver(s, recording, records, BodyLog(records), Dispatchers.Main) }
            if (result == Combined.Unchanged) return@withLock if (found.readable || recording.heartRate.isNotEmpty()) Look.NOTHING else Look.UNREADABLE
            if (recording.heartRate.isNotEmpty()) say(id, tr("Added {0} heart rate readings from your band.", recording.heartRate.size))
            Look.ADDED
        }
    }

    /** The workout on the device may be stopped a while later, so it is asked until what the workout lacks is there. */
    private fun askLater(session: SessionRecord) {
        val id = base(session)
        if (id in asking || !connected) return
        asking[id] = scope.launch(Dispatchers.Main) {
            for (wait in WAITS_MS) {
                delay(wait)
                if (lacks(session(id, app.records.live.value) ?: return@launch).isEmpty()) return@launch
                lookOnce(id)
                if (lacks(session(id, app.records.live.value) ?: return@launch).isEmpty()) return@launch
                app.bandSource.requestSync()
            }
        }
    }

    private fun lacks(s: SessionRecord): Set<Metric> {
        app.plugin(s.provenance.pluginId)?.let { p -> return p.guarded("lacks", emptySet()) { lacks(s) } }
        val sport = sportOf(s) ?: return emptySet()
        return when {
            replayed(s) != null -> if (BandReplay.hasWay(s)) emptySet() else setOf(Metric.SPEED)
            LiveSpec.HEART_RATE in sport.spec.live?.accepts.orEmpty() && Metric.HEART_RATE_AVG !in s.summary -> setOf(Metric.HEART_RATE)
            else -> emptySet()
        }
    }

    // ---- handing over ----

    /** What was handed over last time, by workout: "copies|heart rates|route points". */
    private fun seen(): MutableMap<String, String> =
        settings.getString(KEY_SEEN).orEmpty().lines().mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap(LinkedHashMap())

    internal suspend fun run(records: List<Record>, main: CoroutineContext = Dispatchers.Main) = one.withLock {
        val seen = seen()
        val sessions = Records.directWorkouts(records)
        // Only what is new: reading a band's heart rate for every workout each time would take long.
        val due = sessions.filter { s ->
            if (replayed(s) != null) return@filter true
            val old = seen[base(s)]
            old == null || s.endEpochMs > now() - RECENT_MS || old.substringBefore('|') != copies(s, records)
        }
        if (due.isEmpty()) return@withLock
        val bodies = BodyLog(records)
        var changed = false
        for (d in due) {
            val s = widened(d, records)
            val replayed = replayed(s) != null
            val recording = timelines.recordingFor(s, records, movement = replayed).recording
            // Those carry a note of their own about what they were worked out from.
            if (replayed) { if (recording != null) attempt(s) { handOver(s, recording, records, bodies, main) }; yield(); continue }
            val key = "${copies(s, records)}|${recording?.heartRate?.size ?: 0}|${recording?.route?.size ?: 0}"
            if (seen[base(s)] == key) continue
            // A workout the band says nothing about yet is only noted, unless a route it had was taken off.
            val had = seen[base(s)] != null
            if (recording != null || had) attempt(s) { handOver(s, recording ?: DeviceRecording("", route = emptyList()), records, bodies, main) } ?: continue
            seen[base(s)] = key
            changed = true
            yield()
        }
        if (changed) {
            val known = sessions.mapTo(HashSet(), ::base)
            settings.putString(KEY_SEEN, seen.filterKeys { it in known }.entries.joinToString("\n") { "${it.key}\t${it.value}" })
        }
    }

    /** To the plugin that owns the workout, and its answer into the activity log. */
    private suspend fun handOver(s: SessionRecord, recording: DeviceRecording, records: List<Record>, bodies: BodyLog, main: CoroutineContext): Combined {
        val plugin = app.plugin(s.provenance.pluginId)
        val result = if (plugin != null) withContext(main) { plugin.addRecording(s, recording, bodies) } else sportOf(s)?.let { toSport(it, s, recording, records, bodies) } ?: Combined.Unchanged
        if (result !is Combined.Figures) return result
        val revision = revision(s, result.session) ?: return Combined.Unchanged
        app.records.append(revision)
        return result
    }

    /** An installed sport brings formulas but no code of its own, so this is its side of the exchange. */
    private fun toSport(sport: SportPlugin, s: SessionRecord, recording: DeviceRecording, records: List<Record>, bodies: BodyLog): Combined {
        val live = s.tags["live"] == "true" && !BandReplay.byHand(s)
        // Logged by hand: the band's recording gives it the sport's results too, like a session played without the phone.
        if (!live && replayed(s) == null) return Combined.figures(ManualActivity.withBand(s, recording, bodies))
        val series = records.filterIsInstance<SeriesRecord>()
        val who = LiveBody(bodies.weightAt(s.endEpochMs) ?: ManualActivity.DEFAULT_WEIGHT_KG, bodies.bodyAt(s.endEpochMs))
        if (!BandReplay.replays(sport, s)) return Combined.figures(BandReplay.withHeartRate(sport, s, series, recording, who))
        if (replayed(s) == null) return Combined.Unchanged
        val updated = BandReplay.run(sport, s, series, recording, who, base(s) + "~" + now().toString(36)) ?: return Combined.Unchanged
        // Deleted or changed in the meantime: leave it, the next look sees the new state.
        if (app.records.live.value.none { it is SessionRecord && it.id == s.id }) return Combined.Unchanged
        app.records.appendAll(updated + RetractionRecord(s.provenance, s.id, now()))
        return Combined.StoredAgain
    }

    /**
     * A session of a sport logged by hand covers the whole of the band workouts that belong to it: the time typed in
     * is a guess, the band was there (user, Dec 29: "I cannot have my cellphone while chasing a ball").
     */
    private fun widened(s: SessionRecord, records: List<Record>): SessionRecord {
        if (!BandReplay.byHand(s) || sportOf(s)?.let { BandReplay.replays(it, s) } != true) return s
        val copies = Records.bandCopies(s, records).ifEmpty { return s }
        val start = minOf(s.startEpochMs, copies.minOf { it.startEpochMs })
        val end = maxOf(s.endEpochMs, copies.maxOf { it.endEpochMs })
        if (start == s.startEpochMs && end == s.endEpochMs) return s
        return s.copy(startEpochMs = start, endEpochMs = end, activeSeconds = s.activeSeconds + (s.startEpochMs - start + end - s.endEpochMs) / 1000)
    }

    private fun sportOf(s: SessionRecord): SportPlugin? = InstalledPlugins.sports.installed.firstOrNull { it.provenanceId == s.provenance.pluginId }

    /** The sport of a session that was played with the phone put away, and is worked out again from a device's recording alone. */
    private fun replayed(s: SessionRecord): SportPlugin? =
        if (s.startEpochMs < now() - REPLAY_MS) null else sportOf(s)?.takeIf { BandReplay.replays(it, s) }

    private fun session(id: String, records: List<Record>) = records.firstNotNullOfOrNull { r -> (r as? SessionRecord)?.takeIf { base(it) == id } }

    /** Only what differs, next to the session as it was recorded. Null when a person would see no change. */
    private fun revision(old: SessionRecord, new: SessionRecord): EnergyRevisionRecord? {
        val kcal = new.summary[Metric.ACTIVE_ENERGY_BURNED]
        val before = old.summary[Metric.ACTIVE_ENERGY_BURNED]
        val summary = new.summary.filter { (m, v) -> m != Metric.ACTIVE_ENERGY_BURNED && old.summary[m]?.let(Math::round) != Math.round(v) }
        val tags = new.tags.filter { (k, v) -> old.tags[k] != v }
        if (new.id != old.id || (summary.isEmpty() && tags.isEmpty() && kcal?.let(Math::round) == before?.let(Math::round))) return null
        return EnergyRevisionRecord(
            old.provenance, old.id, now(), kcal?.let { Math.round(it).toDouble() }, new.tags[EnergySource.TAG],
            before, old.tags[EnergySource.TAG], summary, tags - EnergySource.TAG,
        )
    }

    private fun base(s: SessionRecord) = s.id.substringBefore('~')

    private fun copies(s: SessionRecord, records: List<Record>) = Records.bandCopies(s, records).joinToString("+") { it.id }

    /** One damaged workout must not keep the others from being done. Null when it failed and is tried again. */
    private inline fun attempt(s: SessionRecord, work: () -> Unit): Unit? =
        try { work() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("exchange", "Left ${s.id} as it was", e); null }

    internal companion object {
        const val PREFS = "app.fusion"
        const val KEY_SEEN = "seen"
        private const val SETTLE_MS = 3_000L
        /** A band may hand over the rest of a workout days later; older ones change only with its list of workouts. */
        private const val RECENT_MS = 3 * 86_400_000L
        /** Bands keep a few days; older sessions of a sport played without the phone stay as they are. */
        private const val REPLAY_MS = 14 * 86_400_000L
        private const val JUST_ENDED_MS = 2 * 60_000L
        /** Waits between the looks after a workout. */
        private val WAITS_MS = longArrayOf(45_000, 75_000, 180_000, 300_000, 600_000)
        private const val SYNC_MS = 20_000L
    }
}
