package app.fittrack.run

import app.fittrack.content.MadeItems
import app.fittrack.content.Sections

/** How long a part of a run is: normally a time or a distance. A file may set both; the first one reached ends it. */
data class PartLength(val seconds: Int? = null, val meters: Double? = null) {
    /** Within what every version of the app reads. */
    val isValid: Boolean get() = (seconds != null || meters != null) &&
        (seconds == null || seconds in 1..RunDraft.MAX_SECONDS) && (meters == null || (meters > 0 && meters <= RunDraft.MAX_METERS))
}

/** One part of a run in the editor. */
sealed interface RunPart {
    /** The steps it is run as. Parts without a length yet are left out. */
    fun steps(): List<WorkoutStep>
    val isValid: Boolean

    data class Single(val kind: StepKind, val effort: Effort, val length: PartLength) : RunPart {
        override fun steps() = listOfNotNull(step(kind, effort, length))
        override val isValid get() = length.isValid
    }

    /** [times] times fast, with an easy part between them: none after the last, where the cool down follows. */
    data class Intervals(val times: Int, val fast: PartLength, val fastEffort: Effort, val easy: PartLength, val easyEffort: Effort) : RunPart {
        override fun steps() = List(times) { i ->
            listOfNotNull(
                if (i > 0) step(if (easyEffort == Effort.WALK) StepKind.WALK else StepKind.RECOVER, easyEffort, easy) else null,
                step(StepKind.RUN, fastEffort, fast),
            )
        }.flatten()
        override val isValid get() = fast.isValid && easy.isValid
    }

    companion object {
        private fun step(kind: StepKind, effort: Effort, length: PartLength): WorkoutStep? =
            if (length.isValid) WorkoutStep(kind, effort, length.seconds, length.meters) else null
    }
}

/** A run being written in the editor, and its way to and from a [RunWorkout]. */
data class RunDraft(val name: String = "", val description: String = "", val parts: List<RunPart> = emptyList()) {
    val steps: List<WorkoutStep> get() = parts.flatMap { it.steps() }

    /** Something every version of the app accepts. */
    val canSave: Boolean get() = name.isNotBlank() && parts.isNotEmpty() && parts.all { it.isValid } && !tooLong
    val tooLong: Boolean get() = steps.size > MAX_STEPS

    fun toWorkout(id: String): RunWorkout =
        steps.let { RunWorkout(id, name.trim(), description.trim(), OpenRunWorkouts.categoryOf(it), it) }

    companion object {
        const val MAX_SECONDS = 86_400
        const val MAX_METERS = 500_000.0
        const val MAX_STEPS = 500
        const val MAX_TIMES = 50

        /** What a new run starts with, so there is something to change instead of an empty page. */
        fun starter() = RunDraft(
            parts = listOf(
                RunPart.Single(StepKind.WARMUP, Effort.EASY, PartLength(600)),
                RunPart.Intervals(5, PartLength(180), Effort.INTERVAL, PartLength(120), Effort.RECOVERY),
                RunPart.Single(StepKind.COOLDOWN, Effort.EASY, PartLength(600)),
            ),
        )

        /**
         * Reads a run back into parts. Files only hold the single steps, so intervals are recognised
         * by their shape; whatever is found gives exactly the same steps again.
         */
        fun from(w: RunWorkout) = RunDraft(w.name, w.description, partsOf(w.steps))

        fun partsOf(steps: List<WorkoutStep>): List<RunPart> {
            val parts = ArrayList<RunPart>()
            var i = 0
            while (i < steps.size) {
                val fast = steps[i]
                val easy = steps.getOrNull(i + 1)
                var times = 1
                if (fast.kind == StepKind.RUN && easy != null && easy.kind == (if (easy.effort == Effort.WALK) StepKind.WALK else StepKind.RECOVER)) {
                    while (times < MAX_TIMES && steps.getOrNull(i + times * 2 - 1) == easy && steps.getOrNull(i + times * 2) == fast) times++
                }
                if (times >= 2 && easy != null) {
                    parts += RunPart.Intervals(times, fast.length(), fast.effort, easy.length(), easy.effort)
                    i += times * 2 - 1
                } else {
                    parts += RunPart.Single(fast.kind, fast.effort, fast.length())
                    i++
                }
            }
            return parts
        }

        private fun WorkoutStep.length() = PartLength(durationS, distanceM)
    }
}

/** A training plan being written in the editor. Runs that are new in it have an empty id until it is saved. */
data class PlanDraft(
    val name: String = "",
    val description: String = "",
    /** One of [LEVELS], another word from a file, or empty. Kept in English. */
    val level: String = "",
    val weeks: List<List<RunWorkout>> = listOf(emptyList()),
) {
    val runs: Int get() = weeks.sumOf { it.size }

    val canSave: Boolean get() = name.isNotBlank() && runs > 0 && weeks.size <= MAX_WEEKS && weeks.all { it.size <= MAX_RUNS_A_WEEK }

    /**
     * The plan under [id]. Progress is kept by the id of each run, so runs keep theirs however the
     * plan is changed, and new ones get one never used before ([stamp] differs on every save).
     */
    fun toPlan(id: String, stamp: String): TrainingPlan {
        var next = 0
        return TrainingPlan(
            id, name.trim(), description.trim(), level,
            weeks.map { w -> w.map { r -> if (r.id.isEmpty()) r.copy(id = "$id-$stamp-${++next}") else r } },
        )
    }

    companion object {
        const val MAX_WEEKS = 104
        const val MAX_RUNS_A_WEEK = 14
        val LEVELS = listOf("Beginner", "Intermediate", "Advanced")

        fun from(p: TrainingPlan) = PlanDraft(p.name, p.description, p.level, p.weeks)
    }
}

/** What a run comes to for this runner: the parts set by time turned into distance, and the other way round. */
data class RunEstimate(val seconds: Double, val meters: Double) {
    companion object {
        /** 5K time assumed until there is a run to go by. */
        const val DEFAULT_5K_S = 1800.0
        private const val WALK_S_PER_KM = 660.0

        fun paceSPerKm(effort: Effort, fiveKTimeS: Double?): Double = Paces.target(effort, fiveKTimeS ?: DEFAULT_5K_S) ?: WALK_S_PER_KM

        /** The shorter of the two when a step has both, as it ends at the first one reached. */
        fun of(step: WorkoutStep, fiveKTimeS: Double?): RunEstimate {
            val pace = paceSPerKm(step.effort, fiveKTimeS)
            val s = minOf(step.durationS?.toDouble() ?: Double.MAX_VALUE, step.distanceM?.let { it / 1000 * pace } ?: Double.MAX_VALUE)
            return RunEstimate(s, s / pace * 1000)
        }

        fun of(steps: List<WorkoutStep>, fiveKTimeS: Double?): RunEstimate =
            steps.map { of(it, fiveKTimeS) }.let { l -> RunEstimate(l.sumOf { it.seconds }, l.sumOf { it.meters }) }
    }
}

/** Runs and training plans written in the editors of the run settings. */
object MadeRuns {
    val runs = MadeItems("my-run-", Sections.RUN_WORKOUTS)
    val plans = MadeItems("my-plan-", Sections.RUN_PLANS)

    /** Runs from the editor that are in the lists, by name. */
    fun runList(): List<RunWorkout> = RunWorkouts.all.filter { runs.isMade(it.id) }.sortedBy { it.name.lowercase() }
    fun planList(): List<TrainingPlan> = Plans.all.filter { plans.isMade(it.id) }.sortedBy { it.name.lowercase() }

    /** A run or plan with its texts as they were typed, or null for one from elsewhere. */
    fun run(id: String): RunWorkout? = runs.original(id)?.let { o -> RunWorkouts.decode(o) { it } }
    fun plan(id: String): TrainingPlan? = plans.original(id)?.let { o -> Plans.decode(o) { it } }

    /** Installs [draft] as a new run, or as the next version of run [id]. Returns its id. */
    fun save(draft: RunDraft, id: String? = null, nowMs: Long = System.currentTimeMillis()): String =
        runs.save(id, draft.name.trim(), draft.description.trim(), nowMs) { RunWorkouts.encode(draft.toWorkout(it)) }

    fun save(draft: PlanDraft, id: String? = null, nowMs: Long = System.currentTimeMillis()): String =
        plans.save(id, draft.name.trim(), draft.description.trim(), nowMs) { Plans.encode(draft.toPlan(it, nowMs.toString(36))) }
}
