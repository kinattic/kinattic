package app.fittrack.smarttrainer.workout

import app.fittrack.smarttrainer.ride.Activity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Turns a finished ride into a workout to ride again, a free ride as well as a workout. Where the trainer
 * held its target, the levels are the targets. Otherwise (a trainer that only reports, or a rider who did
 * something else) they are read from the measured power, as the steady stretches it falls into.
 */
object RideToWorkout {
    /** Null when the ride has no power to go by. [ftpW] is the FTP the workout will be ridden with, so the watts stay the same. */
    fun draft(ride: Activity, name: String, ftpW: Int): RideDraft? {
        val seconds = seconds(ride)
        if (seconds.none { it.powerW > 0 } || ftpW <= 0) return null
        val levels = if (followed(seconds)) targets(seconds, free = ride.workoutId == null) else measured(seconds, ftpW)
        val pieces = ArrayList<Pair<Int, Int>>()
        levels.forEach { (length, watts) ->
            val percent = (watts * 100.0 / ftpW).roundToInt().coerceIn(RideDraft.PERCENT)
            val last = pieces.lastOrNull()
            if (last?.second == percent) pieces[pieces.lastIndex] = last.first + length to percent else pieces += length to percent
        }
        var at = 0
        val phases = pieces.map { (length, percent) -> Workout.Phase(at, percent / 100.0).also { at += length } }
        // Repeats and ramps are found by their shape, so the editor shows a handful of steps.
        return RideDraft.from(Workout("ride", name, "", at, phases))
    }

    private class Second(val powerW: Int, val targetW: Int?)

    /** One reading for every second ridden: pauses are left out, and a late reading fills the seconds before it. */
    private fun seconds(ride: Activity): List<Second> {
        val out = ArrayList<Second>(ride.points.size)
        var ridden = 0L
        ride.points.forEachIndexed { i, p ->
            if (i > 0) (p.timeEpochMs - ride.points[i - 1].timeEpochMs).let { ridden += if (it > PAUSE_MS) 1000 else it.coerceAtLeast(0) }
            while (out.size <= ridden / 1000) out += Second(p.powerW, p.targetW)
        }
        return out
    }

    /** Whether the power went along with the target for most of the ride. Averaged, as a trainer takes a moment to get there. */
    private fun followed(s: List<Second>): Boolean {
        if (s.any { it.targetW == null }) return false
        val power = around(s.map { it.powerW })
        val target = around(s.map { it.targetW ?: 0 })
        return s.indices.count { abs(power[it] - target[it]) <= max(15.0, target[it] * 0.15) } * 2 >= s.size
    }

    /** The average of the half minute around each second. */
    private fun around(v: List<Int>): List<Double> {
        val sums = LongArray(v.size + 1)
        v.forEachIndexed { i, x -> sums[i + 1] = sums[i] + x }
        return v.indices.map { i ->
            val from = max(0, i - 15)
            val to = minOf(v.size, i + 16)
            (sums[to] - sums[from]).toDouble() / (to - from)
        }
    }

    private fun targets(s: List<Second>, free: Boolean): List<Pair<Int, Int>> {
        val runs = ArrayList<Pair<Int, Int>>()
        var from = 0
        for (i in 1..s.size) if (i == s.size || s[i].targetW != s[from].targetW) { runs += i - from to (s[from].targetW ?: 0); from = i }
        // Several taps on + or - pass through levels nobody meant to ride: they belong to where the taps ended.
        val shortest = if (free) 10 else 5
        val out = ArrayList<Pair<Int, Int>>()
        var passed = 0
        runs.forEach { (length, watts) ->
            if (length < shortest) passed += length else { out += passed + length to watts; passed = 0 }
        }
        if (passed > 0) out.lastOrNull()?.let { out[out.lastIndex] = it.first + passed to it.second } ?: out.add(passed to runs.last().second)
        return tidy(out, exact = !free)
    }

    /**
     * Moves the changes of level to round times. With [exact], a workout's own times are kept and only the
     * second they were recorded early or late goes.
     */
    private fun tidy(runs: List<Pair<Int, Int>>, exact: Boolean): List<Pair<Int, Int>> {
        var at = 0
        var before = 0
        return runs.mapNotNull { (length, watts) ->
            at += length
            val round = (at / 5.0).roundToInt() * 5
            val end = if (!exact || abs(round - at) <= 1) round else at
            (end - before).takeIf { it > 0 }?.let { before = end; it to watts }
        }.ifEmpty { runs }
    }

    /**
     * Steady stretches of measured power: from blocks of five seconds, the two neighbours that differ least
     * are joined until every remaining change is one that matters, longer stretches needing less of a difference.
     */
    private fun measured(s: List<Second>, ftpW: Int): List<Pair<Int, Int>> {
        class Stretch(var seconds: Int, var watts: Double)
        val all = s.chunked(5) { b -> Stretch(b.size, b.sumOf { it.powerW }.toDouble() / b.size) }.toMutableList()
        while (all.size > 1) {
            var best = 0
            var least = Double.MAX_VALUE
            for (i in 0 until all.size - 1) {
                val a = all[i]
                val b = all[i + 1]
                val apart = (a.watts - b.watts) / ftpW
                val cost = a.seconds.toDouble() * b.seconds / (a.seconds + b.seconds) * apart * apart
                if (cost < least) { least = cost; best = i }
            }
            if (least > MATTERS) break
            val a = all[best]
            val b = all.removeAt(best + 1)
            a.watts = (a.watts * a.seconds + b.watts * b.seconds) / (a.seconds + b.seconds)
            a.seconds += b.seconds
        }
        return all.map { it.seconds to it.watts.roundToInt() }
    }

    /** Readings further apart than this have a pause between them. */
    private const val PAUSE_MS = 5_000L
    /** Half a minute at 15 % of FTP more or less than what is around it. */
    private const val MATTERS = 30 * 0.15 * 0.15
}
