package app.fittrack.smarttrainer.workout

import kotlin.math.roundToInt

/** One step of a ride in the editor. Powers are whole percents of FTP. */
sealed interface RideStep {
    val seconds: Int
    /** Shown to the rider during the step. */
    val note: String

    /** The fixed-power pieces it is ridden as: length in seconds to percent of FTP. */
    fun pieces(): List<Pair<Int, Int>>

    data class Steady(override val seconds: Int, val percent: Int, override val note: String = "") : RideStep {
        override fun pieces() = listOf(seconds to percent)
    }

    /** [repeats] times hard then easy, the last easy part included. */
    data class Intervals(
        val repeats: Int,
        val hardSeconds: Int,
        val hardPercent: Int,
        val easySeconds: Int,
        val easyPercent: Int,
        override val note: String = "",
    ) : RideStep {
        override val seconds get() = repeats * (hardSeconds + easySeconds)
        override fun pieces() = List(repeats) { listOf(hardSeconds to hardPercent, easySeconds to easyPercent) }.flatten()
    }

    /** From one power to another in one-minute stairs, since a workout holds each target until the next. */
    data class Ramp(val minutes: Int, val fromPercent: Int, val toPercent: Int, override val note: String = "") : RideStep {
        override val seconds get() = minutes * 60
        override fun pieces() = List(minutes) { i ->
            60 to if (minutes == 1) fromPercent else (fromPercent + (toPercent - fromPercent) * i / (minutes - 1.0)).roundToInt()
        }
    }
}

/** A ride being written in the editor, and its way to and from a [Workout]. */
data class RideDraft(val name: String = "", val description: String = "", val steps: List<RideStep> = emptyList()) {
    val seconds: Int get() = steps.sumOf { it.seconds }

    /** Something every version of the app accepts: named, not empty and at most a day long. */
    val canSave: Boolean get() = name.isNotBlank() && seconds in 1..MAX_SECONDS &&
        steps.flatMap { it.pieces() }.let { p -> p.size <= MAX_PIECES && p.all { it.first > 0 } }

    /** The workout, or null while there is nothing to ride yet. */
    fun toWorkout(id: String): Workout? {
        var at = 0
        val phases = steps.flatMap { step ->
            step.pieces().mapIndexedNotNull { i, (length, percent) ->
                // On intervals the note belongs to every hard part, on a ramp to its start.
                val noted = if (step is RideStep.Intervals) i % 2 == 0 else i == 0
                if (length <= 0) null
                else Workout.Phase(at, percent / 100.0, if (noted) step.note.trim() else "").also { at += length }
            }
        }
        if (phases.isEmpty()) return null
        return Workout(id, name.trim(), description.trim(), at, phases)
    }

    companion object {
        const val MAX_SECONDS = 86_400
        private const val MAX_PIECES = 5000
        val PERCENT = 20..300
        const val MAX_REPEATS = 50

        /** What a new ride starts with, so there is something to change instead of an empty page. */
        fun starter(warmUp: String, coolDown: String) = RideDraft(
            steps = listOf(
                RideStep.Ramp(10, 45, 75, warmUp),
                RideStep.Intervals(4, 240, 100, 180, 55),
                RideStep.Ramp(5, 60, 40, coolDown),
            ),
        )

        /**
         * Reads a workout back into steps. Files only hold the fixed-power phases, so repeats and
         * ramps are recognised by their shape; whatever is found gives exactly the same phases again.
         */
        fun from(w: Workout): RideDraft {
            val pieces = w.phases.mapIndexed { i, p -> Piece(w.phaseEnd(i) - p.start, (p.ftpRatio * 100).roundToInt(), p.notes) }.filter { it.seconds > 0 }
            val steps = ArrayList<RideStep>()
            var i = 0
            while (i < pieces.size) {
                val a = pieces[i]
                val ramp = rampAt(pieces, i)
                val b = pieces.getOrNull(i + 1)
                var repeats = 0
                if (b != null && b.note.isEmpty() && a.percent != b.percent) {
                    while (true) {
                        val x = pieces.getOrNull(i + repeats * 2) ?: break
                        val y = pieces.getOrNull(i + repeats * 2 + 1) ?: break
                        if (x.seconds != a.seconds || x.percent != a.percent || x.note != a.note) break
                        if (y.seconds != b.seconds || y.percent != b.percent || y.note.isNotEmpty()) break
                        repeats++
                    }
                }
                when {
                    ramp != null -> { steps += ramp; i += ramp.minutes }
                    repeats >= 2 && b != null -> { steps += RideStep.Intervals(repeats, a.seconds, a.percent, b.seconds, b.percent, a.note); i += repeats * 2 }
                    else -> { steps += RideStep.Steady(a.seconds, a.percent, a.note); i++ }
                }
            }
            return RideDraft(w.name, w.description, steps)
        }

        private class Piece(val seconds: Int, val percent: Int, val note: String)

        /** The longest ramp of three minutes or more that starts at [from]. */
        private fun rampAt(p: List<Piece>, from: Int): RideStep.Ramp? {
            var end = from
            val up = (p.getOrNull(from + 1)?.percent ?: return null) > p[from].percent
            while (end < p.size && p[end].seconds == 60 && (end == from || (p[end].note.isEmpty() && p[end].percent != p[end - 1].percent && (p[end].percent > p[end - 1].percent) == up))) end++
            for (n in end - from downTo 3) {
                val ramp = RideStep.Ramp(n, p[from].percent, p[from + n - 1].percent, p[from].note)
                if (ramp.pieces().withIndex().all { (i, piece) -> piece.second == p[from + i].percent }) return ramp
            }
            return null
        }
    }
}
