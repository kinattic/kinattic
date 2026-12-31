package app.fittrack.smarttrainer.android

import app.fittrack.plugin.tr

import android.content.Context
import android.net.Uri
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.MadeItems
import app.fittrack.content.Sections
import app.fittrack.content.ShareFile
import app.fittrack.smarttrainer.workout.RideDraft
import app.fittrack.smarttrainer.workout.Workout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.File

/**
 * Ride workouts from the content packs (external-packs/) and shared files, plus any the
 * user imported (Bullwatt JSON, single or array), made or saved. The user's own copy of an id wins.
 */
class WorkoutLibrary(private val context: Context) {
    private val dir = SmartTrainerPlugin.files(context).folder("workouts").apply { mkdirs() }

    fun all(): List<Workout> {
        val imported = imported()
        val importedIds = imported.map { it.id }.toSet()
        // The newest of the user's own come first: after the bundled ones nobody would find them.
        val (made, others) = Workout.section.items.filter { it.id !in importedIds }.partition(::isMade)
        return made.sortedByDescending { it.id } + others + imported
    }

    private fun ownFile(id: String) = File(dir, id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    fun isOwn(w: Workout): Boolean = imported().any { it.id == w.id }

    /** Saved, imported and received workouts can go one by one; whole bundled packs are turned off instead. */
    fun canDelete(w: Workout): Boolean = isOwn(w) || Workout.section.packOf(w.id)?.bundled == false

    fun delete(w: Workout) {
        if (isOwn(w)) ownFile(w.id).delete()
        // A ride from the editor is all its file holds, so the whole file goes.
        if (isMade(w)) { made.delete(w.id); return }
        if (Workout.section.packOf(w.id)?.bundled == false) ContentLibrary.removeItem(Sections.RIDE_WORKOUTS, w.id)
    }

    fun share(w: Workout): ContentPack {
        // As typed, not as translated for the lists. Own items get a new id when they change, so an edited ride arrives as such.
        val made = made(w.id)
        val item = made ?: w
        return ShareFile().also { Workout.share(it, item, own = made != null || isOwn(w)) }.build(item.name, item.description)
    }

    // ---- rides made in the editor ----
    private val made = MadeItems("my-ride-", Sections.RIDE_WORKOUTS)

    /** Rides from the editor that are in the lists, by name. */
    fun made(): List<Workout> = Workout.section.items.filter(::isMade).sortedBy { it.name.lowercase() }

    fun isMade(w: Workout): Boolean = made.isMade(w.id)

    /** The ride with its texts as they were typed. */
    private fun made(id: String): Workout? = made.original(id)?.let { runCatching { Workout.fromJson(it.toString()) }.getOrNull() }

    fun draftOf(id: String): RideDraft? = made(id)?.let(RideDraft::from)

    /** Installs [draft] as a new ride, or as the next version of ride [id]. Returns its id. */
    fun saveMade(draft: RideDraft, id: String? = null, nowMs: Long = System.currentTimeMillis()): String =
        made.save(id, draft.name.trim(), draft.description.trim(), nowMs) { Json.parseToJsonElement(Workout.toJson(checkNotNull(draft.toWorkout(it)))).jsonObject }

    private fun imported(): List<Workout> = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .sortedBy { it.name }
        .mapNotNull { runCatching { Workout.fromJson(it.readText()) }.getOrNull() }

    /** Returns how many workouts were imported. */
    fun import(uri: Uri): Int {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: error(tr("Could not read the file"))
        val workouts = if (text.trimStart().startsWith("[")) Workout.listFromJson(text) else listOf(Workout.fromJson(text))
        workouts.forEach { w ->
            ownFile(w.id).writeText(Workout.toJson(w))
        }
        return workouts.size
    }

    /** Keeps a workout made in the app (e.g. by the AI planner) alongside imported ones. */
    fun save(workout: Workout) {
        ownFile(workout.id).writeText(Workout.toJson(workout))
    }
}
