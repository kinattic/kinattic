package app.fittrack.homegym.workout

import kotlin.math.roundToInt

/** The rest between the last set of one exercise and the first set of the next, averaged when it came up [times] times (circuits). */
data class ExerciseRest(val from: String, val to: String, val restS: Int, val times: Int = 1)

/**
 * How long the rests of a finished workout were, from the moments its sets were ticked off. A set is
 * ticked when it is done, so the time until the next tick is the rest plus that next set. The set is
 * taken off: its own time for timed sets, else [SECONDS_PER_REP] per repetition.
 */
data class RestTimes(
    /** One entry per change of exercise, in the order they were done; the same change again adds to its entry. */
    val betweenExercises: List<ExerciseRest>,
    /** Average rest between two sets of the same exercise; null when there was none. */
    val betweenSetsS: Int?,
) {
    /** All the rest between exercises together. */
    val exercisesTotalS: Int get() = betweenExercises.sumOf { it.restS * it.times }
    val exercisesAverageS: Int?
        get() = betweenExercises.takeIf { it.isNotEmpty() }?.let { exercisesTotalS.toDouble() / it.sumOf { r -> r.times } }?.roundToInt()

    companion object {
        /** Lifting and lowering at a normal pace. */
        const val SECONDS_PER_REP = 3

        private class Done(val exerciseId: String, val name: String, val atMs: Long, val setS: Int)

        fun of(w: CompletedWorkout): RestTimes {
            // In the order they were done, which is not the order of the list when exercises alternate.
            val sets = w.exercises.flatMap { e ->
                e.sets.mapNotNull { s -> s.completedAtMs?.let { Done(e.exerciseId, e.name, it, s.durationS ?: ((s.reps ?: 0) * SECONDS_PER_REP)) } }
            }.sortedBy { it.atMs }
            val exercises = LinkedHashMap<Pair<String, String>, MutableList<Int>>()
            val same = mutableListOf<Int>()
            sets.zipWithNext { a, b ->
                val rest = ((b.atMs - a.atMs) / 1000).toInt() - b.setS
                // Ticked sooner than the set takes: several sets ticked off together afterwards, which says nothing about rest.
                if (rest > 0) (if (a.exerciseId == b.exerciseId) same else exercises.getOrPut(a.name to b.name) { mutableListOf() }) += rest
            }
            return RestTimes(
                exercises.map { (names, rests) -> ExerciseRest(names.first, names.second, rests.average().roundToInt(), rests.size) },
                same.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            )
        }
    }
}
