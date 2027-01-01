package app.fittrack.app

import app.fittrack.plugin.WorkoutControl
import app.fittrack.plugin.CommonActions
import app.fittrack.plugin.SportAction
import app.fittrack.plugin.SportActions
import app.fittrack.app.plugins.ControllerMappings
import app.fittrack.plugin.Capability
import app.fittrack.app.ui.ButtonChoice
import app.fittrack.planner.LlmClient
import app.fittrack.plugin.web.Network
import app.fittrack.plugin.readableBy
import app.fittrack.nutrition.android.NutritionScreens
import app.fittrack.ui.PluginScreens
import androidx.annotation.VisibleForTesting
import app.fittrack.planner.android.PlannerPlugin
import app.fittrack.phone.android.PhoneHost
import app.fittrack.phone.android.PhonePlugin
import app.fittrack.plugin.TrackPoint
import app.fittrack.plugin.OngoingActivity
import app.fittrack.app.plugins.HostContext
import app.fittrack.app.plugins.attachAll
import app.fittrack.app.plugins.SportRoutes
import app.fittrack.app.plugins.guarded
import app.fittrack.app.plugins.WorkoutsNow
import app.fittrack.shared.PageOrders
import app.fittrack.app.map.StreetMaps
import android.app.Application
import android.content.Context
import android.os.PowerManager
import android.util.Log
import androidx.core.content.edit
import app.fittrack.app.manual.ManualActivityPlugin
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.plugins.InstalledDevices
import app.fittrack.app.plugins.FormerPlugins
import app.fittrack.app.plugins.LiveSports
import app.fittrack.app.plugins.WatchFolders
import app.fittrack.app.plugins.Watches
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.PluginAnswers
import app.fittrack.app.widget.FitWidgets
import app.fittrack.bikeride.android.BikeRideHost
import app.fittrack.bikeride.android.BikeRidePlugin
import app.fittrack.content.ContentLibrary
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.homegym.android.HomeGymHost
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.insights.CollectedData
import app.fittrack.insights.DataSource
import app.fittrack.insights.Records
import app.fittrack.insights.UnusedRecords
import app.fittrack.nutrition.NutritionPlugin
import app.fittrack.planner.android.PlannerController
import app.fittrack.plugin.HostState
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.PromptInfo
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.InstalledPluginList
import app.fittrack.plugin.SourcePlugin
import app.fittrack.plugin.isWorkout
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.PluginConformance
import app.fittrack.run.android.RunHost
import app.fittrack.run.android.RunPlugin
import app.fittrack.plugin.WearablePlugin
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.RecordingSource
import app.fittrack.plugin.RecordingSources
import app.fittrack.scale.android.ScalePlugin
import app.fittrack.shared.android.PluginFailures
import app.fittrack.shared.android.PluginFiles
import app.fittrack.shared.android.WeighInPlugin
import app.fittrack.sensors.android.BleSensorHub
import app.fittrack.sensors.android.SensorsPlugin
import app.fittrack.smarttrainer.android.SmartTrainerHost
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A workout someone forgot to finish stops keeping the phone awake after this long. */
private const val MAX_AWAKE_MS = 8 * 3_600_000L

/** How long nothing may have been added or deleted before the log is tidied. */
private const val TIDY_AFTER_MS = 10_000L

/**
 * Brings the plugins together: creates them, gives each its settings and its side of the shared record store
 * (records.jsonl), and passes on what one has for the others. How it calls them, and what it lets them do, is in
 * plugins/PluginHost.kt.
 */
@OptIn(FlowPreview::class)
class FitTrackApp : Application(), SmartTrainerHost, HomeGymHost, RunHost, BikeRideHost, PhoneHost {
    lateinit var records: RecordStore
        private set

    /**
     * The plugins that are part of the app, in the order of the settings. To add one: create it in [onCreate] and wire
     * up its pages in PluginPages or PluginTabs; everything else about it comes from its manifest.
     */
    lateinit var plugins: List<SourcePlugin>
        private set

    fun plugin(id: String): SourcePlugin? = plugins.firstOrNull { it.manifest.id == id } ?: watches[id]

    /**
     * Ids of plugins that could not start this time, or whose background work failed ([pluginFailed]). They count as turned off until the app is opened again, and
     * nothing asks them for anything: a plugin with a problem must not keep the rest of the app from working.
     */
    var failedPlugins: Set<String> = emptySet()
        internal set(ids) { field = ids; _pluginsOff.value = savedOff() + ids }

    /** Background work of the plugin [id] failed: it is taken out of use like one that could not start, and the app goes on. */
    internal fun pluginFailed(id: String, error: Throwable) {
        Log.e("plugins", "$id: background work failed", error)
        synchronized(this) {
            if (id in failedPlugins) return
            failedPlugins = failedPlugins + id
        }
        android.os.Handler(mainLooper).post { plugin(id)?.guarded("detach", Unit) { detach() } }
    }

    /** The trainer plugin, unless it could not start: for the places where the app shows the trainer among other things. */
    val trainer: SmartTrainerPlugin? get() = smartTrainer.takeIf { it.manifest.id !in failedPlugins }

    internal inline fun <reified T : SourcePlugin> plugin(): T = plugins.first { it is T } as T

    // The same plugins by type, for their own pages.
    override val smartTrainer: SmartTrainerPlugin get() = plugin()
    /** Outdoor bike rides with GPS (the Ride tab's outdoor mode). */
    override val bikeRide: BikeRidePlugin get() = plugin()
    override val homeGym: HomeGymPlugin get() = plugin()
    override val run: RunPlugin get() = plugin()
    /** The phone in a pocket: steps, and walks nobody recorded. */
    override val phone: PhonePlugin get() = plugin()
    /** Heart rate straps, power meters and cadence sensors every activity plugin shares. */
    val sensors: SensorsPlugin get() = plugin()
    val nutrition: NutritionPlugin get() = plugin()
    /** The screens plugins draw themselves, for their tabs, pages, finished workouts and editors. */
    lateinit var screens: List<PluginScreens>
        private set
    /** Activities logged by hand from Home (indoor soccer without the band, a swim...). */
    val manual: ManualActivityPlugin get() = plugin()

    /** Devices of plugins installed from a file: their Bluetooth links and readings. */
    lateinit var installedDevices: InstalledDevices
        private set

    /** Bands and watches of plugins installed from a file. */
    lateinit var watches: Watches
        private set

    /** A session in progress of a sport installed from a file. */
    lateinit var liveSports: LiveSports
        private set


    /** What of the user's works with a new version of the app, and the report about it. */
    lateinit var updateCheck: UpdateCheck
        private set

    /** Settings of plugins installed from a file. */
    /** Which controller button does what in each sport, from the sports' "Controller buttons" settings. */
    val controllerMappings by lazy { ControllerMappings(prefsSettings(this, "controller-buttons"), { id -> if (::installedDevices.isInitialized) installedDevices.all.value[id].orEmpty() else emptyList() }) { sportActions() } }

    /** Every sport that is on and can do something on a controller button: built in, or from a file with a pause. */
    fun sportActions(): List<SportActions> = (BuiltInPlugin.all.map { it.id } + InstalledPlugins.sports.items.map { it.provenanceId }).flatMap(::sportActionsOf)

    /** What the plugin [pluginId] lists for controller buttons, if it is on. */
    fun sportActionsOf(pluginId: String): List<SportActions> {
        BuiltInPlugin[pluginId]?.let { b -> return if (!isOn(b.id) || b.id in failedPlugins) emptyList() else b.plugin.guarded("controllerActions", emptyList()) { controllerActions } }
        return InstalledPlugins.sports.items.filter { it.provenanceId == pluginId && WorkoutControl.PAUSE in it.controls }
            .map { SportActions(it.provenanceId, it.label, listOf(SportAction(CommonActions.PAUSE, tr("Pause and go on")))) }
    }

    val pluginAnswers = PluginAnswers({ prefsSettings(this, it) }) { watches[it]?.watch?.settingsChanged() }

    /** What a plugin has saved as its settings, also one that is not there now. */
    fun settingsOf(pluginId: String): PluginSettings = prefsSettings(this, pluginId)

    /** Whether routes are shown on a street map. */
    val streetMaps by lazy { StreetMaps(this, prefsNamed(this, AppLanguage.PREFS)) }

    /** The plugin cards on Home. */
    val homeCards by lazy { HomeCards(prefsSettings(this, HomeCards.PREFS)) }
    val firstSteps by lazy { FirstSteps(prefsSettings(this, HomeCards.PREFS)) }

    /** The order people dragged the cards of each page into. */
    val pageOrders by lazy { PageOrders(prefsSettings(this, PageOrders.PREFS)) }

    fun answersOf(plugin: InstalledPlugin): Map<String, String> = pluginAnswers.of(plugin.id, plugin.ui.settings.map { it.key })

    /** Name of every plugin that can have records, built in or installed, by the id in their provenance. */
    fun pluginNames(): Map<String, String> =
        plugins.associate { it.manifest.id to it.manifest.name } + FormerPlugins.all.associate { it.id to it.name } +
            InstalledPlugins.names(ContentLibrary.state.value.packs.map { it.pack })

    /** Who measured what [p] says a plugin saved: a workout keeps the readings of the straps and bands worn during it. */
    fun sourceOf(p: Provenance): DataSource {
        val device = p.device
        if (p.deviceKind != "ble_sensor" || device == null) return DataSource(p.pluginId)
        return bandPlugins.firstOrNull { it.recorded(device) }?.let { DataSource(it.manifest.id) } ?: DataSource(SensorsPlugin.ID, device)
    }

    /** Everything measured so far, for the Collected data pages. Null until it is worked out; kept up to date only while shown. */
    val collected: StateFlow<CollectedData?> by lazy {
        combine(records.live, ContentLibrary.state) { list, _ -> list }.conflate().map { list -> CollectedData.build(list, ::sourceOf) }
            .flowOn(Dispatchers.Default).stateIn(widgetScope, SharingStarted.WhileSubscribed(5_000), null)
    }

    /** [data] with the finer readings plugins keep themselves between two times; [only] one plugin's, or everyone's. */
    suspend fun withReadings(data: CollectedData, only: String?, fromMs: Long, toMs: Long): CollectedData =
        (plugins + watches.all.value).filter { only == null || it.manifest.id == only }.fold(data) { all, p ->
            val finer = p.guarded("readings", emptyList()) { readings(fromMs, toMs) }
            all.plus(DataSource(p.manifest.id), finer)
        }.let { d ->
            // Of a watch whose plugin is off or deleted, what it measured is still there.
            WatchFolders.readings(filesDir, watches.all.value.map { it.manifest.id }.toSet(), fromMs, toMs).filterKeys { only == null || it == only }
                .entries.fold(d) { all, (id, finer) -> all.plus(DataSource(id), finer) }
        }

    /** Everything the plugins that are on, built in or installed, can attach to an AI request. */
    fun promptInfo(): List<PromptInfo> =
        // Two bands offer the same steps and sleep, which are read from the whole log: once is enough.
        (watches.all.value + plugins).filter { isOn(it.manifest.id) }.flatMap { p -> p.guarded("promptInfo", emptyList()) { promptInfo } }.distinctBy { it.title } + InstalledPlugin.list().mapNotNull { it.promptInfo }

    /** AI meal and workout planner: reads the shared store, plans for the plugins above. */
    lateinit var planner: PlannerController
        private set

    /** Ids of plugins the user turned off (Settings > Plugins and content). Their data stays. */
    val pluginsOff: StateFlow<Set<String>> get() = _pluginsOff
    private val _pluginsOff = MutableStateFlow<Set<String>>(emptySet())
    private var visible = false

    /**
     * Why the plugin [owner] may not open [url]: only plugins that declare the network go online, and the assistant,
     * which carries the person's data and keys, only to the AI providers.
     */
    private fun networkRefusal(owner: String, url: java.net.URI): String? {
        val p = plugin(owner) ?: return tr("{0} may not go online.", owner)
        if (Capability.NETWORK !in p.manifest.capabilities) return tr("{0} may not go online.", p.manifest.name)
        if (owner == PlannerController.ID && url.host.lowercase() !in LlmClient.hosts) return tr("{0} may not go to {1}.", p.manifest.name, url.host)
        return null
    }

    /** The records the plugin [pluginId] may see: its own and the kinds its manifest reads. All of them for the app's own pages. */
    fun recordsFor(pluginId: String?): StateFlow<List<app.fittrack.plugin.Record>> {
        val p = pluginId?.let(::plugin) ?: return records.live
        return readableViews.getOrPut(p.manifest.id) { records.live.readableBy(p.manifest.id, p.manifest.reads) }
    }
    private val readableViews = java.util.concurrent.ConcurrentHashMap<String, StateFlow<List<app.fittrack.plugin.Record>>>()

    fun isOn(pluginId: String) = pluginId !in _pluginsOff.value

    /** True while the plugin is recording something, when it cannot be turned off. */
    fun isBusy(pluginId: String): Boolean {
        val sport = liveSports.active.value?.plugin?.provenanceId
        return if (BuiltInPlugin[pluginId]?.usedByWorkouts == true) sport != null || plugins.any { ongoing(it) != null }
        else pluginId == sport || plugin(pluginId)?.let(::ongoing) != null
    }

    private fun ongoing(p: SourcePlugin): OngoingActivity? = if (p.manifest.id in failedPlugins) null else p.guarded("ongoing", null) { ongoing.value }

    /** The tab of a workout in progress, if any. */
    fun ongoingTab(): Tab? = plugins.firstOrNull { ongoing(it) != null }?.let { BuiltInPlugin[it.manifest.id]?.tab }

    /** Id of an installed sport being tracked, when no tab has a workout of its own. */
    fun ongoingSport(): String? = if (ongoingTab() == null) liveSports.active.value?.plugin?.provenanceId else null

    /**
     * Turns a plugin on or off. Plugins stay attached, so what they recorded can still be read,
     * shared and deleted; off means no tab, no Home cards, no scanning, connecting or syncing.
     */
    fun setPluginOn(pluginId: String, on: Boolean) {
        if (!on && isBusy(pluginId)) return
        val off = savedOff()
        if (pluginId in failedPlugins) return
        val now = if (on) off - pluginId else off + pluginId
        prefsSettings(this, PLUGINS_PREFS).putString(KEY_OFF, now.sorted().joinToString(","))
        _pluginsOff.value = now + failedPlugins
        applyPluginSwitches()
        // Its button may have been on the widget.
        FitWidgets.refresh(this)
    }

    /** What the person turned off, without the plugins that could not start. One that comes as a file now has the switch of its file. */
    private fun savedOff(): Set<String> = prefsSettings(this, PLUGINS_PREFS).getString(KEY_OFF).orEmpty().split(',').filter { it.isNotBlank() && FormerPlugins[it] == null }.toSet()

    /** Bluetooth has just been allowed: connects what is paired. */
    fun bluetoothAllowed() {
        trainer?.connectPairedDevices()
        sensors.hub.retry()
        setForeground(true)
    }

    /** The app came to the front or left it: devices are only looked for while it is visible. */
    fun setForeground(on: Boolean) {
        visible = on
        applyPluginSwitches()
    }

    private fun applyPluginSwitches() {
        tellPlugins()
        installedDevices.setForeground(visible)
        watches.setForeground(visible)
        if (visible) liveSports.ensureService()
    }

    private fun tellPlugins() = plugins.filter { it.manifest.id !in failedPlugins }.forEach { p ->
        p.guarded("onHostState", Unit) { onHostState(HostState(enabled = isOn(manifest.id), visible = visible)) }
    }

    override fun attachBaseContext(base: Context) {
        AppLanguage.init(base)
        super.attachBaseContext(base)
    }

    /** Phones never call this, they just end the process. Tests do, and device work left over would fail a later one. */
    override fun onTerminate() {
        if (::installedDevices.isInitialized) { installedDevices.close(); sensors.hub.close(); phone.close() }
        super.onTerminate()
    }

    override fun onCreate() {
        super.onCreate()
        PluginFailures.onFailure = ::pluginFailed
        AppTheme.init(this)
        // Before any plugin attaches: they read foods, exercises and workouts from here.
        updateCheck = UpdateCheck(this).also { it.rememberVersionBefore() }
        ContentLibrary.start(filesDir, mayInstall = PluginConformance::require, blocked = updateCheck.refused.value.keys)
        AppLanguage.registerInstalled()
        InstalledPluginList.current = InstalledPlugins.asList
        InstalledPlugins.savedSettings = { id ->
            val ui = (InstalledPlugins.sports.installed.firstOrNull { it.provenanceId == id }?.spec?.ui ?: InstalledPlugins.devices.installed.firstOrNull { it.provenanceId == id }?.spec?.ui)
            pluginAnswers.of(id, ui?.settings.orEmpty().map { it.key })
        }
        InstalledPlugins.savedButtons = { id ->
            val keys = InstalledPlugins.devices.installed.firstOrNull { it.provenanceId == id }?.buttons.orEmpty().map { it.key }
            pluginAnswers.of(id, keys.map { ButtonChoice.setting(it) }).mapKeys { ButtonChoice.key(it.key) }
        }
        _pluginsOff.value = savedOff()
        records = RecordStore(File(filesDir, "records.jsonl"))
        migrateSensorPairings()
        // The planner only reads plugins when asked, so it can exist before them, and they get its AI provider
        // for quick imports.
        val bridge = PlannerBridge(this)
        planner = PlannerController(this, records.live, bridge::capabilities, bridge::expand, ::promptInfo)
        plugins = listOf(
            SmartTrainerPlugin(this), BikeRidePlugin(this), RunPlugin(this), HomeGymPlugin(this), NutritionPlugin(),
            PlannerPlugin(planner), ManualActivityPlugin(),
            SensorsPlugin(this, prefsSettings(this, SensorsPlugin.ID)) { Log.i("sensors", it) },
            ScalePlugin(this), PhonePlugin(this), HealthConnectPlugin(this),
        )
        screens = plugins.filterIsInstance<PluginScreens>() + NutritionScreens(nutrition)
        Network.policy = Network.Policy(::networkRefusal)
        BuiltInPlugin.start(plugins, screens)
        Backup.pluginFolders = plugins.flatMap { it.dataFolders } + WatchFolders.forBackups + SportRoutes.forBackups
        installedDevices = InstalledDevices(this, { prefsSettings(this, it) }, { records.append(it) }, sensors.hub) { Log.i("devices", it) }
        val contextOf = { m: PluginManifest -> HostContext(this, m, records, sensors.hub, planner.assist, exchange, ::onRetracted) }
        watches = Watches(this, contextOf)
        failedPlugins = failedPlugins + attachAll(plugins, contextOf)
        tellPlugins()
        watches.refresh()
        liveSports = LiveSports(this, sensors.hub, { records.live.value }, { records.append(it) }, sportRoutes)
        // The workout going on, for a watch that shows it and offers its actions (plugin API 16).
        widgetScope.launch { WorkoutsNow.of(plugins, ::sportActionsOf, liveSports.active) { tr(it.manifest.name) }.collect { sensors.hub.liveWorkout.value = it } }
        widgetScope.launch {
            cleanUpDeletedWorkouts(); recalculateEnergy()
            dropUnused(always = true)
            // And once things have settled after a workout was deleted.
            records.live.drop(1).debounce(TIDY_AFTER_MS).collectLatest { dropUnused() }
        }
        widgetScope.launch { updateCheck.run() }
        widgetScope.launch { ContentLibrary.state.collect { updateCheck.follow(it.blocked) } }
        widgetScope.launch { ContentLibrary.state.collect { watches.refresh() } }
        exchange.start()
        keepAwakeDuringWorkouts()
        // What each sport linked to which controller button, read at each press.
        sensors.hub.bindings = { sport -> controllerMappings.bindings(sport) }
        ControllerMappings.legacyLabel = { ButtonChoice.label(it.name) }
        // Keep home screen and cover screen widgets in step with the record store.
        widgetScope.launch {
            records.live.debounce(1_000).collectLatest { FitWidgets.update(this@FitTrackApp, it) }
        }
    }

    /** Every plugin that knows a band, watch or ring; those KinAttic is connected to itself first, as they have the finer data. */
    val bandPlugins: List<WearablePlugin> get() = watches.all.value + plugins.filterIsInstance<WearablePlugin>().filter { it.manifest.id !in failedPlugins }.sortedByDescending { it.direct }

    /** Every plugin that is part of the app and knows a bathroom scale. */
    val weighInPlugins: List<WeighInPlugin> get() = plugins.filterIsInstance<WeighInPlugin>().filter { it.manifest.id !in failedPlugins }

    /** Weights in kg as a scale saves them, whichever plugin it belongs to. */
    val weighIns: Flow<Double> get() = merge(*(weighInPlugins.map { it.weighIns } + installedDevices.weighIns).toTypedArray())

    /** Puts what a band recorded together with the workouts of every plugin. */
    val exchange by lazy { Exchange(this, widgetScope) }

    /** What runs, walks, rides and charts read a band's heart rate from. */
    @VisibleForTesting var bandSource: RecordingSource = RecordingSources { bandPlugins.filter { isOn(it.manifest.id) }.map { it.recordings } }

    /** The band that is paired with KinAttic itself, which then is the one to show and ask. */
    val directBand: WearablePlugin? get() = bandPlugins.firstOrNull { it.direct && isOn(it.manifest.id) && it.shown.value.connected }

    /** True while there is a band, watch or ring that workouts can get a heart rate from. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val anyBand: Flow<Boolean> get() = watches.all.flatMapLatest {
        combine(bandPlugins.map { p -> combine(p.shown, pluginsOff) { s, off -> s.connected && p.manifest.id !in off } }) { it.any { on -> on } }
    }

    /** The page about the person's band, or the one to set one up on. */
    val bandPage: String? get() = (directBand ?: bandPlugins.firstOrNull { !it.direct && isOn(it.manifest.id) } ?: bandPlugins.firstOrNull())?.manifest?.id

    /** Whether a plugin's device is there: one paired with it, or one that sends its data through an app (see [sendsThroughApp]). */
    fun hasBand(id: String, nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        val plugin = bandPlugins.firstOrNull { it.manifest.id == id && isOn(id) } ?: return false
        return if (plugin.direct) plugin.shown.value.connected
        else sendsThroughApp(id, records.live.value, directBand?.pairedSinceEpochMs, nowEpochMs)
    }

    /** What to call the app or band a heart rate came from, whether its plugin is on or not. */
    fun bandNameOf(source: String?): String = when {
        source.isNullOrEmpty() -> tr("another app")
        else -> bandPlugins.firstNotNullOfOrNull { it.recordings.nameOf(source) } ?: source
    }

    /** Heart rate and route of a workout copied from a band, also when its plugin is off. */
    fun recordingOf(session: SessionRecord): DeviceRecording? =
        bandOf(session).let { if (it != null) it.recordings.recordingOf(session) else WatchFolders.track(filesDir, session)?.toRecording(session.provenance.device.orEmpty()) }

    private fun bandOf(s: SessionRecord): WearablePlugin? = bandPlugins.firstOrNull { it.manifest.id == s.provenance.pluginId }

    /**
     * Keeps the processor running while any workout holds the sensors. Without it a locked phone dozes
     * between readings, and trainer targets, rest alerts and voice cues come late.
     */
    private fun keepAwakeDuringWorkouts() {
        val lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fittrack:workout")
        lock.setReferenceCounted(false)
        widgetScope.launch {
            sensors.hub.needed.collect { working -> if (working) lock.acquire(MAX_AWAKE_MS) else lock.release() }
        }
    }

    /** Stores an activity typed in by hand, for the app's own list or for a sport installed from a file. */
    fun logActivity(s: SessionRecord) { if (s.provenance.pluginId == manual.manifest.id) manual.log(s) else records.append(s) }

    /** Marks a weigh-in of any source as done with clothes of [kg] on; 0 takes the mark back. */
    fun setClothes(weighIn: SampleRecord, kg: Double) = records.append(SampleRecord(weighIn.provenance, Metric.CLOTHES, weighIn.timeEpochMs, kg))

    /** Deletes one of those, whichever plugin it belongs to. */
    fun deleteActivity(id: String) { records.live.value.filterIsInstance<SessionRecord>().firstOrNull { it.id == id }?.let(::deleteWorkout) }

    private val sportRoutes by lazy { SportRoutes(filesDir) }

    /** The GPS route the plugin of a workout recorded, if any. */
    fun routeOf(s: SessionRecord): List<TrackPoint> =
        plugin(s.provenance.pluginId).let { p -> if (p != null) p.guarded("routeOf", emptyList()) { routeOf(s) } else sportRoutes.of(s) }

    /**
     * Deletes a workout from Home the way its own screen would: its file and history entry go too.
     * Works for any plugin's session.
     */
    fun deleteWorkout(s: SessionRecord) {
        if (plugin(s.provenance.pluginId)?.run { guarded("deleteSession", false) { deleteSession(s) } } == true) {
            // The same workout may have come in from another band app too.
            if (bandOf(s) != null) forgetBandCopies(s)
            return
        }
        records.append(RetractionRecord(s.provenance, s.id, System.currentTimeMillis()))
        onRetracted(s)
    }

    /**
     * A band's copy of a workout is hidden while the plugin's own recording exists. Once that
     * recording is deleted the copy would show up in its place, so it goes as well.
     */
    private fun onRetracted(s: SessionRecord) {
        if (plugin(s.provenance.pluginId) == null) { sportRoutes.delete(s); WatchFolders.forget(filesDir, s) }
        // What the phone noticed only stands in for the others: it takes none of them along.
        if (s.activity.isWorkout && bandOf(s) == null && s.provenance.deviceKind != Provenance.KIND_PHONE) forgetBandCopies(s)
    }

    private fun forgetBandCopies(s: SessionRecord) {
        // Those attached to it by hand may be from another time.
        val attached = records.live.value.filterIsInstance<SessionRecord>().filter { it.tags[Records.TAG_LINK]?.substringBefore('~') == s.id.substringBefore('~') }
        bandPlugins.filter { it.manifest.id != s.provenance.pluginId }.forEach { p ->
            p.recordings.workoutDeleted(s.startEpochMs, s.endEpochMs)
            attached.filter { it.provenance.pluginId == p.manifest.id }.forEach { p.recordings.workoutDeleted(it.startEpochMs, it.endEpochMs) }
        }
        plugins.filter { it.manifest.id != s.provenance.pluginId && it.manifest.id !in failedPlugins }.forEach { p ->
            p.guarded("otherDeleted", Unit) { otherDeleted(s.startEpochMs, s.endEpochMs) }
        }
    }

    /**
     * Takes out of the log and the plugins' folders what no page can show any more: what is left of deleted workouts
     * and older versions of values. Anything that may still be of use stays, see [UnusedRecords] and
     * [SourcePlugin.dropUnused]. Backups are made after it.
     */
    suspend fun dropUnused(always: Boolean = false) {
        records.awaitLoaded()
        // The first start after an update still needs to see which workouts had been deleted.
        if (prefsSettings(this, "app.cleanup").getString("deletedWorkouts") == null) return
        val gone = records.dropUnused(always)
        if (gone > 0) Log.i("records", "$gone unused records dropped")
        val live = records.live.value
        if (!(always || gone > 0) || live.isEmpty() || !records.knowsEveryWorkout) return
        withContext(Dispatchers.IO) {
            sportRoutes.keepOnly(live.filterIsInstance<SessionRecord>())
            (plugins.filter { it.manifest.id !in failedPlugins } + watches.all.value).forEach { p -> p.guarded("dropUnused", Unit) { dropUnused(live.readableBy(manifest.id, manifest.reads)) } }
        }
    }

    /**
     * Once: trainer rides deleted before deleting also withdrew their record are still in the store
     * without a file, and band copies of other deleted workouts may have surfaced. Remove both.
     */
    internal suspend fun cleanUpDeletedWorkouts() {
        val done = prefsSettings(this, "app.cleanup")
        if (done.getString("deletedWorkouts") != null) return
        records.awaitLoaded()
        val rides = trainer ?: return
        records.live.value.filterIsInstance<SessionRecord>()
            .filter { it.provenance.pluginId == rides.manifest.id && !rides.store.has(it.id) }
            .forEach { rides.deleteRide(it.id) }
        records.retractedSessions().forEach(::onRetracted)
        done.putString("deletedWorkouts", "1")
    }

    /**
     * Once: works the calories of every saved workout out again with the effort values of the 2024
     * Compendium, today's formulas and the weight and heart rate of each workout's day. A backup from
     * before does not carry the mark, so it is done after restoring one too.
     */
    internal suspend fun recalculateEnergy(main: CoroutineContext = Dispatchers.Main) {
        val done = prefsSettings(this, "app.cleanup")
        if (done.getString(KEY_ENERGY) != null) return
        records.awaitLoaded()
        records.appendAll(EnergyRecalculation(this).run(records.live.value, main))
        // Marked only when everything is on disk: if the app is closed before, it simply starts over.
        records.awaitWritten()
        done.putString(KEY_ENERGY, "1")
    }

    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Sensors used to be paired in two places: the smart trainer (heart rate strap, power meter,
     * cadence sensor) and a single-strap heart rate plugin. Move them all, once, into the shared
     * sensor list so every activity uses them. Only the trainer itself stays with the trainer.
     */
    private fun migrateSensorPairings() {
        val target = prefsSettings(this, SensorsPlugin.ID)
        val lines = target.getString(BleSensorHub.KEY_DEVICES).orEmpty().lines().filter { it.isNotBlank() }.toMutableList()
        fun add(address: String, name: String, kind: SensorKind) {
            val i = lines.indexOfFirst { it.startsWith("$address|") }
            if (i < 0) { lines += BleSensorHub.line(address, name, setOf(kind)); return }
            val parts = lines[i].split('|')
            val kinds = parts[2].split(',').mapNotNull { k -> SensorKind.entries.firstOrNull { it.name == k } }.toSet() + kind
            lines[i] = BleSensorHub.line(address, parts[1], kinds)
        }
        val before = lines.toList()
        val trainer = prefsSettings(this, SmartTrainerPlugin.ID)
        mapOf("HEART_RATE" to SensorKind.HEART_RATE, "POWER_METER" to SensorKind.POWER, "CADENCE_SENSOR" to SensorKind.CADENCE_SPEED).forEach { (role, kind) ->
            trainer.getString("device.$role")?.split('|', limit = 2)?.takeIf { it.size == 2 }?.let { add(it[0], it[1], kind) }
            trainer.putString("device.$role", null)
        }
        val legacy = prefsSettings(this, SensorsPlugin.LEGACY_HR_ID)
        val addr = legacy.getString("device.address")
        if (addr != null) {
            add(addr, legacy.getString("device.name") ?: addr, SensorKind.HEART_RATE)
            legacy.putString("device.address", null)
            legacy.putString("device.name", null)
        }
        if (lines != before) target.putString(BleSensorHub.KEY_DEVICES, lines.joinToString("\n"))
    }
}

/** Which plugins are off; a "plugin." file, so backups carry it. */
private const val PLUGINS_PREFS = "app.plugins"
private const val KEY_OFF = "off"
internal const val KEY_ENERGY = "energy2024"

/**
 * A plugin's settings, kept in its own SharedPreferences file. With [now] they are on disk when putString
 * returns: settings written at startup must be visible to the next reader at once.
 */
internal fun prefsSettings(context: Context, pluginId: String, now: Boolean = true): PluginSettings = prefsNamed(context, PluginFiles.prefsName(pluginId), now)

/** Settings kept in the SharedPreferences file [name]. */
internal fun prefsNamed(context: Context, name: String, now: Boolean = true): PluginSettings {
    val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    return object : PluginSettings {
        override fun getString(key: String): String? = prefs.getString(key, null)
        override fun putString(key: String, value: String?) = prefs.edit(commit = now) { putString(key, value) }
    }
}
