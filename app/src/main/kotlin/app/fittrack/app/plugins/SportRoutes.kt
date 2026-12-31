package app.fittrack.app.plugins

import app.fittrack.plugin.DataFolder
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.TrackPoint
import app.fittrack.plugin.tr
import app.fittrack.shared.health.TrackStore
import app.fittrack.shared.health.WorkoutTrack
import java.io.File

/** The GPS routes of sports installed from a file, which have no storage of their own: one file per workout. */
class SportRoutes(filesDir: File) {
    private val store = TrackStore(File(filesDir, "$FOLDER/tracks"))

    fun save(session: SessionRecord, route: List<TrackPoint>) {
        if (route.size >= 2) store.save(WorkoutTrack(key(session), route.map { WorkoutTrack.Point(it.t, it.lat, it.lon, it.alt) }))
    }

    fun of(session: SessionRecord): List<TrackPoint> = store.load(key(session))?.toRecording("")?.route.orEmpty()

    fun delete(session: SessionRecord) = store.delete(key(session))

    /** Deletes the routes of all others. */
    fun keepOnly(sessions: List<SessionRecord>) = store.keepOnly(sessions.map(::key))

    /** A workout that is stored again keeps the part before the "~". */
    private fun key(s: SessionRecord) = s.id.substringBefore('~')

    companion object {
        /** In saved backups: never rename it. */
        private const val FOLDER = "sport-routes"
        val forBackups get() = DataFolder(FOLDER, tr("Routes of installed sports"), files = listOf(WorkoutTrack.FILE))
    }
}
