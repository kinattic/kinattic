package app.fittrack.app.plugins

import android.content.Context
import app.fittrack.shared.GpsFix
import app.fittrack.shared.android.GpsSource
import android.os.Build
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.DeviceRegistration
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.SensorPrecision
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.WorkoutControl
import app.fittrack.plugin.WorkoutNow
import app.fittrack.pluginkit.WorkoutShown
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.CodeException
import app.fittrack.pluginkit.ConnectedDevice
import app.fittrack.pluginkit.DeviceAction
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.PhoneNotification
import app.fittrack.pluginkit.numbers
import app.fittrack.plugin.WearableShown
import app.fittrack.plugin.RecordingSource
import app.fittrack.shared.android.BlePermissions
import app.fittrack.shared.android.BleScanner
import app.fittrack.shared.android.DeviceLink
import app.fittrack.shared.android.KeptLink
import app.fittrack.shared.android.SerialClient
import app.fittrack.shared.android.SerialLink
import app.fittrack.shared.android.LinkStatus
import app.fittrack.shared.android.ScannedDevice
import app.fittrack.shared.fit.FitReadings
import app.fittrack.shared.health.HealthImport
import app.fittrack.shared.health.HealthSnapshot
import app.fittrack.shared.health.ImportedRecords
import app.fittrack.shared.health.WatchContent
import app.fittrack.shared.health.WatchStore
import app.fittrack.shared.health.WorkoutTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

data class PairedWatch(val address: String, val name: String)

/** A device to pair with. [held]: connected to this phone already, by another app. */
data class NearbyWatch(val device: ScannedDevice, val name: String, val held: Boolean)

data class WatchState(
    val paired: PairedWatch? = null,
    val link: Link = Link.OFF,
    val batteryPct: Int? = null,
    val software: String? = null,
    /** Live, gone when it stops reporting. */
    val heartRate: Int? = null,
    /** The newest saved values: when (ms) and how much. */
    val latest: Map<Metric, Pair<Long, Double>> = emptyMap(),
    val syncing: Boolean = false,
    /** 0 to 1 while a long sync runs. */
    val progress: Float? = null,
    val lastSyncEpochMs: Long? = null,
    val lastResult: String? = null,
    val error: String? = null,
    /** It said no: nothing is tried again until the person asks. */
    val refused: Boolean = false,
    /** Something the plugin's code asks the person, such as the code on the watch. */
    val question: String? = null,
    /** The watch's own app (api 16): the version it has, how far sending it is (0 to 1), or why that failed. */
    val appVersion: Int? = null,
    val appPart: Float? = null,
    val appError: String? = null,
) {
    enum class Link { OFF, CONNECTING, CONNECTED }
}

/**
 * What a band or watch that shows the phone's notifications is told. [chosen]: the packages of the apps whose
 * notifications it shows, empty for all. [apps]: the apps that sent one since, as package and name, to choose from.
 */
data class NotifySettings(val on: Boolean = false, val chosen: Set<String> = emptySet(), val apps: List<Pair<String, String>> = emptyList())

/**
 * Keeps the band or watch of an installed plugin connected while the app is open or a workout runs, copies what it
 * saved into the activity log, and passes its live values on. How to talk to it is up to the plugin's code. Most
 * watches speak to one phone app at a time, so the link is let go when nobody needs it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Watch(
    private val context: Context,
    @Volatile var device: DevicePlugin,
    private val settings: PluginSettings,
    private val records: StateFlow<List<Record>>,
    emit: (Record) -> Unit,
    retract: (String) -> Unit,
    log: (String) -> Unit,
    /** Where workouts say what they want measured and get it. */
    private val sensors: DeviceRegistration? = null,
) : RecordingSource {
    /** How long a search listens before it gives its answer. Tests shorten it. */
    var searchMs = 30_000L

    val id: String = device.provenanceId

    /** Everything about the link happens here, one step at a time. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val zone get() = ZoneId.systemDefault()
    private val store = WatchStore(WatchFolders.of(context.filesDir, id))
    private val imported = ImportedRecords(HealthImport(id, device.pack.version.toString(), WatchFolders.recordPrefix(id), device.label), settings, records, emit, retract, forget = store::forgetWorkout)

    private val _state = MutableStateFlow(
        WatchState(
            paired = settings.getString(KEY_PAIRED)?.split('|', limit = 2)?.takeIf { it.size == 2 }?.let { PairedWatch(it[0], it[1]) },
            lastSyncEpochMs = settings.getString(KEY_LAST_SYNC)?.toLongOrNull(),
            appVersion = settings.getString(KEY_APP)?.toIntOrNull(),
        ),
    )
    val state: StateFlow<WatchState> = _state.asStateFlow()

    private val _found = MutableStateFlow<List<NearbyWatch>>(emptyList())
    val found: StateFlow<List<NearbyWatch>> = _found.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    private val _searchNote = MutableStateFlow<String?>(null)
    /** Why the last search came back with nothing. */
    val searchNote: StateFlow<String?> = _searchNote.asStateFlow()

    private val _journal = MutableStateFlow<List<String>>(emptyList())
    /** What was said between phone and watch lately, for finding out why something doesn't work. */
    val journal: StateFlow<List<String>> = _journal.asStateFlow()

    private val log: (String) -> Unit = { line ->
        log(line)
        _journal.update { (it + "${LocalTime.now().truncatedTo(ChronoUnit.SECONDS)} $line").takeLast(JOURNAL_LINES) }
    }

    private val enabled = MutableStateFlow(true)
    private var visible = false
    private var screenOpen = false
    /** What workouts want from it right now. */
    private var wanted = emptySet<Metric>()
    private val workout get() = wanted.isNotEmpty()
    private var linger: Job? = null
    private var scan: Job? = null

    /** Changes to the link, one after the other. */
    private val lock = Mutex()
    private var link: KeptLink? = null
    private var linkJob: Job? = null
    private var talk: Job? = null
    private var conversation: DeviceConversation? = null

    /** What has been copied completely, by the names the plugin's code gave it. */
    private val copied: MutableSet<String> by lazy {
        // A workout whose route was misread is copied again (named "<kind>/<start>" by the plugins).
        val misread = store.misreadRoutes()
        val kept = store.copied().filterNot { key -> misread.any { key.endsWith("/$it") } }
        if (misread.isNotEmpty()) store.saveCopied(kept)
        ConcurrentHashMap.newKeySet<String>().apply { addAll(kept) }
    }
    /** Sync right after connecting, however recent the last one is. */
    private var syncWanted = false
    private var newsJob: Job? = null
    private var quiet: Job? = null
    /** The time (ms) of the oldest thing saved since the last import, so that an old file that came late is not left out. */
    private var oldest: Long? = settings.getString(KEY_OLDEST)?.toLongOrNull()
    @Volatile private var lastLiveMs = 0L
    private val liveMs = (device.spec.code?.freshSeconds ?: LIVE_FRESH_S) * 1_000L

    private val _notify = MutableStateFlow(readNotify())
    /** Whether it shows the phone's notifications, and of which apps. Only for a plugin that can ([DevicePlugin.notifications]). */
    val notify: StateFlow<NotifySettings> = _notify.asStateFlow()
    /** Notifications that came while it was not connected, shown once it is. Only recent ones. */
    private val waiting = ArrayList<Pair<Long, PhoneNotification>>()
    /** Notifications it was given, to tell it when they are gone. */
    private val given = LinkedHashSet<Int>()

    /** As its card on Home shows it. */
    val shown: StateFlow<WearableShown> = _state.map(::shown).stateIn(scope, SharingStarted.Eagerly, shown(_state.value))

    private fun shown(s: WatchState) = WearableShown(s.paired?.name ?: device.label, s.paired != null, (s.heartRate?.toDouble() ?: s.latest[Metric.HEART_RATE]?.second))

    /** The workout on the phone, for a watch that follows workouts ([DevicePlugin.workouts]). */
    private var phoneWorkout: WorkoutNow? = null
    private val following get() = device.workouts && phoneWorkout != null

    init {
        scope.launch { showLatest() }
        scope.launch { PhoneNotifications.listening.collect { act { refresh() } } }
        scope.launch { PhoneNotifications.events.collect { e -> act { heard(e) } } }
        sensors?.let { r ->
            scope.launch { r.wanted.collect(::setWanted) }
            scope.launch { r.workout.collect { w -> act { followed(w) } } }
            scope.launch {
                combine(_state.map { it.paired to (it.link == WatchState.Link.CONNECTED) }.distinctUntilChanged(), enabled, r.wanted) { (watch, up), on, wanted -> Triple(watch.takeIf { on }, up, wanted) }
                    .collect { (watch, up, wanted) -> announce(r, watch, up, wanted) }
            }
        }
    }

    /** Among the shared sensors: live while it is connected, and next to that the minutes it saved. */
    private fun announce(r: DeviceRegistration, watch: PairedWatch?, up: Boolean, wanted: Set<Metric>) {
        val gives = device.gives
        r.offers(if (watch == null) emptySet() else gives, device.precision)
        r.show(if (watch == null) emptyList() else buildList {
            if (up && wanted.isNotEmpty()) add(SensorDevice(watch.address, watch.name, SensorKind.of(wanted intersect gives), connected = true, precision = device.precision, freshMs = liveMs))
            if (Metric.HEART_RATE in wanted) add(SensorDevice(savedAddress(watch), tr("{0} (saved values)", watch.name), setOf(SensorKind.HEART_RATE), connected = true, precision = SensorPrecision.LATE, freshMs = LATE_MS))
        })
    }

    private fun savedAddress(watch: PairedWatch) = watch.address + "/saved"

    private fun act(block: suspend () -> Unit) { scope.launch { lock.withLock { block() } } }

    // ---- when to be connected ----

    fun onHostState(enabled: Boolean, visible: Boolean) = act {
        this.enabled.value = enabled
        this.visible = visible
        refresh()
    }

    private fun setWanted(metrics: Set<Metric>) = act {
        val before = workout
        wanted = metrics
        refresh()
        // The watch closes its own recording a moment after we do.
        if (before && !workout) scope.launch { delay(AFTER_WORKOUT_MS); startSync() }
    }

    /** Its page is on screen: show every beat. */
    fun setScreenOpen(open: Boolean) = act { screenOpen = open; refresh() }

    /** Also call this once Bluetooth has been allowed, and to try again after a refusal. */
    fun retry() = act {
        _state.update { it.copy(refused = false, error = null) }
        stopLink()
        refresh()
    }

    /** The file was replaced by another version, which may talk differently. */
    fun update(newer: DevicePlugin) = act {
        if (newer.pack == device.pack) return@act
        stopLink()
        device = newer
        _state.update { it.copy(refused = false, error = null) }
        refresh()
    }

    /** It shows the phone's notifications now, so it stays connected also while the app is closed. */
    private val notifying get() = device.notifications && _notify.value.on && PhoneNotifications.listening.value

    private fun wantedNow(): Set<Metric> = (if (screenOpen && visible) wanted + Metric.HEART_RATE else wanted) intersect device.gives

    private suspend fun refresh() {
        linger?.cancel()
        linger = null
        val paired = _state.value.paired
        val possible = enabled.value && paired != null && !_state.value.refused && BlePermissions.hasBluetooth(context)
        if (link != null && !possible) stopLink()
        conversation?.wanted(wantedNow())
        if (!possible) return
        if (visible || workout || notifying || following) { if (link == null) startLink(paired!!) }
        // Switching to another app for a moment should not cost the connection.
        else if (link != null) linger = scope.launch { delay(LINGER_MS); withTimeoutOrNull(MAX_SYNC_MS) { _state.first { !it.syncing } }; lock.withLock { stopLink() } }
    }

    /** For good: the plugin is off or gone. What was saved stays. */
    fun close() {
        stopScan()
        gpsOff?.cancel()
        if (gpsUntil > 0) gps.stop()
        scope.launch {
            lock.withLock { stopLink() }
            sensors?.run { offers(emptySet()); show(emptyList()) }
            scope.cancel()
        }
    }

    // ---- pairing ----

    /** Looks for devices for half a minute: those that advertise, and those the phone already holds, which stay silent. */
    fun startScan() {
        if (scan?.isActive == true) return
        _found.value = emptyList()
        _searchNote.value = null
        _searching.value = true
        scan = scope.launch {
            val heard = ConcurrentHashMap.newKeySet<String>()
            try {
                val scanner = BleScanner(context)
                val held = scanner.known().filterKeys { d -> device.findNames.any { d.name.startsWith(it, ignoreCase = true) } }
                log("search: ${held.size} known to the phone " + held.map { (d, on) -> "${d.name}${if (on) " (connected)" else ""}" })
                _found.value = held.map { (d, on) -> NearbyWatch(d, displayName(d), on) }
                withTimeoutOrNull(searchMs) {
                    // Other people's devices are only counted.
                    // A watch on classic Bluetooth is found by the phone's own search, not by what it advertises.
                    val nearby = if (device.classic != null) SerialClient.discover(context, device.findNames).onEach { l -> l.forEach { heard.add(it.address) } }
                        else scanner.scanServices(device.findServices, device.findNames, device.findMaker) { heard.add(it.device.address) }
                    nearby.collect { list ->
                        list.filter { d -> _found.value.none { it.device.address == d.address } }.forEach { log("search: found ${displayName(it)} at ${it.rssi} dBm") }
                        // What advertises is free, whatever the phone thinks.
                        _found.value = list.map { NearbyWatch(it, displayName(it), false) } + _found.value.filter { f -> list.none { it.address == f.device.address } }
                    }
                }
                _searchNote.value = when {
                    _found.value.isNotEmpty() -> null
                    heard.isEmpty() -> tr("The phone received no Bluetooth signals at all. Turn Bluetooth off and on, and check that KinAttic may use Nearby devices (Android settings › Apps › KinAttic › Permissions).")
                    else -> tr("Nothing found. A watch or band stays hidden while another app or another phone holds it: disconnect or remove it there, wake its screen and search again.")
                }
                log("search: over, ${heard.size} devices heard, ${_found.value.size} found")
            } catch (e: Exception) {
                if (e is CancellationException) { log("search: stopped, ${heard.size} devices heard"); throw e }
                log("search: ${e.message}")
                _searchNote.value = e.message
            } finally {
                _searching.value = false
            }
        }
    }

    fun stopScan() { scan?.cancel(); scan = null }

    fun pair(d: ScannedDevice) {
        stopScan()
        act {
            stopLink()
            val name = displayName(d)
            startOver()
            settings.putString(KEY_PAIRED, "${d.address}|$name")
            settings.putString(KEY_SINCE, System.currentTimeMillis().toString())
            _state.value = WatchState(paired = PairedWatch(d.address, name))
            refresh()
        }
    }

    /** Lets go of it. What it recorded stays in the log. */
    fun forget() = act {
        stopLink()
        startOver()
        _state.value = WatchState()
        refresh()
    }

    /** Nothing of what is known about one device holds for the next. */
    private suspend fun startOver() {
        listOf(KEY_PAIRED, KEY_LAST_SYNC, KEY_SINCE, KEY_MEMORY, KEY_LET_IN, KEY_OLDEST).forEach { settings.putString(it, null) }
        oldest = null
        copied.clear()
        withContext(Dispatchers.IO) { store.saveCopied(emptyList()) }
    }

    /** Can be heard before its name is: then the plugin's own stands in for it. */
    private fun displayName(d: ScannedDevice): String {
        if (d.name == d.address) return device.label
        // The end of "HUAWEI Band 4 Pro-A1B" only tells two of them apart.
        val name = d.name.replace(SERIAL, "").trim().replace('|', ' ')
        // Written the way the plugin writes the maker.
        val maker = device.label.substringBefore(' ')
        return if (name.startsWith("$maker ", ignoreCase = true)) maker + name.drop(maker.length) else name
    }

    // ---- the link ----

    private fun startLink(paired: PairedWatch) {
        _state.update { it.copy(link = WatchState.Link.CONNECTING) }
        val classic = device.classic
        val l = if (classic != null) SerialLink(
            context, paired.address, paired.name, classic, scope, log,
            setUp = { port -> converse(paired, SerialRadio(port), { true }, SERIAL_PACKET, port::disconnect) },
            onData = { conversation?.notified(classic, it) },
            onConnected = ::connected,
            onDisconnected = ::disconnected,
        ) else DeviceLink(
            context, paired.address, paired.name, emptySet(), scope, log,
            setUp = { gatt ->
                device.spec.code?.mtu?.let { gatt.requestMtu(it) }
                converse(paired, GattRadio(gatt), { n -> device.characteristics.getValue(n).let { (s, c) -> gatt.has(s, c) } }, gatt.maxWrite, gatt::disconnect)
            },
            onNotification = { conversation?.notified(it.characteristic, it.value) },
            onConnected = ::connected,
            onDisconnected = ::disconnected,
        )
        link = l
        linkJob = scope.launch {
            l.status.collect { s ->
                if (s.state != LinkStatus.State.CONNECTED) _state.update { it.copy(link = WatchState.Link.CONNECTING, error = s.error?.takeIf { _ -> !it.refused } ?: it.error) }
            }
        }
        l.start()
    }

    private suspend fun stopLink() {
        // Otherwise it goes on measuring without pause.
        conversation?.sayGoodbye()
        disconnected()
        linkJob?.cancel()
        linkJob = null
        link?.stop()
        link = null
        _state.update { it.copy(link = WatchState.Link.OFF) }
    }

    /** Starts the plugin's code on a new connection and waits until the watch has let us in. */
    private suspend fun converse(paired: PairedWatch, radio: DeviceRadio, has: (String) -> Boolean, packetSize: Int, drop: () -> Unit) {
        disconnected()
        val plugin = device
        try {
            val memory = DeviceMemory.decode(settings.getString(KEY_MEMORY))
            val session = try {
                plugin.session(memory, has, Phone(paired.address, packetSize), log)
            } catch (e: CodeException) { throw DeviceRefused(tr("The plugin's code has an error: {0}", e.message)) }
            val c = DeviceConversation(plugin, radio, session, paired = settings.getString(KEY_LET_IN) != null, object : DeviceConversation.Listener {
                override fun reading(value: Double) = Unit
                override fun sensor(metric: Metric, value: Double) = measured(paired, metric, value)
                override fun press(control: WorkoutControl) = Unit
                override fun question(text: String?) = _state.update { it.copy(question = text) }
                override fun paired() = settings.putString(KEY_LET_IN, "1")
                override fun remember() = settings.putString(KEY_MEMORY, DeviceMemory.encode(memory))
                override suspend fun watch(action: DeviceAction) = said(action)
            })
            conversation = c
            c.wanted(wantedNow())
            talk = scope.launch {
                try { c.run() } catch (e: CancellationException) { throw e } catch (e: DeviceRefused) { refuse(e) } catch (e: Exception) {
                    log("connection given up: ${e.message}")
                    drop() // the link connects again
                }
            }
            withTimeout(READY_MS) { c.awaitReady() }
        } catch (e: DeviceRefused) {
            refuse(e)
            throw e
        }
    }

    /** Asking again and again would only make it buzz. */
    private fun refuse(why: DeviceRefused) {
        if (_state.value.refused) return
        log("refused: ${why.message}")
        _state.update { it.copy(refused = true, error = why.message) }
        // Not from inside the link's own coroutine, which this ends.
        act { if (_state.value.refused) stopLink() }
    }

    private inner class Phone(override val address: String, override val packetSize: Int) : ConnectedDevice {
        override val phoneMaker: String = Build.MANUFACTURER.orEmpty()
        override val phoneModel: String = Build.MODEL.orEmpty()
        override val zone: ZoneId get() = this@Watch.zone
        override val person: ConnectedDevice.Person? get() {
            val all = records.value
            val p = all.filterIsInstance<ProfileRecord>().maxByOrNull { it.timeEpochMs } ?: return null
            val kg = all.filterIsInstance<SampleRecord>().filter { it.metric == Metric.BODY_WEIGHT }.maxByOrNull { it.timeEpochMs }?.value ?: return null
            return ConnectedDevice.Person(p.heightCm.toInt(), Math.round(kg).toInt(), p.birthYear, p.sex == ProfileRecord.Sex.MALE)
        }
        override fun isCopied(key: String) = key in copied
        override fun position(forMs: Long) = phonePosition(forMs)
    }

    // ---- the phone's notifications on the wrist (user, Jan 1: "would the other notifications like WhatsApp and mail work") ----

    private fun readNotify() = NotifySettings(
        on = settings.getString(KEY_NOTIFY) == "1",
        chosen = settings.getString(KEY_NOTIFY_CHOSEN).orEmpty().split('\n').filter { it.isNotBlank() }.toSet(),
        apps = settings.getString(KEY_NOTIFY_APPS).orEmpty().split('\n').mapNotNull { l -> l.split('\t', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } },
    )

    private fun saveNotify(n: NotifySettings) {
        _notify.value = n
        settings.putString(KEY_NOTIFY, if (n.on) "1" else null)
        settings.putString(KEY_NOTIFY_CHOSEN, n.chosen.sorted().joinToString("\n").ifEmpty { null })
        settings.putString(KEY_NOTIFY_APPS, n.apps.joinToString("\n") { (p, name) -> "$p\t${name.replace('\t', ' ').replace('\n', ' ')}" }.ifEmpty { null })
    }

    /** Shows the phone's notifications on it, or stops. Also needs Android's notification access. */
    fun setNotify(on: Boolean) = act {
        saveNotify(_notify.value.copy(on = on))
        if (!on) { waiting.clear(); given.clear() }
        refresh()
    }

    /** Shows the notifications of all apps, as at first. */
    fun notifyEveryApp() = act { saveNotify(_notify.value.copy(chosen = emptySet())) }

    /** Adds the app with the package [app] to those it shows the notifications of, or takes it away. */
    fun notifyToggle(app: String) = act { _notify.value.let { n -> saveNotify(n.copy(chosen = if (app in n.chosen) n.chosen - app else n.chosen + app)) } }

    private fun heard(e: PhoneNotifications.Event) {
        if (!notifying) return
        when (e) {
            is PhoneNotifications.Event.Shown -> {
                val n = e.notification
                _notify.value.let { s -> if (s.apps.none { it.first == n.app }) saveNotify(s.copy(apps = (s.apps + (n.app to n.appName)).sortedBy { it.second.lowercase() }.takeLast(MAX_APPS))) }
                val chosen = _notify.value.chosen
                // A ringing call always comes through: the apps to choose from are about messages.
                if (chosen.isNotEmpty() && n.app !in chosen && n.kind != "call") return
                val c = conversation
                if (c != null && c.isReady) give(c, n)
                else {
                    waiting.removeAll { it.second.id == n.id }
                    waiting += System.currentTimeMillis() to n
                    while (waiting.size > MAX_WAITING) waiting.removeAt(0)
                }
            }
            is PhoneNotifications.Event.Gone -> {
                waiting.removeAll { it.second.id == e.id }
                if (given.remove(e.id)) conversation?.takeIf { it.isReady }?.notificationGone(e.id)
            }
            is PhoneNotifications.Event.CallSeen -> log("call from ${e.app}: ${e.what}")
        }
    }

    private fun give(c: DeviceConversation, n: PhoneNotification) {
        // What it says stays out of the log: only who sent it.
        log("notification ${n.id} (${n.kind}) from ${n.app}")
        given += n.id
        while (given.size > MAX_GIVEN) given.remove(given.first())
        c.notification(n)
    }

    private fun showWaiting() {
        val c = conversation ?: return
        val fresh = System.currentTimeMillis() - WAITING_MS
        val now = waiting.filter { it.first >= fresh }.map { it.second }
        waiting.clear()
        if (notifying) now.forEach { give(c, it) }
    }

    // ---- the phone's position, as a head start for the device's GPS (user, Dec 29) ----

    @Volatile private var lastFix: GpsFix? = null
    @Volatile private var gpsUntil = 0L
    private var gpsOff: Job? = null
    private val gps by lazy { GpsSource(context) { lastFix = it } }

    /** The phone's newest position, the GPS kept on for [forMs] more (at most two minutes, and only when allowed). */
    private fun phonePosition(forMs: Long): ConnectedDevice.Position? {
        val now = System.currentTimeMillis()
        if (forMs > 0 && GpsSource.available(context)) {
            gpsUntil = maxOf(gpsUntil, now + forMs.coerceAtMost(ConnectedDevice.MAX_POSITION_MS))
            if (!gps.isOn) gps.start()
            gpsOff?.cancel()
            gpsOff = scope.launch { delay(gpsUntil - System.currentTimeMillis()); gps.stop() }
        }
        lastFix?.takeIf { now - it.timeEpochMs <= FRESH_FIX_MS }?.let { return ConnectedDevice.Position(it.lat, it.lon, it.altitudeM, it.accuracyM.toDouble(), it.timeEpochMs) }
        return lastKnown(now)
    }

    /** Where the phone was last, from any source, while there is no fix yet: still better than nothing for a start. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun lastKnown(now: Long): ConnectedDevice.Position? {
        if (!GpsSource.allowed(context)) return null
        val manager = context.getSystemService(android.location.LocationManager::class.java) ?: return null
        val l = runCatching { manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time } }.getOrNull() ?: return null
        if (now - l.time > KNOWN_MS) return null
        return ConnectedDevice.Position(l.latitude, l.longitude, if (l.hasAltitude()) l.altitude else null, if (l.hasAccuracy()) l.accuracy.toDouble() else 100.0, l.time)
    }

    private fun connected() {
        // Said by the code already, unless the connection ended right then.
        if (conversation == null) return
        _state.update { it.copy(link = WatchState.Link.CONNECTED, error = null) }
        showWaiting()
        val last = _state.value.lastSyncEpochMs ?: 0
        phoneWorkout?.takeIf { device.workouts }?.let { conversation?.workout(toWatch(it)) }
        if (!workout && !following && (syncWanted || System.currentTimeMillis() - last > MIN_INTERVAL_MS)) startSync()
    }

    private fun disconnected() {
        talk?.cancel()
        newsJob?.cancel()
        quiet?.cancel()
        conversation = null
        _state.update { it.copy(heartRate = null, syncing = false, progress = null, question = null, appPart = null) }
    }

    /** What the plugin's code reports, one thing after the other. */
    internal suspend fun said(a: DeviceAction) {
        when (a) {
            is DeviceAction.Ready -> {
                log("ready: ${a.model.orEmpty()} ${a.software.orEmpty()}")
                _state.update { it.copy(software = a.software, batteryPct = a.battery ?: it.batteryPct) }
            }
            is DeviceAction.Battery -> _state.update { it.copy(batteryPct = a.percent) }
            DeviceAction.News -> news()
            is DeviceAction.Progress -> _state.update { if (it.syncing) it.copy(progress = a.part.toFloat()) else it }
            is DeviceAction.Save -> keep(a.content)
            is DeviceAction.Fit -> {
                try { keep(withContext(Dispatchers.Default) { FitReadings.of(a.file) }) } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    // It would be no more readable the next time.
                    log("unreadable file ${a.key.orEmpty()} of ${a.file.size} bytes: ${e.message}")
                }
                a.key?.let { copied(it) }
            }
            is DeviceAction.Copied -> copied(a.key)
            is DeviceAction.Act -> {
                val w = phoneWorkout
                log("tapped on the watch: ${a.id}")
                if (w != null && device.workouts) _state.value.paired?.let { sensors?.act(it.address, w.sport, a.id) }
            }
            is DeviceAction.App -> app(a)
            // Finished also when the watch is gone by then.
            DeviceAction.Synced -> withContext(NonCancellable) { import(whole = true) }
            is DeviceAction.SyncFailed -> {
                log("sync failed: ${a.reason}")
                withContext(NonCancellable) { import(whole = false) }
                _state.update { it.copy(error = device.pack.text(a.reason)) }
            }
            else -> Unit
        }
        if (_state.value.syncing) waitForMore()
    }

    // ---- the phone's workout on the watch, and the watch's own app (user, Jan 1: "implement the entire thing") ----

    private suspend fun followed(w: WorkoutNow?) {
        val was = following
        phoneWorkout = w
        if (!device.workouts) return
        conversation?.takeIf { it.isReady }?.workout(w?.let(::toWatch))
        if (was != following) refresh()
    }

    private fun toWatch(w: WorkoutNow) = WorkoutShown(
        w.sport, w.activity.title, w.activity.paused, w.activity.seconds,
        w.activity.values.map { WorkoutShown.Value(it.label, it.value, it.unit, it.target) },
        w.activity.step?.let { WorkoutShown.Step(it.label, it.secondsLeft, it.part, it.next) },
        w.actions.map { it.id to it.label },
    )

    private fun app(a: DeviceAction.App) {
        val installed = a.installed
        val failed = a.failed
        when {
            installed != null -> {
                log("watch app $installed installed")
                settings.putString(KEY_APP, installed.toString())
                _state.update { it.copy(appVersion = installed, appPart = null, appError = null) }
            }
            failed != null -> {
                log("watch app not installed: $failed")
                _state.update { it.copy(appPart = null, appError = device.pack.text(failed)) }
            }
            else -> _state.update { it.copy(appPart = a.part?.toFloat(), appError = null) }
        }
    }

    /** The button on its page: sends the watch's own app again, connecting first when needed. */
    fun installApp() = act {
        val c = conversation
        if (c != null && c.isReady) c.installApp() else { _state.update { it.copy(appError = tr("Connect the watch first.")) }; refresh() }
    }

    // ---- live values ----

    private fun measured(watch: PairedWatch, metric: Metric, value: Double) {
        sensors?.give(watch.address, metric, value)
        if (metric != Metric.HEART_RATE) return
        val now = System.currentTimeMillis()
        if (now - lastLiveMs > liveMs) {
            log("live heart rate: ${value.toInt()} bpm")
            scope.launch {
                while (System.currentTimeMillis() - lastLiveMs < liveMs) delay(1_000)
                _state.update { it.copy(heartRate = null) }
            }
        }
        lastLiveMs = now
        _state.update { it.copy(heartRate = value.toInt(), latest = it.latest + (metric to (now to value))) }
    }

    // ---- saved data ----

    /** The button: everything new, connecting first when needed. */
    fun syncNow() {
        if (_state.value.link == WatchState.Link.CONNECTED) scope.launch { startSync() }
        else { act { syncWanted = true }; retry() }
    }

    private fun startSync() {
        val c = conversation ?: return
        if (_state.value.syncing || _state.value.link != WatchState.Link.CONNECTED) return
        syncWanted = false
        _state.update { it.copy(syncing = true, progress = null, error = null) }
        c.sync(since(System.currentTimeMillis()) / 1000)
        waitForMore()
    }

    /** From when on things are read. Some again: a watch adds to the last hours late. */
    private fun since(now: Long) = maxOf((_state.value.lastSyncEpochMs ?: 0) - OVERLAP_MS, now - ImportedRecords.FIRST_SYNC_DAYS * DAY_MS)

    /** Files arrive one after the other: the last one says that there is something new, and soon after there may be more. */
    private fun news() {
        if (workout || newsJob?.isActive == true) return
        newsJob = scope.launch {
            delay(maxOf(AFTER_WORKOUT_MS, (_state.value.lastSyncEpochMs ?: 0) + NEWS_GAP_MS - System.currentTimeMillis()))
            startSync()
        }
    }

    /** The plugin's code gives up by itself; this is for one that forgets to. */
    private fun waitForMore() {
        quiet?.cancel()
        quiet = scope.launch {
            delay(SILENT_SYNC_MS)
            if (!_state.value.syncing) return@launch
            log("sync given up: nothing came for a while")
            _state.update { it.copy(syncing = false, progress = null, error = tr("The sync didn't finish. Keep it near the phone and try again.")) }
        }
    }

    private suspend fun keep(c: WatchContent) {
        withContext(Dispatchers.IO) { store.add(c) }
        val first = (c.minutes.map { it.time } + c.counts.map { it.time } + c.days.map { it.time } + c.sleep.map { it.start } + c.workouts.map { it.start }).minOrNull()?.let { it * 1000 }
        if (first != null && first < (oldest ?: Long.MAX_VALUE)) { oldest = first; settings.putString(KEY_OLDEST, first.toString()) }
        // While a workout runs and nothing arrives live, the minutes it saves are the next best.
        if (Metric.HEART_RATE in wanted && System.currentTimeMillis() - lastLiveMs > liveMs) lateHeartRate()
    }

    private suspend fun lateHeartRate() {
        val (time, bpm) = withContext(Dispatchers.IO) { store.latest(LocalDate.now(zone)) }[Metric.HEART_RATE] ?: return
        val watch = _state.value.paired ?: return
        if (time > System.currentTimeMillis() - LATE_MS) sensors?.give(savedAddress(watch), Metric.HEART_RATE, bpm)
    }

    private suspend fun copied(key: String) {
        copied += key
        withContext(Dispatchers.IO) { store.saveCopied(store.copied() + key) }
    }

    /** Brings the activity log in step with what was copied. Of a sync that was not [whole], the rest is asked for the next time. */
    private suspend fun import(whole: Boolean) {
        try {
            val now = System.currentTimeMillis()
            val today = LocalDate.now(zone)
            // From the day before, so a night that began then is seen whole.
            val from = Instant.ofEpochMilli(minOf(since(now), oldest ?: Long.MAX_VALUE)).atZone(zone).toLocalDate().minusDays(1)
            // Days whose minutes are gone would look as if nothing had been measured.
            val fromDay = maxOf(from, today.minusDays(KEEP_DAYS))
            val name = _state.value.paired?.name ?: device.label
            val result = withContext(Dispatchers.IO) {
                store.forgetMinutesBefore(today.minusDays(KEEP_DAYS))
                imported.update(withoutKnownNights(store.snapshot(fromDay, now, name)), now)
            }
            oldest = null
            settings.putString(KEY_OLDEST, null)
            log("sync: $result")
            if (whole) settings.putString(KEY_LAST_SYNC, now.toString())
            _state.update { it.copy(syncing = false, progress = null, lastSyncEpochMs = if (whole) now else it.lastSyncEpochMs, lastResult = result) }
            showLatest()
        } catch (e: Exception) {
            _state.update { it.copy(syncing = false, progress = null) }
            if (e is CancellationException) throw e
            log("could not save: ${e.message}")
            _state.update { it.copy(error = tr("The sync didn't finish. Keep it near the phone and try again.")) }
        }
    }

    /** Nights that already came in another way (through another app before it was paired here) would count twice. */
    private fun withoutKnownNights(s: HealthSnapshot): HealthSnapshot {
        val others = records.value.filterIsInstance<SessionRecord>().filter { it.activity == ActivityType.SLEEP && it.provenance.pluginId != id }
        return s.copy(sleeps = s.sleeps.filter { n -> others.none { minOf(it.endEpochMs, n.endEpochMs) - maxOf(it.startEpochMs, n.startEpochMs) > (n.endEpochMs - n.startEpochMs) / 2 } })
    }

    private suspend fun showLatest() {
        if (_state.value.paired == null) return
        val saved = withContext(Dispatchers.IO) { store.latest(LocalDate.now(zone)) }
        // A live value can be newer than the last one saved.
        _state.update { st -> st.copy(latest = (st.latest.keys + saved.keys).associateWith { m -> listOfNotNull(saved[m], st.latest[m]).maxBy { it.first } }) }
    }

    /** What the person typed for [WatchState.question]. */
    fun answer(text: String) = act { conversation?.answer(text) }

    /** The person changed a setting on its page. */
    fun settingsChanged() = act { conversation?.settings(device.spec.ui.numbers(InstalledPlugins.savedSettings(id))) }

    // ---- for the rest of the app ----

    override val connected: Boolean get() = _state.value.paired != null

    /** Since when it is paired here; one paired before this was noted counts from the first time it is asked. */
    val pairedSinceEpochMs: Long?
        get() {
            if (!connected) return null
            settings.getString(KEY_SINCE)?.toLongOrNull()?.let { return it }
            return System.currentTimeMillis().also { settings.putString(KEY_SINCE, it.toString()) }
        }

    override suspend fun recorded(metric: Metric, fromMs: Long, toMs: Long): Map<String, List<SeriesRecord.Point>>? {
        val name = _state.value.paired?.name ?: return null
        val points = withContext(Dispatchers.IO) {
            when (metric) {
                Metric.HEART_RATE -> store.heartRate(fromMs, toMs).map { (t, bpm) -> SeriesRecord.Point(t, bpm.toDouble()) }
                Metric.STEPS -> store.steps(fromMs, toMs).map { (t, n) -> SeriesRecord.Point(t, n.toDouble()) }
                else -> emptyList()
            }
        }
        return if (points.isEmpty()) emptyMap() else mapOf(name to points)
    }

    /** What it measured by the minute, also when it is no longer paired. */
    suspend fun readings(fromMs: Long, toMs: Long) = withContext(Dispatchers.IO) { store.readings(fromMs, toMs) }

    override fun requestSync(): Boolean {
        if (_state.value.link != WatchState.Link.CONNECTED) return false
        syncNow()
        return true
    }

    override fun recordingOf(session: SessionRecord) = track(session)?.toRecording(session.provenance.device ?: device.label)

    /** Route and heart rate of a workout of this device, as they are saved. */
    fun track(session: SessionRecord): WorkoutTrack? =
        if (session.provenance.pluginId != id) null
        // Also for what was saved before a wrongly read route was left out (Dec 29).
        else HealthImport.exerciseId(session.id)?.let(store.tracks::load)?.during(session.startEpochMs, session.endEpochMs)

    override fun workoutDeleted(startEpochMs: Long, endEpochMs: Long) = imported.workoutDeleted(startEpochMs, endEpochMs)

    /** What is left of workouts deleted earlier. Everything else the watch saved can still be looked at. */
    fun dropUnused(records: List<Record>) {
        val used = imported.workoutIds(records)
        store.workouts().filter { it.sport != null && it.id !in used && imported.isDeleted(it.start * 1000, it.end * 1000) }.forEach { store.forgetWorkout(it.id) }
        store.tracks.keepOnly(used + store.workouts().map { it.id })
    }

    fun linkWorkout(recordId: String, target: String?) = imported.link(recordId, target)

    companion object {
        // Names in the settings. Those of the first four are from before plugins for watches came as files: never rename them.
        /** "address|name". */
        const val KEY_PAIRED = "paired"
        private const val KEY_LAST_SYNC = "lastSync"
        private const val KEY_SINCE = "pairedSince"
        const val KEY_MEMORY = "device.memory"
        private const val KEY_APP = "watchApp"
        /** Set once the pairing steps of the plugin's code are done. */
        private const val KEY_LET_IN = "device.paired"
        private const val KEY_OLDEST = "oldestNew"
        private const val KEY_NOTIFY = "notify"
        private const val KEY_NOTIFY_CHOSEN = "notifyApps"
        private const val KEY_NOTIFY_APPS = "notifySeen"
        /** Apps to choose from at most, and notifications kept for when it is connected again, and for how long. */
        private const val MAX_APPS = 60
        private const val MAX_WAITING = 10
        private const val WAITING_MS = 3 * 60_000L
        private const val MAX_GIVEN = 200

        private val SERIAL = Regex("-[0-9A-Fa-f]{2,4}$")
        /** What the code may write at once on classic Bluetooth, which has no packets of its own size. */
        private const val SERIAL_PACKET = 512
        private const val DAY_MS = 86_400_000L
        private const val KEEP_DAYS = 120L
        private const val MIN_INTERVAL_MS = 10 * 60_000L
        private const val OVERLAP_MS = 12 * 3_600_000L
        private const val LINGER_MS = 60_000L
        /** A phone fix older than this is no head start. */
        private const val FRESH_FIX_MS = 30_000L
        /** Where the phone was last known counts for this long. */
        private const val KNOWN_MS = 30 * 60_000L
        private const val AFTER_WORKOUT_MS = 5_000L
        /** After a sync, news waits this long, so a watch that always has some does not keep us busy. */
        private const val NEWS_GAP_MS = 60_000L
        /** Time to pair, which can mean typing a code, and to log in. */
        private const val READY_MS = 120_000L
        /** Longer than any plugin should wait for an answer. */
        private const val SILENT_SYNC_MS = 180_000L
        private const val MAX_SYNC_MS = 30 * 60_000L
        private const val LIVE_FRESH_S = 20
        /** A saved minute older than this says nothing about the workout now. */
        private const val LATE_MS = 3 * 60_000L
        private const val JOURNAL_LINES = 300
    }
}
