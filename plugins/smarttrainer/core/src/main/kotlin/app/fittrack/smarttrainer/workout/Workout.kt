package app.fittrack.smarttrainer.workout

import app.fittrack.content.ContentSection
import app.fittrack.content.Sections
import app.fittrack.content.ShareFile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.math.roundToInt

/**
 * A structured workout, in the same JSON shape Bullwatt uses for its catalog
 * and training editor, so workouts made there import unchanged:
 *
 * { "id": "...", "training_name": "...", "description": "...", "duration": 2700,
 *   "phases": [ { "start": 0, "ftp_ratio": 0.5, "notes": "" }, ... ] }
 *
 * Each phase holds its power from [Phase.start] until the next phase starts.
 */
@Serializable
data class Workout(
    val id: String,
    @SerialName("training_name") val name: String,
    val description: String = "",
    /** Total length in seconds. */
    val duration: Int,
    val phases: List<Phase>,
) {
    @Serializable
    data class Phase(
        /** Seconds from workout start. */
        val start: Int,
        @SerialName("ftp_ratio") val ftpRatio: Double,
        val notes: String = "",
    )

    init {
        require(phases.isNotEmpty()) { "workout $id has no phases" }
        require(phases.zipWithNext().all { (a, b) -> a.start < b.start }) { "workout $id phases must be in start order" }
    }

    fun phaseEnd(index: Int): Int = phases.getOrNull(index + 1)?.start ?: duration

    /**
     * The same workout stretched or shortened to [seconds]: every phase grows by the same factor and keeps
     * its power. When shortening leaves a phase less than a second, it is left out.
     */
    fun scaledTo(seconds: Int): Workout {
        require(seconds > 0) { "a workout needs some time" }
        if (seconds == duration) return this
        // Starts are scaled, not lengths, so rounding never adds up and the total is exactly [seconds].
        val scaled = phases.map { it.copy(start = (it.start.toDouble() * seconds / duration).roundToInt()) }
        return copy(duration = seconds, phases = scaled.filterIndexed { i, p -> i == scaled.lastIndex || p.start < scaled[i + 1].start })
    }

    /** Training Stress Score at the given FTP, assuming the rider holds each target. */
    fun estimatedTss(): Int {
        var weighted = 0.0
        phases.forEachIndexed { i, p -> weighted += (phaseEnd(i) - p.start) * p.ftpRatio * p.ftpRatio }
        return (weighted / 3600.0 * 100).roundToInt()
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

        fun fromJson(text: String): Workout = json.decodeFromString(serializer(), text)

        /** Bullwatt's trainings.json is an array of workouts. */
        fun listFromJson(text: String): List<Workout> =
            json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(serializer()), text)

        /** Ride workouts from the content packs (external-packs/) and shared files. */
        val section = ContentSection(Sections.RIDE_WORKOUTS, Workout::id) { o, p ->
            // Many Bullwatt workouts end with a marker step at the very end, and its ramp test goes up to 640 % of FTP.
            json.decodeFromJsonElement(serializer(), o)
                .takeIf { w -> w.id.isNotBlank() && w.name.isNotBlank() && w.duration in 1..86_400 && w.phases.size <= 5000 && w.phases.first().start >= 0 && w.phases.last().start <= w.duration && w.phases.all { it.ftpRatio in 0.0..10.0 } }
                ?.let { w -> w.copy(name = p.pack.text(w.name).take(200), description = p.pack.text(w.description).take(2000)) }
        }

        /** Workouts that left the app, and the one that took the place of each: stars and plans still name the old ids. */
        private val replacedBy = mapOf(
            "efficient1" to "threshold_2x8",
            "training2" to "short_30_30",
            "flash_burn" to "minutes_5x1",
            "zone_benchmarking_30min" to "zone_ladder_30",
            "alpha_30min" to "tempo_3x5",
        )

        /** The id to look for today: [id] itself while there is such a workout, else its replacement. */
        fun currentId(id: String, known: (String) -> Boolean = { section.find(it) != null }): String =
            if (known(id)) id else replacedBy[id] ?: id

        /** Adds a workout to a file to share. [own] says whether the user made or imported it. */
        fun share(file: ShareFile, w: Workout, own: Boolean): String =
            section.addTo(file, w.id, if (own) json.encodeToJsonElement(serializer(), w) as JsonObject else null)

        fun toJson(workout: Workout): String = json.encodeToString(serializer(), workout)
    }
}

/** A step as shown in the "next steps" list during a ride. */
data class UpcomingStep(val durationS: Int, val ftpRatio: Double, val targetW: Int, val notes: String)

/** Sound cue at phase changes, matching Bullwatt: short beeps at 2 s and 1 s, long beep at 0 s. */
enum class Cue { COUNTDOWN, PHASE_START }

data class WorkoutTick(
    val phaseIndex: Int,
    val targetW: Int,
    val secondsToNextPhase: Int?,
    val upcoming: List<UpcomingStep>,
    val cue: Cue?,
    val finished: Boolean,
    val phaseChanged: Boolean,
)

/**
 * Pure state machine that follows a [Workout] over elapsed (unpaused) time.
 * The ride engine calls [tick] once per second.
 */
class WorkoutRunner(val workout: Workout, ftpW: Int) {
    var ftpW: Int = ftpW
        private set
    private var currentPhase = -1

    /** Bullwatt's +/- buttons shift FTP during a workout, which scales every phase. */
    fun adjustFtp(deltaW: Int) { ftpW = (ftpW + deltaW).coerceAtLeast(50) }

    fun targetFor(phaseIndex: Int): Int = (workout.phases[phaseIndex].ftpRatio * ftpW).roundToInt()

    /** Seconds of the workout skipped with [skip]: where in it the rider is runs this far ahead of the ride's clock. */
    var skippedS: Int = 0
        private set

    /** Goes on with the next step right away. False on the last one. */
    fun skip(elapsedS: Int): Boolean {
        val at = elapsedS + skippedS
        val next = workout.phases.firstOrNull { it.start > at }?.start ?: return false
        skippedS += next - at
        return true
    }

    fun tick(rideS: Int): WorkoutTick {
        val elapsedS = rideS + skippedS
        val phaseIndex = workout.phases.indexOfLast { it.start <= elapsedS }.coerceAtLeast(0)
        val changed = phaseIndex != currentPhase
        currentPhase = phaseIndex
        val nextStart = workout.phases.getOrNull(phaseIndex + 1)?.start
        val toNext = nextStart?.let { it - elapsedS }
        val cue = when {
            changed && elapsedS > 0 -> Cue.PHASE_START
            toNext == 1 || toNext == 2 -> Cue.COUNTDOWN
            else -> null
        }
        val upcoming = (phaseIndex until minOf(workout.phases.size, phaseIndex + 6)).map { i ->
            val p = workout.phases[i]
            val from = if (i == phaseIndex) elapsedS else p.start
            UpcomingStep(workout.phaseEnd(i) - from, p.ftpRatio, targetFor(i), p.notes)
        }
        return WorkoutTick(
            phaseIndex = phaseIndex,
            targetW = targetFor(phaseIndex),
            secondsToNextPhase = toNext,
            upcoming = upcoming,
            cue = cue,
            finished = elapsedS >= workout.duration,
            phaseChanged = changed,
        )
    }
}
