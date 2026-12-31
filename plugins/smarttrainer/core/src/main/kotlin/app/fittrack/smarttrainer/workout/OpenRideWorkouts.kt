package app.fittrack.smarttrainer.workout

import app.fittrack.plugin.tr

import app.fittrack.plugin.web.OpenStep
import app.fittrack.plugin.web.OpenWorkout
import app.fittrack.plugin.web.StepRole
import kotlin.math.roundToInt

/** Turns open-library and described workouts into ride workouts (phases as % of FTP). */
object OpenRideWorkouts {
    /** Null when a step has no time length (distance-based files) or nothing is left. */
    fun toRide(w: OpenWorkout, id: String): Workout? {
        val phases = mutableListOf<Workout.Phase>()
        var t = 0
        for (s in w.steps) {
            val d = s.durationS ?: return null
            if (d <= 0) continue
            phases += split(s, d).map { (offset, ratio) -> Workout.Phase(t + offset, ratio.coerceIn(0.3, 2.0).round2(), note(s)) }
            t += d
        }
        if (phases.isEmpty() || t <= 0) return null
        // Merge neighbours with the same target so the step list stays short.
        val merged = phases.fold(mutableListOf<Workout.Phase>()) { acc, p ->
            val last = acc.lastOrNull()
            if (last != null && last.ftpRatio == p.ftpRatio && last.notes == p.notes) acc else acc.apply { add(p) }
        }
        val desc = listOf(w.description, if (w.author.isNotBlank()) tr("By {0}.", w.author) else "", tr("From {0}.", w.source))
            .filter { it.isNotBlank() }.joinToString(" ").take(600)
        return Workout(id = id, name = w.name.take(60), description = desc, duration = t, phases = merged)
    }

    /** Ramps become short steady steps (about 12 per ramp, at least 15 s each). */
    private fun split(s: OpenStep, d: Int): List<Pair<Int, Double>> {
        if (s.start == s.end || d < 30) return listOf(0 to (s.start + s.end) / 2)
        val n = (d / 15).coerceIn(2, 12)
        val len = d.toDouble() / n
        return (0 until n).map { i -> (i * len).roundToInt() to s.start + (s.end - s.start) * (i + 0.5) / n }
    }

    private fun note(s: OpenStep) = s.note.ifBlank {
        when (s.role) {
            StepRole.WARMUP -> tr("Warm up")
            StepRole.COOLDOWN -> tr("Cool down")
            StepRole.REST -> tr("Recover")
            StepRole.FREE -> tr("Free ride")
            else -> ""
        }
    }

    private fun Double.round2() = (this * 100).roundToInt() / 100.0
}
