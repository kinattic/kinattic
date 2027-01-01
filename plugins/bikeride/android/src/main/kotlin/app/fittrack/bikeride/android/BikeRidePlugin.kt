package app.fittrack.bikeride.android

import app.fittrack.plugin.DataKind
import app.fittrack.shared.android.PluginFiles
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import app.fittrack.plugin.StartButton
import app.fittrack.plugin.TabPlace
import app.fittrack.plugin.Record
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginRole
import app.fittrack.bikeride.BikeGpx
import app.fittrack.plugin.ExportFile
import app.fittrack.plugin.SavedFile
import app.fittrack.plugin.DataFolder
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginOption
import app.fittrack.bikeride.BikeStatus
import app.fittrack.plugin.view
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.OngoingActivity
import app.fittrack.plugin.LiveValue
import app.fittrack.plugin.I18n
import app.fittrack.shared.Format
import app.fittrack.plugin.Combined
import app.fittrack.bikeride.BikeRides
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.bikeride.BikeJson
import app.fittrack.bikeride.CompletedBikeRide
import app.fittrack.bikeride.LiveBikeState
import app.fittrack.plugin.Capability
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PromptInfo
import app.fittrack.insights.PromptTexts
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SourcePlugin
import app.fittrack.plugin.readTextOrNull
import app.fittrack.plugin.writeSafely
import app.fittrack.shared.JsonFolder
import app.fittrack.shared.android.WorkoutNotificationService
import java.io.File

/** The host Application implements this so the service can reach the plugin. */
interface BikeRideHost {
    val bikeRide: BikeRidePlugin
}

/**
 * Outdoor cycling source plugin: rides on the road with the phone's GPS (route, distance, speed,
 * climbing, auto-pause), recording every paired sensor (heart rate, power, speed/cadence) and, after
 * the ride, the heart rate a band synced to Health Connect. Each ride becomes a CYCLING session.
 */
class BikeRidePlugin(private val appContext: Context) : SourcePlugin {
    override val manifest = PluginManifest(
        id = ID,
        name = tr("Outdoor cycling"),
        version = VERSION,
        description = tr("Outdoor bike rides with GPS: route, speed, distance, climbing, and every paired sensor or band."),
        produces = setOf(
            Metric.DISTANCE, Metric.SPEED, Metric.SPEED_AVG, Metric.ACTIVE_ENERGY_BURNED, Metric.HEART_RATE, Metric.HEART_RATE_AVG,
            Metric.HEART_RATE_MAX, Metric.POWER, Metric.POWER_AVG, Metric.POWER_MAX, Metric.CADENCE, Metric.CADENCE_AVG,
            Metric.ELEVATION_GAINED, Metric.ENERGY,
        ),
        capabilities = setOf(Capability.LOCATION, Capability.FOREGROUND_SERVICE, Capability.NOTIFICATIONS),
        reads = setOf(DataKind.BODY),
        roles = setOf(PluginRole.SPORT),
        look = PluginLook("route", light = "#4350DB", dark = "#5B6CFF", gradient = "#5B4BEB" to "#1B64C8"),
        title = tr("Outdoor rides"),
        brings = tr("GPS rides on the Ride tab"),
        collects = tr("GPS route, speed, distance, climbing, heart rate, power, calories"),
        tab = TabPlace("CYCLING", tr("Ride"), "bike", place = 20),
        start = StartButton("cycling", tr("Ride"), tr("Outdoor"), widget = 3 to tr("Ride")),
    )

    override fun status(records: List<Record>) = PluginStatus(
        PluginStatus.State.ALWAYS,
        tr("Uses the phone's GPS and records every paired sensor") + if (controller.recordings?.connected == true) tr("; adds your band's heart rate") else "",
    )

    // A band shows up among the devices when it is paired or forgotten.
    override val changes: Flow<Any?> get() = context?.sensors?.devices ?: emptyFlow()

    lateinit var controller: BikeRideController
        private set
    private var context: PluginContext? = null

    override val controllerActions get() = listOf(BikeRideController.actions)

    override val options get() = PluginOptions(
        tr("Ride settings"),
        listOf(
            PluginOption(tr("Body weight"), words = tr("rider kg")),
            PluginOption(tr("Show miles"), words = tr("units distance kilometers km")),
            PluginOption(tr("Auto-pause when you stop"), tr("Outdoor rides")),
            PluginOption(tr("Voice cues every 5 km / 5 mi"), tr("Outdoor rides"), tr("sound speech coach")),
            PluginOption(tr("Keep the screen on while riding"), tr("Outdoor rides"), tr("display")),
        ),
    )

    override val promptInfo: List<PromptInfo> get() = listOf(PromptTexts().workoutsInfo(ID, tr("Outdoor rides"), "Outdoor rides"))

    override fun attach(context: PluginContext) {
        if (this.context != null) return
        this.context = context
        controller = BikeRideController(
            context = appContext,
            repo = BikeRideRepository(files(appContext).folder("bikeride"), files(appContext).exports),
            settingsStore = context.settings(),
            provenance = Provenance(ID, VERSION, device = "phone", deviceKind = "gps"),
            emit = context::emit,
            retract = context::retract,
            records = { context.records.value },
            sensors = context.sensors,
            log = context::log,
            recordings = context.recordings,
        )
    }

    override val ongoing get() = controller.active.view { s ->
        s?.let {
            // What a watch shows of the ride.
            val values = listOfNotNull(
                LiveValue(tr("Speed"), it.speedKmh?.let { v -> "%.1f".format(I18n.locale, it.unit.speed(v)) } ?: "–", it.unit.speedUnit),
                LiveValue(tr("Distance"), Format.distance(it.distanceM, it.unit), it.unit.short),
                it.heartRate?.let { bpm -> LiveValue(tr("Heart rate"), bpm.toString(), "bpm") },
                it.powerW?.let { w -> LiveValue(tr("Power"), w.toString(), "W") },
                it.cadence?.let { c -> LiveValue(tr("Cadence"), c.toString(), "rpm") },
            )
            OngoingActivity(tr("Outdoor ride"), it.status != BikeStatus.RIDING, it.movingS, values = values)
        }
    }

    override fun deleteSession(session: SessionRecord): Boolean { controller.deleteByRecordId(session.id); return true }

    override fun recalculations(sessions: List<SessionRecord>, bodies: BodyLog) =
        controller.history.value.associate { r -> r.id to suspend { controller.recalculate(r.id, bodies) } }

    override suspend fun addRecording(session: SessionRecord, recording: DeviceRecording, bodies: BodyLog): Combined {
        val ride = controller.history.value.firstOrNull { it.recordId == session.id } ?: return Combined.Unchanged
        return if (controller.addBand(ride.id, recording, bodies.bodyAt(ride.endMs, ride.bodyWeightKg)) == null) Combined.Unchanged else Combined.StoredAgain
    }

    override fun lacks(session: SessionRecord) =
        if (controller.history.value.any { it.recordId == session.id && BikeRides.needsHeartRate(it) }) setOf(Metric.HEART_RATE) else emptySet()

    override fun routeOf(session: SessionRecord) = controller.history.value.firstOrNull { it.recordId == session.id }?.track.orEmpty()

    override val dataFolders get() = folders

    override fun exports() = controller.history.value.map { r -> ExportFile("outdoor-rides/ride-${r.id}.gpx") { BikeGpx.write(r) } }

    override fun detach() {
        if (context == null) return
        WorkoutNotificationService.stop<BikeRideService>(appContext)
        context = null
    }

    companion object {
        /** What it saves, for backups: see [dataFolders]. */
        val folders get() = listOf(
            DataFolder(
                "bikeride", tr("Outdoor rides"),
                files = listOf(
                    SavedFile("outdoor ride", Regex("rides/[^/]+\\.json"), CompletedBikeRide.serializer(), BikeJson.json),
                    SavedFile("outdoor ride in progress", Regex("active\\.json"), LiveBikeState.serializer(), BikeJson.json),
                ),
            ),
        )

        /** Its folders and settings in the app's storage. */
        fun files(context: Context) = PluginFiles(context, ID) { folders }

        const val ID = "app.fittrack.source.bikeride"
        const val VERSION = "0.1.0"
    }
}

/** Rides on disk: one JSON file per finished ride, plus the ride in progress. */
class BikeRideRepository(dir: File, private val exportDir: File) {
    private val rides = JsonFolder(File(dir, "rides"), CompletedBikeRide::id, CompletedBikeRide::startMs, BikeJson::encodeRide, BikeJson::decodeRide)
    private val activeFile = File(dir, "active.json")

    fun history(): List<CompletedBikeRide> = rides.all()
    fun rideFile(id: String) = rides.file(id)
    fun save(r: CompletedBikeRide) = rides.save(r)
    fun delete(id: String) = rides.delete(id)

    fun loadActive(): LiveBikeState? = activeFile.readTextOrNull()?.let { runCatching { BikeJson.decodeLive(it) }.getOrNull() }
    fun saveActive(state: String?) { if (state == null) activeFile.delete() else activeFile.writeSafely(state) }

    /** In the app's shared exports folder, so the share sheet can hand it to Strava or Garmin Connect. */
    fun gpxFile(id: String) = exportDir.apply { mkdirs() }.let { File(it, "ride-$id.gpx") }
}
