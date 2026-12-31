package app.fittrack.smarttrainer.android

import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.smarttrainer.export.TcxWriter
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.shared.JsonFolder
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Finished rides as JSON files in app storage, plus TCX export for sharing. */
class ActivityStore(context: Context) {
    private val files = SmartTrainerPlugin.files(context)
    private val rides = JsonFolder(files.folder("smarttrainer/activities"), Activity::id, Activity::startEpochMs, Activity::toJson, Activity::fromJson)
    private val exportDir = files.exports.apply { mkdirs() }

    fun save(activity: Activity) = rides.save(activity)
    /** Rides are read with the band's heart rate filled in; [addBand] is the one that changes it in the file. */
    fun list(): List<Activity> = rides.all().map(Activity::filled)
    fun get(id: String): Activity? = rides.get(id)?.filled()
    fun has(id: String): Boolean = rides.has(id)

    /** Keeps what a band measured during a ride. Null when it is not more than what is there, or the strap had it all. */
    fun addBand(id: String, band: DeviceRecording): Activity? {
        val old = rides.get(id) ?: return null
        val beats = band.heartRate.filter { it.timeEpochMs in old.startEpochMs..old.endEpochMs && it.value in 30.0..230.0 }
        if (beats.size <= old.band.size || old.points.none { it.heartRate == null }) return null
        val new = old.copy(band = beats.map { HeartRatePoint(it.timeEpochMs, it.value.roundToInt()) }, bandName = band.name)
        rides.save(new)
        return new.filled()
    }

    /** Only the file: use [SmartTrainerPlugin.deleteRide], which also withdraws the ride from the shared store. */
    internal fun delete(id: String) = rides.delete(id)

    /** Writes a TCX file to the cache dir (shared through the app's FileProvider). */
    fun exportTcx(activity: Activity): File {
        val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm").withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(activity.startEpochMs))
        return File(exportDir, tr("ride_{0}.tcx", stamp)).apply { writeText(TcxWriter.write(activity)) }
    }
}
