package app.fittrack.run

import app.fittrack.plugin.tr

import app.fittrack.plugin.web.OpenWorkout
import app.fittrack.plugin.web.StepRole
import app.fittrack.plugin.web.TextMatch
import kotlin.math.abs

/** Turns open-library and described workouts into runs, and searches the built-in ones. */
object OpenRunWorkouts {
    /**
     * Intensity in Zwift run files is a fraction of threshold pace as speed. Threshold pace is
     * about 1.04 x 5K pace, so the pace factor of 5K pace is 1.04 / intensity; the nearest
     * [Effort] wins.
     */
    fun effortFor(intensity: Double): Effort {
        if (intensity <= 0.0) return Effort.WALK
        val factor = 1.04 / intensity
        if (factor >= 1.6) return Effort.WALK
        return Effort.entries.filter { it != Effort.WALK }.minBy { abs(it.factorOf5k - factor) }
    }

    fun toRun(w: OpenWorkout, id: String): RunWorkout? {
        val steps = w.steps.mapNotNull { s ->
            if (s.durationS == null && s.distanceM == null) return@mapNotNull null
            val effort = effortFor((s.start + s.end) / 2)
            val kind = when (s.role) {
                StepRole.WARMUP -> StepKind.WARMUP
                StepRole.COOLDOWN -> StepKind.COOLDOWN
                StepRole.REST -> if (effort == Effort.WALK) StepKind.WALK else StepKind.RECOVER
                else -> if (effort == Effort.WALK) StepKind.WALK else StepKind.RUN
            }
            WorkoutStep(kind, effort, durationS = s.durationS?.takeIf { it > 0 }, distanceM = if (s.durationS == null) s.distanceM else null)
        }
        if (steps.isEmpty()) return null
        val desc = listOf(w.description, if (w.author.isNotBlank()) tr("By {0}.", w.author) else "", tr("From {0}.", w.source))
            .filter { it.isNotBlank() }.joinToString(" ").take(600)
        return RunWorkout(id, w.name.take(60), desc, categoryOf(steps), steps)
    }

    /** The kind of run these steps make, for its icon and colour in the list. */
    fun categoryOf(steps: List<WorkoutStep>): String = when {
        steps.count { it.effort.factorOf5k < 1.0 && it.effort != Effort.WALK } >= 2 -> "Intervals"
        steps.any { it.effort == Effort.TEMPO || it.effort == Effort.THRESHOLD } -> "Tempo"
        // Parts set by distance count at 6 min/km.
        steps.sumOf { it.durationS ?: ((it.distanceM ?: 0.0) * 0.36).toInt() } >= 4500 -> "Long"
        else -> "Easy"
    }

    /** Built-in and plan workouts whose name or description matches, best first. */
    fun searchBuiltIn(query: String, limit: Int = 5): List<RunWorkout> {
        val all = (RunWorkouts.all + Plans.all.flatMap { it.workouts }).distinctBy { it.name }
        return all.map { it to maxOf(TextMatch.score(query, it.name), TextMatch.score(query, it.name + " " + it.description) * 0.8) }
            .filter { it.second >= 0.5 }
            .sortedByDescending { it.second }
            .take(limit).map { it.first }
    }
}
