package app.fittrack.phone.android

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.EnergySource
import app.fittrack.shared.health.HealthExercise
import app.fittrack.shared.health.WatchMinute
import kotlin.math.abs

/** What the step counter showed at one moment. It counts from when the phone was started, for the [boot]th time. */
data class CounterMark(val boot: Int, val total: Long, val atMs: Long) {
    fun encode() = "$boot,$total,$atMs"

    companion object {
        fun decode(text: String?): CounterMark? {
            val p = text?.trim()?.split(',')?.map { it.toLongOrNull() ?: return null } ?: return null
            return if (p.size == 3) CounterMark(p[0].toInt(), p[1], p[2]) else null
        }
    }
}

/** Puts what the counter grew by into the minutes the steps were taken in. */
object StepMinutes {
    /** Steps from longer ago than this were not seen by the app at all, so nobody knows when they were. */
    private const val FORGOTTEN_MS = 24 * 3_600_000L
    private const val USUAL_PER_MINUTE = 100
    /** What a phone may hold back before it tells. More than this in one go came together over a longer time. */
    private const val HELD_BACK = 600L

    /** Steps between [from] and [to] by the second their minute began. [bootMs] is when the phone was last started. */
    fun between(from: CounterMark, to: CounterMark, bootMs: Long): Map<Long, Int> {
        val restarted = from.boot != to.boot || to.total < from.total
        val steps = if (restarted) to.total else to.total - from.total
        val since = if (restarted) maxOf(from.atMs, bootMs) else from.atMs
        if (steps <= 0 || to.atMs <= from.atMs || to.atMs - from.atMs > FORGOTTEN_MS) return emptyMap()
        val last = minuteOf(to.atMs)
        val passed = ((last - minuteOf(minOf(since, to.atMs))) / 60 + 1).toInt()
        // Somebody who stood still for an hour walked just before the counter spoke up, not slowly all along.
        val spread = if (steps <= HELD_BACK) minOf(passed, ((steps + USUAL_PER_MINUTE - 1) / USUAL_PER_MINUTE).toInt()) else passed
        return (0 until spread).associate { i -> last - 60L * (spread - 1 - i) to (steps * (i + 1) / spread - steps * i / spread).toInt() }.filterValues { it > 0 }
    }

    private fun minuteOf(ms: Long) = Math.floorDiv(ms, 60_000L) * 60
}

/** Finds the walks in a day's minutes, and what they took. */
object Walks {
    /** Steps in a minute from which on somebody is walking somewhere, not about the house. */
    const val WALKING_PER_MINUTE = 60
    private const val RUNNING_PER_MINUTE = 140
    private const val SHORTEST_MIN = 10
    /** A traffic light or a chat does not end a walk. */
    private const val PAUSE_MIN = 3
    private const val MOVING_SHARE = 0.7
    /** So long after the last step a walk is over. The phone hands its steps over up to five minutes late. */
    const val SETTLED_S = 10 * 60L

    private const val DEFAULT_HEIGHT_CM = 170.0
    private const val DEFAULT_WEIGHT_KG = 70.0

    /** Metres of [steps] taken in one minute: a step is about 0.41 of the height walking, and 0.65 running. */
    fun distanceM(steps: Int, heightCm: Double?): Double = steps * (heightCm ?: DEFAULT_HEIGHT_CM) / 100 * if (steps >= RUNNING_PER_MINUTE) 0.65 else 0.414

    /** [minutes] in their order. Walks that may still go on at [nowS] are left out. */
    fun find(minutes: List<WatchMinute>, nowS: Long, weightKg: (atMs: Long) -> Double?): List<HealthExercise> {
        val stretches = ArrayList<MutableList<WatchMinute>>()
        for (m in minutes) if (m.steps >= WALKING_PER_MINUTE) {
            val open = stretches.lastOrNull()
            if (open != null && m.time - open.last().time <= (PAUSE_MIN + 1) * 60L) open += m else stretches += mutableListOf(m)
        }
        return stretches.mapNotNull { moving ->
            val start = moving.first().time
            val end = moving.last().time + 60
            val length = (end - start) / 60
            if (length < SHORTEST_MIN || moving.size < length * MOVING_SHARE || end + SETTLED_S > nowS) return@mapNotNull null
            val all = minutes.filter { it.time in start until end }
            val metres = all.sumOf { it.distanceM }
            val running = moving.map { it.steps }.average() >= RUNNING_PER_MINUTE
            HealthExercise(
                id = start.toString(), type = if (running) ActivityType.RUNNING else ActivityType.WALKING, title = if (running) "Run" else "Walk",
                startEpochMs = start * 1000, endEpochMs = end * 1000, activeSeconds = moving.size * 60L,
                // On top of resting, per kg and km: the ACSM equations the Run tab uses as well.
                activeKcal = (weightKg(end * 1000) ?: DEFAULT_WEIGHT_KG) * metres / 1000 * if (running) 1.0 else 0.5,
                distanceM = metres, steps = all.sumOf { it.steps }.toLong(),
                tags = mapOf(EnergySource.TAG to EnergySource.ESTIMATE),
            )
        }
    }
}

/** A day on which the watch was only worn at times. */
object StepsTogether {
    /** The watch was worn within this time of anything it measured. Rather too few steps than the same ones twice. */
    private const val WORN_MS = 15 * 60_000L

    /**
     * What a watch counted that day and what the phone counted while it was not worn. [worn] are the times (ms) the
     * watch measured anything, in order. Null when one of the two alone says it all.
     */
    fun of(watchSteps: Long, worn: List<Long>, phone: List<WatchMinute>): Long? {
        if (watchSteps <= 0 || worn.isEmpty()) return null
        val alone = phone.sumOf { m ->
            val t = m.time * 1000
            val i = worn.binarySearch(t).let { if (it < 0) -it - 1 else it }
            val near = listOfNotNull(worn.getOrNull(i - 1), worn.getOrNull(i)).minOf { abs(it - t) }
            if (near > WORN_MS) m.steps else 0
        }
        return if (alone > 0) watchSteps + alone else null
    }
}
