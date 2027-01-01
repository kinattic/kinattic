package app.fittrack.smarttrainer.android

import app.fittrack.plugin.DataKind
import app.fittrack.plugin.plan.PlanHost
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.plan.PlanOf
import app.fittrack.plugin.plan.PlanSupport
import app.fittrack.shared.android.PluginFiles
import app.fittrack.plugin.web.WorkoutSport
import app.fittrack.shared.WorkoutSource
import app.fittrack.shared.WorkoutSources
import app.fittrack.content.ContentKind
import app.fittrack.content.BringsContent
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.Flow
import app.fittrack.shared.android.LinkStatus
import app.fittrack.shared.ble.DeviceRole
import app.fittrack.plugin.StartButton
import app.fittrack.plugin.TabPlace
import app.fittrack.plugin.Record
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginRole
import app.fittrack.smarttrainer.ride.RideSettings
import kotlinx.serialization.json.Json
import android.media.ToneGenerator
import android.media.AudioManager
import app.fittrack.smarttrainer.export.TcxWriter
import app.fittrack.smarttrainer.workout.Cue
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.ExportFile
import app.fittrack.plugin.SavedFile
import app.fittrack.plugin.DataFolder
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginOption
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import app.fittrack.smarttrainer.export.RideEnergy
import app.fittrack.smarttrainer.ride.RidePhase
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.trData
import app.fittrack.plugin.view
import app.fittrack.plugin.HostState
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.OngoingActivity
import app.fittrack.plugin.LiveValue
import app.fittrack.plugin.LiveStep
import app.fittrack.plugin.I18n
import app.fittrack.smarttrainer.ride.RideState
import app.fittrack.smarttrainer.android.ui.zoneName
import app.fittrack.plugin.Combined
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.BodyLog
import app.fittrack.shared.android.BlePermissions
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.plugin.Capability
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PromptInfo
import app.fittrack.insights.PromptTexts
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.latestWeightKg
import app.fittrack.plugin.SourcePlugin

/**
 * Smart trainer source plugin: pairs an FTMS trainer plus optional power meter,
 * cadence sensor and heart rate strap over BLE, runs free rides and structured
 * ERG workouts (Bullwatt's feature set), and emits each finished ride as a
 * session record with power, cadence, speed, distance and heart rate series.
 */
class SmartTrainerPlugin(private val appContext: Context) : SourcePlugin, BringsContent, PlanSupport {
    override val manifest = PluginManifest(
        id = ID,
        name = tr("Smart trainer"),
        version = VERSION,
        description = tr("Indoor cycling with FTMS smart trainers, power meters, cadence sensors and heart rate straps."),
        produces = setOf(
            Metric.POWER, Metric.CADENCE, Metric.SPEED, Metric.DISTANCE, Metric.HEART_RATE,
            Metric.TARGET_POWER, Metric.ENERGY, Metric.ACTIVE_ENERGY_BURNED, Metric.BODY_WEIGHT,
        ),
        capabilities = setOf(Capability.BLUETOOTH, Capability.NETWORK, Capability.FOREGROUND_SERVICE, Capability.NOTIFICATIONS),
        reads = setOf(DataKind.BODY),
        roles = setOf(PluginRole.SPORT),
        look = PluginLook("bike", light = "#4350DB", dark = "#5B6CFF", gradient = "#5B4BEB" to "#1B64C8"),
        title = tr("Trainer rides"),
        brings = tr("Rides on the Ride tab with your trainer"),
        collects = tr("Power, cadence, speed, heart rate, calories"),
        tab = TabPlace("CYCLING", tr("Ride"), "bike", place = 20),
        start = StartButton("cycling", tr("Ride"), tr("Indoor"), widget = 3 to tr("Ride")),
    )

    override fun status(records: List<Record>): PluginStatus {
        val paired = controller.paired.value
        val trainer = paired[DeviceRole.TRAINER]
            ?: return PluginStatus(PluginStatus.State.NEEDED, tr("Pair your FTMS trainer, power meter or cadence sensor"), tr("Devices"))
        val up = controller.links.value[trainer.address]?.state == LinkStatus.State.CONNECTED
        val names = (listOf(trainer.name) + paired.filterKeys { it != DeviceRole.TRAINER }.values.map { it.name }).joinToString()
        return PluginStatus(if (up) PluginStatus.State.READY else PluginStatus.State.PARTIAL, names + LinkStatus.words(up), tr("Devices"))
    }

    override val changes: Flow<Any?> get() = combine(controller.paired, controller.links) { a, b -> a to b }

    lateinit var controller: SmartTrainerController
        private set

    private val plans = RidePlans(appContext) { controller }
    override val planKind get() = plans.planKind
    override fun planCapability() = plans.planCapability()
    override fun expandPlanned(item: PlanItem, plan: PlanOf) = plans.expandPlanned(item, plan)
    override fun planActions(item: PlanItem, plan: PlanOf, host: PlanHost) = plans.planActions(item, plan, host)
    lateinit var store: ActivityStore
        private set
    private var context: PluginContext? = null

    val isAttached: Boolean get() = context != null

    /** The rider's settings, or the usual ones when the plugin could not start. */
    fun rideSettings(): RideSettings = if (::controller.isInitialized) controller.rideSettings() else RideSettings()

    override val contentKinds get() = listOf(
        ContentKind(Workout.section, tr("Ride workouts")),
        ContentKind(WorkoutSource.section, tr("Workout sources")),
    )

    override val controllerActions get() = listOf(SmartTrainerController.actions)

    override val options get() = PluginOptions(
        tr("Ride settings"),
        listOf(
            PluginOption("FTP", tr("The power you can hold for an hour. Trainer workouts scale to it."), tr("functional threshold power watts")),
            PluginOption(tr("Power step"), tr("How far Raise target and Lower target go, on the ride screen and from a controller. In a workout they move the FTP."), tr("watts plus minus controller")),
            PluginOption(tr("Body weight"), words = tr("rider kg")),
            PluginOption(tr("Show miles"), words = tr("units distance kilometers km")),
            PluginOption(tr("Trainer ride on the cover screen"), tr("Power and next level") + " / " + tr("Training levels"), tr("flip fold small view watts intervals")),
            PluginOption(tr("Your rides"), tr("Create a ride"), tr("ride editor workout")),
            PluginOption(tr("Search sources"), tr("Workout sources"), tr("internet web GitHub Zwift zwo")),
        ),
    )

    override val promptInfo: List<PromptInfo>
        get() = listOf(PromptTexts().workoutsInfo(ID, tr("Trainer rides"), "Trainer rides") { "Rider FTP: ${controller.rideSettings().ftpW} W" })

    override fun attach(context: PluginContext) {
        if (this.context != null) return
        this.context = context
        store = ActivityStore(appContext)
        controller = SmartTrainerController(
            context = appContext,
            settings = context.settings(),
            store = store,
            provenanceFor = { device -> Provenance(ID, VERSION, device, "smart_trainer") },
            emit = context::emit,
            log = context::log,
            sensors = context.sensors,
            latestWeightKg = { context.records.value.latestWeightKg() },
            body = {
                HeartRateEnergy.bodyFrom(
                    context.records.value,
                    java.time.LocalDate.now().year,
                    fallbackWeightKg = context.settings().getDouble(SmartTrainerController.KEY_WEIGHT, 70.0),
                )
            },
        )
        controller.onCue = ::beep
    }

    /** Where the free search for rides looks. */
    val searchSources by lazy { WorkoutSources(WorkoutSport.BIKE, checkNotNull(context).settings(), ID) }

    /** Free search over the collections of Zwift workouts that are on (Ride "+ Add"). */
    val openWorkouts by lazy { searchSources.library(files(appContext).cache("open-workouts")) }

    /** Connects what is paired and not connected yet, once Bluetooth is allowed. */
    fun connectPairedDevices() {
        if (BlePermissions.hasBluetooth(appContext)) controller.connectPaired()
    }

    /** Removes a ride from the ride history and withdraws its session record, so Home and History drop it too. */
    fun deleteRide(id: String) {
        store.delete(id)
        context?.retract(id)
        // Its summary may still be open, under its charts.
        if (controller.lastFinished.value?.id == id) controller.clearRide()
    }

    override val ongoing
        get() = controller.ride.view { r -> r?.takeIf { it.phase != RidePhase.FINISHED }?.let(::ongoingOf) }

    /** The ride as a watch shows it: power against the target first, then the step of the workout. */
    private fun ongoingOf(r: RideState): OngoingActivity {
        val miles = showsMiles(ActivityType.CYCLING) == true
        val values = listOfNotNull(
            LiveValue(tr("Power"), r.powerW.toString(), "W", target = r.targetW.toString()),
            r.heartRate?.let { LiveValue(tr("Heart rate"), it.toString(), "bpm") },
            LiveValue(tr("Cadence"), r.cadenceRpm.toString(), "rpm"),
            if (miles) LiveValue(tr("Distance"), "%.2f".format(I18n.locale, r.distanceM / 1609.344), "mi")
            else LiveValue(tr("Distance"), "%.2f".format(I18n.locale, r.distanceM / 1000), "km"),
        )
        val step = r.workout?.let { w ->
            val i = w.phases.indexOfLast { it.start <= r.workoutS }.coerceAtLeast(0)
            val length = (w.phaseEnd(i) - w.phases[i].start).coerceAtLeast(1)
            val left = r.secondsToNextPhase ?: (w.duration - r.workoutS).coerceAtLeast(0)
            val next = r.upcoming.getOrNull(1)
            LiveStep(
                tr("{0}: {1} W", zoneName(w.phases[i].ftpRatio), r.targetW),
                secondsLeft = left.toLong(),
                part = (1.0 - left.toDouble() / length).coerceIn(0.0, 1.0),
                next = next?.let { tr("Next: {0} W", it.targetW) },
            )
        }
        return OngoingActivity(r.workoutName?.let(::trData) ?: tr("Trainer ride"), r.phase == RidePhase.PAUSED, r.elapsedS.toLong(), values = values, step = step)
    }

    override fun onHostState(state: HostState) {
        controller.setEnabled(state.enabled)
        // Each time the app is opened: nothing else connects a trainer that was paired before.
        if (state.visible) connectPairedDevices()
    }

    override fun deleteSession(session: SessionRecord): Boolean { deleteRide(session.id); return true }

    override fun recalculations(sessions: List<SessionRecord>, bodies: BodyLog): Map<String, suspend () -> SessionRecord?> =
        sessions.associate { s -> s.id to suspend { withContext(Dispatchers.IO) { recalculate(s, bodies) } } }

    private fun recalculate(s: SessionRecord, bodies: BodyLog): SessionRecord? {
        // Without a weigh-in the ride used a setting that may have changed since: keep the figure.
        val body = bodies.bodyAt(s.endEpochMs) ?: return null
        val e = store.get(s.id)?.let { RideEnergy.estimate(it, body) } ?: return null
        return s.copy(summary = s.summary + (Metric.ACTIVE_ENERGY_BURNED to e.activeKcal), tags = s.tags + (EnergySource.TAG to e.source))
    }

    override suspend fun addRecording(session: SessionRecord, recording: DeviceRecording, bodies: BodyLog): Combined = withContext(Dispatchers.IO) {
        val ride = store.addBand(session.id, recording) ?: return@withContext Combined.Unchanged
        // Power says more about the burn than any heart rate; the band only adds its beats then.
        val e = RideEnergy.estimate(ride, bodies.bodyAt(session.endEpochMs))?.takeIf { it.source == EnergySource.HEART_RATE }
        val devices = session.tags[EnergySource.DEVICES_TAG].orEmpty().split(", ").filter { it.isNotBlank() } + recording.name
        Combined.Figures(session.copy(
            summary = session.summary + listOfNotNull(
                ride.avgHeartRate?.let { Metric.HEART_RATE_AVG to it.toDouble() },
                ride.maxHeartRate?.let { Metric.HEART_RATE_MAX to it.toDouble() },
                e?.let { Metric.ACTIVE_ENERGY_BURNED to it.activeKcal },
            ),
            tags = session.tags + listOfNotNull(EnergySource.DEVICES_TAG to devices.distinct().joinToString(), e?.let { EnergySource.TAG to it.source }),
        ))
    }

    override val dataFolders get() = folders

    override fun exports() = store.list().map { a -> ExportFile("rides/ride-${a.id}.tcx") { TcxWriter.write(a) } }

    override fun showsMiles(activity: ActivityType): Boolean? =
        if (activity == ActivityType.CYCLING) files(appContext).settings.getBoolean(SmartTrainerController.KEY_MILES, false) else null

    /** Beeps at a change of phase, also when the app's window is closed: a ride goes on then. */
    private val tones = lazy { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 90) }.getOrNull() }

    private fun beep(cue: Cue) {
        when (cue) {
            Cue.COUNTDOWN -> tones.value?.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
            Cue.PHASE_START -> tones.value?.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
        }
    }

    override fun detach() {
        if (context == null) return
        controller.close()
        context = null
    }

    companion object {
        /** What it saves, for backups: see [dataFolders]. */
        val folders get() = listOf(
            DataFolder(
                "smarttrainer", tr("Trainer rides"),
                files = listOf(SavedFile("trainer ride", Regex("activities/[^/]+\\.json"), Activity.serializer())),
            ),
            DataFolder(
                "workouts", tr("Rides saved from AI, search or import"),
                files = listOf(
                    SavedFile("ride workout", Regex("[^/]+\\.json"), Workout.serializer(), Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }),
                ),
            ),
        )

        /** Its folders and settings in the app's storage. */
        fun files(context: Context) = PluginFiles(context, ID) { folders }

        const val ID = "app.fittrack.source.smarttrainer"
        const val VERSION = "0.1.0"
    }
}
