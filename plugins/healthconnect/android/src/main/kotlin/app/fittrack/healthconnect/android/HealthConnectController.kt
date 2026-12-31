package app.fittrack.healthconnect.android

import app.fittrack.shared.android.pluginScope
import app.fittrack.plugin.tr

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import app.fittrack.shared.android.OwnSteps
import app.fittrack.shared.health.HealthImport
import app.fittrack.shared.health.ImportedRecords
import app.fittrack.shared.health.ImportedRecords.Companion.FIRST_SYNC_DAYS
import app.fittrack.shared.health.TrackStore
import app.fittrack.plugin.DeviceRegistration
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.SensorPrecision
import app.fittrack.plugin.Record
import app.fittrack.shared.health.WorkoutTrack
import app.fittrack.plugin.WearableShown
import app.fittrack.plugin.RecordingSource
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class HcState(
    val availability: Availability = Availability.CHECKING,
    val granted: Set<String> = emptySet(),
    val syncing: Boolean = false,
    val lastSyncEpochMs: Long? = null,
    /** e.g. "12 new, 3 updated". */
    val lastResult: String? = null,
    val error: String? = null,
) {
    enum class Availability { CHECKING, AVAILABLE, NOT_INSTALLED, UPDATE_REQUIRED, UNSUPPORTED }

    val connected: Boolean get() = availability == Availability.AVAILABLE && granted.isNotEmpty()
    /** Everything KinAttic would like but can't read. */
    val missing: Set<String> get() = HealthConnectReader.ALL_PERMISSIONS - granted
    /** The part of [missing] the permission screen can grant. */
    val missingRequestable: Set<String> get() = HealthConnectReader.PERMISSIONS - granted
    /** Routes are switched on by hand in Health Connect. */
    val routesMissing: Boolean get() = HealthConnectReader.READ_EXERCISE_ROUTES in missing
}

/** The newest heart rate and blood oxygen the band synced, for the Band screen and live workouts. */
data class BandLive(val heartRate: Double?, val heartRateEpochMs: Long?, val oxygenPct: Double?, val oxygenEpochMs: Long?)

/**
 * Keeps the store in step with Health Connect: checks availability and permissions, then reads
 * the last days and applies a [HealthImport] plan. Syncs when the app opens (at most every
 * [MIN_INTERVAL_MS]) and when the person taps Sync.
 */
class HealthConnectController(
    private val context: Context,
    private val settings: PluginSettings,
    records: StateFlow<List<Record>>,
    emit: (Record) -> Unit,
    retract: (String) -> Unit,
    private val pluginId: String,
    pluginVersion: String,
    private val log: (String) -> Unit,
    /** Where workouts say what they want measured and get it. */
    private val sensors: DeviceRegistration? = null,
) : RecordingSource {
    private val scope = pluginScope(HealthConnectPlugin.ID, Dispatchers.IO)
    private val imported = ImportedRecords(HealthImport(pluginId, pluginVersion), settings, records, emit, retract, forget = { tracks.delete(it) })
    private val zone get() = ZoneId.systemDefault()
    /** One sync at a time. */
    private val syncing = Mutex()

    private val _state = MutableStateFlow(HcState(lastSyncEpochMs = settings.getString(KEY_LAST_SYNC)?.toLongOrNull()))
    val state: StateFlow<HcState> = _state.asStateFlow()

    /** The person has the plugin turned on. */
    private val enabled = MutableStateFlow(false)
    /** Gadgetbridge is there to fetch the band's data during a workout. */
    private val canAsk = MutableStateFlow(false)

    override val connected: Boolean get() = _state.value.connected

    /**
     * Apps are given by their package: by the name of the app on this phone, or a name known here when Android
     * does not tell it. Names given out are kept, as [knows] has to recognise them in saved workouts.
     */
    override fun nameOf(source: String): String? {
        if ('.' !in source) return null
        val name = APPS.firstOrNull { (part, _) -> part in source }?.second
            ?: runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(source, 0)).toString() } }.getOrNull()
            ?: "Health Connect"
        synchronized(this) { if (APPS.none { it.second == name } && name !in names()) settings.putString(KEY_NAMES, (names() + name).joinToString("\n")) }
        return name
    }

    private fun names() = settings.getString(KEY_NAMES).orEmpty().lines().filter { it.isNotBlank() }

    /** Whether a workout got the heart rate it saved under [deviceName] from here. */
    fun knows(deviceName: String): Boolean = (APPS.map { it.second } + "Health Connect").any { it in deviceName } || names().any { deviceName == it || "($it)" in deviceName }

    override fun requestSync() = requestBandSync()

    override suspend fun recorded(metric: Metric, fromMs: Long, toMs: Long) = when (metric) {
        Metric.HEART_RATE -> heartRate(fromMs, toMs)?.groupBy({ it.third }, { SeriesRecord.Point(it.first, it.second) })
        else -> emptyMap()
    }

    override fun recordingOf(session: SessionRecord) = track(session)?.toRecording(session.provenance.device.orEmpty())

    /** Route and heart rate of a workout copied from Health Connect, as they are saved. */
    fun track(session: SessionRecord): WorkoutTrack? =
        if (session.provenance.pluginId != pluginId) null else HealthImport.exerciseId(session.id)?.let(tracks::load)

    /** Pass to rememberLauncherForActivityResult; launch with [HealthConnectReader.PERMISSIONS]. */
    val permissionContract: ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    private fun client(): HealthConnectClient? =
        if (availability() == HcState.Availability.AVAILABLE) HealthConnectClient.getOrCreate(context) else null

    private fun availability(): HcState.Availability = when (HealthConnectClient.getSdkStatus(context, PROVIDER)) {
        HealthConnectClient.SDK_AVAILABLE -> HcState.Availability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
            if (isProviderInstalled()) HcState.Availability.UPDATE_REQUIRED else HcState.Availability.NOT_INSTALLED
        else -> HcState.Availability.UNSUPPORTED
    }

    private fun isProviderInstalled() = runCatching { context.packageManager.getPackageInfo(PROVIDER, 0) }.isSuccess

    /** Re-checks availability and permissions, then syncs if it's been a while. Call when the app comes to the front. */
    fun onForeground() {
        scope.launch {
            refresh()
            val last = _state.value.lastSyncEpochMs ?: 0
            if (_state.value.connected && System.currentTimeMillis() - last > MIN_INTERVAL_MS) sync()
            if (_state.value.connected) readBandLive()
        }
    }

    /**
     * Heart rate the band synced to Health Connect for a time span (e.g. an outdoor ride), as
     * (time, bpm, source app). Null when Health Connect is not connected or heart rate is not allowed.
     */
    suspend fun heartRate(fromMs: Long, toMs: Long): List<Triple<Long, Double, String>>? {
        refresh()
        val client = client() ?: return null
        if (HealthConnectReader.kindPermission(app.fittrack.shared.health.HealthKind.HEART_RATE) !in _state.value.granted) return null
        return runCatching {
            HealthConnectReader(client, context.packageName, zone).heartRateSamples(java.time.Instant.ofEpochMilli(fromMs), java.time.Instant.ofEpochMilli(toMs))
        }.onFailure { log("heart rate read: ${it.message}") }.getOrNull()
    }

    /** Route and heart rate files of band workouts. */
    val tracks = TrackStore(HealthConnectPlugin.files(context).folder("healthconnect/tracks"))

    /** Health Connect's own "allow this route" screen; launch with the workout's Health Connect id. */
    val routeContract = androidx.health.connect.client.contracts.ExerciseRouteRequestContract()

    /** The person allowed (or refused, null) the route of one workout: save it and refresh the workout. */
    fun onRouteResult(hcId: String, route: androidx.health.connect.client.records.ExerciseRoute?) {
        if (route == null || route.route.size < 2) return
        scope.launch {
            tracks.saveRoute(hcId, route.trackPoints())
            refresh()
            if (_state.value.connected) sync()
        }
    }

    /** After the permission screen: refresh and pull everything in. */
    fun onPermissionsResult() {
        scope.launch { refresh(); if (_state.value.connected) sync() }
    }

    /** Drops the band's copy of a workout the user deleted, and keeps it from coming back. */
    override fun workoutDeleted(startEpochMs: Long, endEpochMs: Long) = imported.workoutDeleted(startEpochMs, endEpochMs)

    /** Routes and heart rates are only shown with their workout. */
    fun dropUnused(records: List<Record>) = tracks.keepOnly(imported.workoutIds(records))

    /** Attaches a band workout to a KinAttic one, see [ImportedRecords.link]. */
    fun linkWorkout(recordId: String, target: String?) = imported.link(recordId, target)

    /** Sync button: ask Gadgetbridge for the band's newest data, read what is there now, and read again once it lands. */
    fun syncNow() {
        val asked = requestBandSync()
        scope.launch {
            refresh(); if (_state.value.connected) { sync(); readBandLive() }
            if (asked) {
                kotlinx.coroutines.delay(25_000)
                refresh(); if (_state.value.connected) { sync(); readBandLive() }
            }
        }
    }

    private suspend fun refresh() {
        val availability = availability()
        val granted = if (availability == HcState.Availability.AVAILABLE) {
            runCatching { HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions() }
                .getOrElse { log("permissions: ${it.message}"); emptySet() }
        } else emptySet()
        _state.update { it.copy(availability = availability, granted = granted intersect HealthConnectReader.ALL_PERMISSIONS) }
    }

    private suspend fun sync() {
        if (!enabled.value || !syncing.tryLock()) return
        try { readAndStore(client() ?: return) } finally { syncing.unlock() }
    }

    private suspend fun readAndStore(client: HealthConnectClient) {
        _state.update { it.copy(syncing = true, error = null) }
        try {
            val now = Instant.now()
            val today = LocalDate.ofInstant(now, zone)
            val last = _state.value.lastSyncEpochMs
            // First time: the last 30 days (Health Connect's limit without the history permission).
            // After that: from 3 days before the last sync, so late band syncs and edits are caught.
            val fromDay = if (last == null) today.minusDays(FIRST_SYNC_DAYS - 1L)
            else maxOf(LocalDate.ofInstant(Instant.ofEpochMilli(last), zone).minusDays(3), today.minusDays(FIRST_SYNC_DAYS - 1L))
            val snapshot = HealthConnectReader(client, context.packageName, zone, tracks) { OwnSteps.origin(context) }.read(fromDay, now, _state.value.granted)
            // Disconnected while it was reading.
            if (!enabled.value) { _state.update { it.copy(syncing = false) }; return }
            val result = imported.update(snapshot, now.toEpochMilli())
            log(tr("sync from {0}: {1}", fromDay, result))
            settings.putString(KEY_LAST_SYNC, now.toEpochMilli().toString())
            _state.update { it.copy(syncing = false, lastSyncEpochMs = now.toEpochMilli(), lastResult = result) }
        } catch (e: Exception) {
            log(tr("sync failed: {0}", e))
            val msg = when (e) {
                is SecurityException -> tr("Health Connect refused access. Check KinAttic's permissions in Health Connect.")
                else -> e.message ?: e.javaClass.simpleName
            }
            _state.update { it.copy(syncing = false, error = msg) }
        }
    }

    /**
     * Where routes ("Allow all") and anything the permission prompt no longer offers (after two
     * refusals) are switched on. Health Connect's per-app page (MANAGE_HEALTH_PERMISSIONS) is
     * reserved for system apps and throws a SecurityException for us (crashed 0.1.192 on a Galaxy
     * Z Flip 6), so this is Health Connect's home, from where the person opens App permissions › KinAttic.
     */
    fun managePermissionsIntent(): Intent = settingsIntent()

    /** Screens to try in order when one won't open: Health Connect home, its legacy settings, KinAttic's app info. */
    fun settingsFallbacks(): List<Intent> = listOf(
        settingsIntent(),
        Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS),
        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)),
    )

    // ---- Gadgetbridge: ask it to sync the band, so new data reaches Health Connect sooner ----

    private val _bandLive = MutableStateFlow<BandLive?>(null)
    val bandLive: StateFlow<BandLive?> = _bandLive.asStateFlow()

    /** The day's data as its card on Home shows it. */
    val shown: StateFlow<WearableShown> = combine(_state, _bandLive, ::shown).stateIn(scope, SharingStarted.Eagerly, shown(_state.value, null))

    private fun shown(s: HcState, live: BandLive?) = WearableShown(tr("Via Health Connect"), s.connected, live?.heartRate)

    /**
     * Off, nothing is read from Health Connect and Gadgetbridge is not asked for anything. Also looks whether
     * Gadgetbridge has come or gone, so call it whenever the app comes to the front.
     */
    fun setEnabled(on: Boolean) {
        enabled.value = on
        canAsk.value = gadgetbridgeInstalled
        if (!on) _bandLive.value = null
    }

    private var workoutJob: Job? = null
    private var lastGivenHr = 0L
    private var finishReceiver: android.content.BroadcastReceiver? = null

    init {
        sensors?.let { r ->
            scope.launch {
                combine(enabled, _state.map { it.connected }, canAsk) { on, connected, ask -> on && connected && ask }.distinctUntilChanged()
                    .collect { r.offers(if (it) setOf(Metric.HEART_RATE) else emptySet(), SensorPrecision.LATE) }
            }
            scope.launch {
                r.wanted.map { Metric.HEART_RATE in it }.distinctUntilChanged().collect { on ->
                    r.show(if (on) listOf(SensorDevice(BAND, tr("Band (Gadgetbridge)"), setOf(SensorKind.HEART_RATE), connected = true, precision = SensorPrecision.LATE, freshMs = LATE_FRESH_MS)) else emptyList())
                    setWorkoutActive(on)
                }
            }
        }
    }

    /** Gadgetbridge (or its nightly build), or null when neither is installed. */
    private fun gadgetbridgePackage(): String? =
        GADGETBRIDGE_PACKAGES.firstOrNull { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess }

    /**
     * Asks Gadgetbridge to fetch new data from the band. It only acts when "Allow activity sync
     * trigger" is on in Gadgetbridge (Settings › Developer options › Intent API), and skips the
     * request while the band is still busy with the last one. Returns false without Gadgetbridge.
     */
    fun requestBandSync(): Boolean {
        if (!enabled.value) return false
        val pkg = gadgetbridgePackage() ?: return false
        listenForBandSyncs()
        runCatching { context.sendBroadcast(Intent(GB_ACTIVITY_SYNC).setPackage(pkg)) }
            .onFailure { log("gadgetbridge sync request: ${it.message}") }
        return true
    }

    /** Gadgetbridge announces finished syncs when "Broadcast activity sync" is on: read right away then. */
    private fun listenForBandSyncs() {
        if (finishReceiver != null) return
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                scope.launch {
                    // Gadgetbridge writes to Health Connect just after it announces the end.
                    kotlinx.coroutines.delay(4_000)
                    if (workoutJob?.isActive == true) readBandLive() else { refresh(); if (_state.value.connected) sync() }
                }
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(context, r, android.content.IntentFilter(GB_ACTIVITY_SYNC_FINISH), androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        finishReceiver = r
    }

    /**
     * While a workout wants a heart rate and no better device has one: every [WORKOUT_SYNC_MS] ask
     * Gadgetbridge to sync and read the band's newest heart rate and blood oxygen from Health Connect.
     * When it ends, one more full sync brings in the band's own record of the workout.
     */
    private fun setWorkoutActive(active: Boolean) {
        if (active == (workoutJob?.isActive == true)) return
        workoutJob?.cancel()
        workoutJob = null
        if (!active) {
            scope.launch {
                requestBandSync()
                kotlinx.coroutines.delay(30_000)
                refresh(); if (_state.value.connected) sync()
            }
            return
        }
        lastGivenHr = System.currentTimeMillis()
        workoutJob = scope.launch {
            while (true) {
                requestBandSync()
                kotlinx.coroutines.delay(WORKOUT_SYNC_MS / 2)
                readBandLive()
                kotlinx.coroutines.delay(WORKOUT_SYNC_MS / 2)
            }
        }
    }

    /**
     * Newest heart rate and blood oxygen of the last day, for the Band screen and Home. Only heart
     * rate from the last 15 minutes goes to live workouts.
     */
    private suspend fun readBandLive() {
        if (!enabled.value) return
        val client = client() ?: return
        val granted = _state.value.granted
        val now = Instant.now()
        val reader = HealthConnectReader(client, context.packageName, zone)
        val hr = if (HealthConnectReader.kindPermission(app.fittrack.shared.health.HealthKind.HEART_RATE) in granted)
            runCatching { reader.heartRateSamples(now.minusSeconds(LATEST_SPAN_S), now) }.onFailure { log("latest heart rate: ${it.message}") }.getOrNull().orEmpty().lastOrNull() else null
        val spo2 = if (HealthConnectReader.kindPermission(app.fittrack.shared.health.HealthKind.OXYGEN) in granted)
            runCatching { reader.latestOxygen(now.minusSeconds(LATEST_SPAN_S), now) }.getOrNull() else null
        if (!enabled.value) return
        _bandLive.value = BandLive(hr?.second, hr?.first, spo2?.second, spo2?.first)
        if (hr != null && hr.first > lastGivenHr && hr.first > now.toEpochMilli() - LIVE_SPAN_MS) {
            lastGivenHr = hr.first
            sensors?.give(BAND, Metric.HEART_RATE, hr.second)
        }
    }

    /** Opens Health Connect's own settings (data sources, app permissions). */
    fun settingsIntent(): Intent =
        if (Build.VERSION.SDK_INT >= 34) Intent("android.health.connect.action.HEALTH_HOME_SETTINGS")
        else Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)

    /** Play Store page to install or update Health Connect on Android 13 and older. */
    fun installIntent(): Intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PROVIDER&url=healthconnect%3A%2F%2Fonboarding"))
        .setPackage("com.android.vending")

    val gadgetbridgeInstalled: Boolean get() = gadgetbridgePackage() != null

    fun close() { /* scope lives as long as the app process */ }

    companion object {
        const val PROVIDER = "com.google.android.apps.healthdata"
        const val GADGETBRIDGE = "nodomain.freeyourgadget.gadgetbridge"
        val GADGETBRIDGE_PACKAGES = listOf(GADGETBRIDGE, "nodomain.freeyourgadget.gadgetbridge.nightly")
        /** Gadgetbridge Intent API (Settings › Developer options › Intent API). */
        const val GB_ACTIVITY_SYNC = "nodomain.freeyourgadget.gadgetbridge.command.ACTIVITY_SYNC"
        const val GB_ACTIVITY_SYNC_FINISH = "nodomain.freeyourgadget.gadgetbridge.action.ACTIVITY_SYNC_FINISH"
        /** The one device this plugin adds to the shared sensors. */
        private const val BAND = "gadgetbridge"
        /** How long a late value stays on screen: the band syncs every 30 seconds at best. */
        private const val LATE_FRESH_MS = 3 * 60_000L
        /** Apps that pass on what a band measured, by a part of their package. */
        private val APPS = listOf(
            "gadgetbridge" to "Gadgetbridge", "huawei" to "Huawei Health", "samsung" to "Samsung Health", "fitbit" to "Fitbit",
            "garmin" to "Garmin Connect", "xiaomi" to "Zepp / Mi Fitness", "mi.health" to "Zepp / Mi Fitness", "zepp" to "Zepp / Mi Fitness",
        )
        private const val KEY_NAMES = "names"
        const val WORKOUT_SYNC_MS = 30_000L
        /** How far back "latest from the band" looks. */
        const val LATEST_SPAN_S = 24 * 3600L
        /** Heart rate older than this is not handed to a live workout. */
        const val LIVE_SPAN_MS = 15 * 60_000L
        const val KEY_LAST_SYNC = "lastSync"
        const val MIN_INTERVAL_MS = 15 * 60_000L
    }
}
