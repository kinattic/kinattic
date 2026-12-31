package app.fittrack.shared.health

import app.fittrack.plugin.writeSafely
import java.io.File

/** Route and heart rate files of band workouts, in [dir]: a folder of the plugin's own that goes into app backups. */
class TrackStore(private val dir: File) {
    private fun file(id: String) = File(dir, WorkoutTrack.fileName(id))

    fun load(id: String): WorkoutTrack? =
        file(id).takeIf { it.exists() }?.let { runCatching { WorkoutTrack.decode(it.readText()) }.getOrNull() }

    @Synchronized
    fun save(track: WorkoutTrack) = file(track.hcId).writeSafely(WorkoutTrack.encode(track.thinned()))

    @Synchronized
    fun delete(id: String) { file(id).delete() }

    /** Deletes the files of all other workouts. New ones stay: their workout may be on its way into the activity log. */
    @Synchronized
    fun keepOnly(ids: Collection<String>, nowMs: Long = System.currentTimeMillis()) {
        val names = ids.mapTo(HashSet(), WorkoutTrack::fileName)
        dir.listFiles().orEmpty().filter { it.extension == "json" && it.name !in names && it.lastModified() < nowMs - NEW_MS }.forEach { it.delete() }
    }

    /** Adds a route that came later, keeping heart rate already saved. */
    fun saveRoute(id: String, route: List<WorkoutTrack.Point>) = save((load(id) ?: WorkoutTrack(id)).copy(points = route))

    private companion object { const val NEW_MS = 86_400_000L }
}
