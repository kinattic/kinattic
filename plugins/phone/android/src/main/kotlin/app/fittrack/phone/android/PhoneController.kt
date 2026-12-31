package app.fittrack.phone.android

import app.fittrack.shared.android.pluginScope
import android.app.NotificationManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.provider.Settings
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.latestProfile
import app.fittrack.shared.android.StepSource
import app.fittrack.shared.health.HealthImport
import app.fittrack.shared.health.HealthKind
import app.fittrack.shared.health.ImportedRecords
import app.fittrack.shared.health.WatchContent
import app.fittrack.shared.health.WatchMinute
import app.fittrack.shared.health.WatchStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class PhoneState(
    /** False on a phone without a step counter. */
    val hasCounter: Boolean = true,
    val on: Boolean = true,
    val allowed: Boolean = false,
    val counting: Boolean = false,
    /** The phone can count with the app closed, and whether it does: that needs the steps permission of Health Connect. */
    val canRecord: Boolean = false,
    val records: Boolean = false,
    val stepsToday: Int = 0,
)

/**
 * Collects the steps the phone counts, all day while the plugin is on and Android allows it, and finds the walks in
 * them. The phone writes them down itself ([recording]) and the app only fetches them when it is opened, so it need not
 * run and shows no notification. Where the phone can't do that, the step counter is looked at whenever the app runs. No GPS. What it saves goes into the activity log like a watch's data, marked as
 * [Provenance.KIND_PHONE] so that it only counts where nothing else recorded.
 */
class PhoneController(private val context: Context, private val host: PluginContext, private val recording: StepRecording = HealthConnectSteps(context), private val zone: () -> ZoneId = ZoneId::systemDefault) {
    private val scope = pluginScope(PhonePlugin.ID, Dispatchers.Default)
    private val one = Mutex()
    private val files = PhonePlugin.files(context)
    private val store = WatchStore(files.folder(FOLDER), zone)
    /** Where the counter was. Not in backups: another phone's counter is a different one. */
    private val markFile = files.local("phone-steps.txt")
    /** Since when the phone's own recording is read, and up to when it was. */
    private val recordingFile = files.local("phone-recorded.txt")
    private val manager = context.getSystemService(SensorManager::class.java)
    /** The one that wakes the phone to hand over its steps, where it can collect them first; else the plain one. */
    private val sensor: Sensor? = manager?.run {
        getDefaultSensor(Sensor.TYPE_STEP_COUNTER, true)?.takeIf { it.fifoMaxEventCount > 0 } ?: getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    }
    private val provenance = Provenance(PhonePlugin.ID, PhonePlugin.VERSION, deviceKind = Provenance.KIND_PHONE)
    private val imported = ImportedRecords(
        HealthImport(PhonePlugin.ID, PhonePlugin.VERSION, PREFIX, device = "phone", deviceKind = Provenance.KIND_PHONE), host.settings(), host.records, host::emit, host::retract,
    )

    private val _state = MutableStateFlow(PhoneState(hasCounter = sensor != null || recording.supported(), canRecord = recording.supported()))
    val state: StateFlow<PhoneState> = _state.asStateFlow()

    @Volatile private var visible = false
    private var mark: CounterMark? = null
    private val waiting = ArrayList<CounterMark>()
    private var storing: Job? = null
    private var logging: Job? = null
    private var following: Job? = null
    private var watching: Job? = null
    private var listening = false
    /** The oldest second of the steps that are new since the log was last brought in step. */
    private var oldestNew: Long? = null

    init {
        // Versions before 0.2.0 showed a notification all day.
        context.getSystemService(NotificationManager::class.java)?.deleteNotificationChannel("phone_steps")
        // Version 0.2.0 had them written down by Google Play services: go on where that was last read.
        val former = files.local("phone-recording.txt")
        runCatching { former.readText() }.getOrNull()?.split(',')?.getOrNull(2)?.toLongOrNull()?.let { if (!recordingFile.exists()) remember(it, it) }
        former.delete()
    }

    /** The plugin is on or off, the app is seen or not, or the permission was just given. */
    fun update(on: Boolean, visible: Boolean) {
        this.visible = visible
        val records = recording.available()
        val allowed = records || StepSource.allowed(context) && sensor != null
        val count = on && allowed
        val changed = count != _state.value.counting
        _state.update { it.copy(on = on, allowed = allowed, counting = count, records = records) }
        if (changed) {
            following?.cancel()
            following = if (count) scope.launch { followWatch() } else null
            if (!count) logging?.cancel()
        }
        // Also when it is off: it may have been turned off while Android did not answer.
        scope.launch { if (count) collect() else turnedOff() }
        if (count && visible && watching?.isActive != true) watching = scope.launch {
            while (this@PhoneController.visible && _state.value.counting) { delay(SEEN_EVERY_MS); collect() }
        }
    }

    /** Fetches the steps taken since the last time and brings the activity log in step with them. */
    suspend fun collect(nowMs: Long = System.currentTimeMillis()) {
        val days = one.withLock {
            settle(nowMs)
            if (!_state.value.counting) return
            if (!listening) fetch(nowMs)
            showToday()
            daysToLog(nowMs)
        }
        if (listening) {
            manager?.flush(listener)
            delay(FLUSHED_MS)
        }
        log(days, nowMs)
    }

    private suspend fun turnedOff(nowMs: Long = System.currentTimeMillis()) {
        val days = one.withLock {
            settle(nowMs)
            if (oldestNew == null) return
            daysToLog(nowMs)
        }
        log(days, nowMs)
    }

    private fun daysToLog(nowMs: Long): Long {
        val oldest = oldestNew ?: return 2
        oldestNew = null
        return maxOf(2, ChronoUnit.DAYS.between(dateOf(oldest), dateOf(nowMs / 1000)))
    }

    /** Makes the phone record, or stop, as it was last asked to. Called with [one] held. */
    private suspend fun settle(nowMs: Long = System.currentTimeMillis()) {
        val since = recorded()
        if (!_state.value.counting) {
            CollectJob.cancel(context)
            listen(false)
            // What is walked while it is off is nobody's business; what was walked before is.
            if (since != null) {
                if (recording.available()) fetch(nowMs)
                recordingFile.delete()
            }
            mark = null
            markFile.delete()
            return
        }
        if (recording.available()) {
            CollectJob.cancel(context)
            if (since == null) remember(nowMs, nowMs)
            return listen(false)
        }
        recordingFile.delete()
        listen(true)
        CollectJob.schedule(context, LOOK_MS)
    }

    private suspend fun tried(what: String, step: suspend () -> Unit): Boolean = try {
        withTimeout(ANSWER_MS) { step() }
        true
    } catch (e: TimeoutCancellationException) {
        host.log("step recording, $what: no answer")
        false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        host.log("step recording, $what: $e")
        false
    }

    private fun recorded() = runCatching { recordingFile.readText() }.getOrNull()?.split(',')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 2 }

    private fun remember(since: Long, read: Long) { runCatching { recordingFile.writeText("$since,$read") } }

    /** The steps the phone wrote down. The same ones read again change nothing. */
    private suspend fun fetch(nowMs: Long) {
        val (since, read) = recorded() ?: return
        val from = maxOf(since, minOf(read, nowMs) - READ_AGAIN_MS, nowMs - RECORDED_MS)
        if (from >= nowMs) return
        tried("read") {
            val new = HashMap<Long, Int>()
            for (s in recording.read(from, nowMs)) if (s.steps > 0) {
                val end = maxOf(s.toMs, s.fromMs + 1)
                StepMinutes.between(CounterMark(0, 0, s.fromMs), CounterMark(0, s.steps.toLong(), end), 0).forEach { (t, n) -> new.merge(t, n, Int::plus) }
            }
            keep(new)
            remember(since, nowMs)
        }
    }

    /** [minutes] with all steps known of them. The store keeps the higher number. */
    private fun keep(minutes: Map<Long, Int>) {
        if (minutes.isEmpty()) return
        val known = minutes.keys.map(::dateOf).distinct().flatMap(store::minutes).associate { it.time to it.steps }
        val new = minutes.filter { (t, n) -> n > (known[t] ?: 0) }
        if (new.isEmpty()) return
        val height = host.records.value.latestProfile()?.heightCm
        store.add(WatchContent(minutes = new.map { (t, n) -> WatchMinute(t, n, Walks.distanceM(n, height)) }))
        oldestNew = minOf(oldestNew ?: Long.MAX_VALUE, new.keys.min())
    }

    /** Looks at the counter itself, for as long as the app happens to run. */
    private fun listen(on: Boolean) {
        if (on == listening) return
        listening = on
        if (on) {
            synchronized(waiting) { waiting.clear() }
            mark = CounterMark.decode(runCatching { markFile.readText() }.getOrNull())
            manager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, LATEST_US)
        } else {
            manager?.unregisterListener(listener)
            markFile.delete()
        }
    }

    fun close() {
        manager?.unregisterListener(listener)
        scope.cancel()
    }

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val ago = (SystemClock.elapsedRealtimeNanos() - e.timestamp) / 1_000_000
            counted(e.values[0].toLong(), System.currentTimeMillis() - ago.coerceIn(0, 3_600_000))
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun counted(total: Long, atMs: Long) {
        synchronized(waiting) { waiting += CounterMark(boots(), total, atMs) }
        // They come in one by one, many at a time.
        if (storing?.isActive != true) storing = scope.launch { delay(TOGETHER_MS); store() }
    }

    private fun boots() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private suspend fun store() = one.withLock {
        val marks = synchronized(waiting) { waiting.toList().also { waiting.clear() } }
        if (marks.isEmpty() || !_state.value.counting) return@withLock
        val bootMs = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        add(marks, bootMs)
        showToday()
        logLater()
    }

    /** Into the minutes on disk. */
    private fun add(marks: List<CounterMark>, bootMs: Long) {
        val new = HashMap<Long, Int>()
        for (m in marks) {
            mark?.let { from -> StepMinutes.between(from, m, bootMs).forEach { (t, n) -> new.merge(t, n, Int::plus) } }
            mark = m
        }
        val known = new.keys.map(::dateOf).distinct().flatMap(store::minutes).associate { it.time to it.steps }
        keep(new.mapValues { (t, n) -> (known[t] ?: 0) + n })
        mark?.let { runCatching { markFile.writeText(it.encode()) } }
    }

    private fun showToday() = _state.update { s -> s.copy(stepsToday = store.minutes(LocalDate.now(zone())).sumOf { it.steps }) }

    private fun dateOf(seconds: Long) = java.time.Instant.ofEpochSecond(seconds).atZone(zone()).toLocalDate()

    /** The log does not need every step at once: all pages are worked out from it. */
    private suspend fun logLater() {
        val waits = logging
        // The one that is just running may set up the next.
        if (waits?.isActive == true && waits != currentCoroutineContext()[Job]) return
        logging = scope.launch { delay(if (visible) SEEN_EVERY_MS else EVERY_MS); collect() }
    }

    /** What a watch hands over later may belong to a day long past, and changes which steps were the phone's alone. */
    @OptIn(FlowPreview::class)
    private suspend fun followWatch() = host.records
        .map { all -> all.filter { it is SampleRecord && it.metric == Metric.STEPS && it.provenance.pluginId != PhonePlugin.ID }.mapNotNullTo(HashSet()) { (it as SampleRecord).id } }
        .distinctUntilChanged().drop(1).debounce(SETTLE_MS).collect { log(KEPT_BY_WATCHES) }

    /** Brings the activity log in step with the minutes of the last [days]. */
    suspend fun log(days: Long = 2, nowMs: Long = System.currentTimeMillis()) = one.withLock {
        try {
            val today = dateOf(nowMs / 1000)
            val from = today.minusDays(days)
            store.forgetMinutesBefore(today.minusDays(KEEP_DAYS))
            val bodies = BodyLog(host.records.value)
            // From the evening before, so that a walk over midnight is seen whole.
            val minutes = dates(from.minusDays(1), today).flatMap(store::minutes)
            if (minutes.isEmpty()) return@withLock
            val snapshot = store.snapshot(from, nowMs, "")
            val walks = Walks.find(minutes, nowMs / 1000, bodies::weightAt).filter { it.startEpochMs >= snapshot.fromEpochMs }
            imported.update(snapshot.copy(exercises = walks, sleeps = emptyList(), kinds = setOf(HealthKind.STEPS, HealthKind.DISTANCE, HealthKind.EXERCISE)), nowMs)
            dates(from, today).forEach { together(it, nowMs) }
            // One that is still going on, or has just ended, is looked for again.
            if (_state.value.counting && minutes.any { it.steps >= Walks.WALKING_PER_MINUTE && it.time + 60 + Walks.SETTLED_S > nowMs / 1000 }) logLater()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            host.log("steps not logged: $e")
        }
    }

    private fun dates(from: LocalDate, to: LocalDate) = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()

    private suspend fun together(day: LocalDate, nowMs: Long) {
        val start = day.atStartOfDay(zone()).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone()).toInstant().toEpochMilli() - 1
        val phone = store.minutes(day)
        val steps = if (phone.isEmpty()) emptyList() else host.recordings?.measured(Metric.STEPS, start, end).orEmpty()
        val worn = if (steps.isEmpty()) emptyList() else (steps + host.recordings?.measured(Metric.HEART_RATE, start, end).orEmpty()).map { it.timeEpochMs }.sorted()
        val value = StepsTogether.of(steps.sumOf { it.value }.toLong(), worn, phone)?.toDouble()
        val key = "${PREFIX}together-$day"
        val old = host.records.value.filterIsInstance<SampleRecord>().filter { it.provenance.pluginId == PhonePlugin.ID && it.id?.substringBefore('~') == key }
        if (old.singleOrNull()?.value == value) return
        old.forEach { host.retract(it.id!!) }
        if (value != null) host.emit(SampleRecord(provenance, Metric.STEPS_TOGETHER, start, value, "$key~${nowMs.toString(36)}"))
    }

    fun readings(fromMs: Long, toMs: Long): List<SeriesRecord> = store.readings(fromMs, toMs).map { (metric, points) -> SeriesRecord(provenance, metric, points) }

    /** Drops a walk, and keeps the phone from finding it again. */
    fun deleted(startMs: Long, endMs: Long) = imported.workoutDeleted(startMs, endMs)

    companion object {
        const val FOLDER = "phone"
        private const val PREFIX = "ph-"
        private const val KEEP_DAYS = 120L
        /** How far back a watch may still hand something over. */
        private const val KEPT_BY_WATCHES = 30L
        /** The phone may collect steps this long before it hands them over, which is what saves the battery. */
        private const val LATEST_US = 5 * 60 * 1_000_000
        private const val TOGETHER_MS = 1_000L
        private const val FLUSHED_MS = 2_000L
        private const val SEEN_EVERY_MS = 60_000L
        private const val EVERY_MS = 15 * 60_000L
        private const val SETTLE_MS = 5_000L

        // The phone's own recording. An app may look back a month, and steps are handed over late.
        private const val RECORDED_MS = 30 * 86_400_000L
        private const val READ_AGAIN_MS = 6 * 3_600_000L
        private const val ANSWER_MS = 20_000L
        /** Without it: the more often the counter is looked at, the better a walk is seen. The least Android allows. */
        private const val LOOK_MS = 15 * 60_000L
    }
}
