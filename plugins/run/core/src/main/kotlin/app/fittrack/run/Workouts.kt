package app.fittrack.run


import app.fittrack.content.ContentSection
import app.fittrack.content.Sections
import app.fittrack.content.ShareFile
import app.fittrack.content.jsonOf
import app.fittrack.content.number
import app.fittrack.content.objects
import app.fittrack.content.str
import app.fittrack.content.whole
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.pow

/** Structured runs from the content packs (the standard ones are external-packs/standard/runs-standard.json). */
object RunWorkouts {
    val section = ContentSection(Sections.RUN_WORKOUTS, RunWorkout::id) { o, p -> decode(o, p.pack::text) }

    /** [text] turns a name or description into the app's language. */
    internal fun decode(o: JsonObject, text: (String) -> String): RunWorkout? {
        val steps = o.objects("steps").take(500).map { s ->
            WorkoutStep(
                kind = StepKind.entries.firstOrNull { it.name == s.str("kind") } ?: return null,
                effort = Effort.entries.firstOrNull { it.name == s.str("effort") } ?: return null,
                durationS = s.whole("durationS")?.takeIf { it in 1..86_400 },
                distanceM = s.number("distanceM")?.takeIf { it > 0 && it <= 500_000 },
            )
        }
        if (steps.isEmpty()) return null
        return RunWorkout(
            id = o.str("id") ?: return null,
            name = text(o.str("name") ?: return null),
            description = o.str("description", 2000)?.let(text).orEmpty(),
            category = o.str("category", 40) ?: "Easy",
            steps = steps,
        )
    }

    internal fun encode(w: RunWorkout) = jsonOf(
        "id" to JsonPrimitive(w.id), "name" to JsonPrimitive(w.name), "description" to JsonPrimitive(w.description), "category" to JsonPrimitive(w.category),
        "steps" to JsonArray(w.steps.map { s ->
            jsonOf("kind" to JsonPrimitive(s.kind.name), "effort" to JsonPrimitive(s.effort.name), "durationS" to s.durationS?.let(::JsonPrimitive), "distanceM" to s.distanceM?.let(::JsonPrimitive))
        }),
    )

    val all: List<RunWorkout> get() = section.items

    operator fun get(id: String): RunWorkout? = section.find(id) ?: Plans.workout(id)

    /** Adds a run to a file to share: one from a pack as it is, a saved one or a day of a plan as the user's own. */
    fun share(file: ShareFile, w: RunWorkout, own: Boolean): String =
        section.addTo(file, w.id, if (own || section.find(w.id) == null) encode(w) else null)
}

/** A multi-week plan: a list of weeks, each with its runs. */
data class TrainingPlan(
    val id: String,
    val name: String,
    val description: String,
    val level: String,
    val weeks: List<List<RunWorkout>>,
) {
    val workouts: List<RunWorkout> get() = weeks.flatten()
}

/** Training plans from the content packs (the standard ones are external-packs/standard/run-plans-standard.json). */
object Plans {
    val section = ContentSection(Sections.RUN_PLANS, TrainingPlan::id) { o, p -> decode(o, p.pack::text) }

    internal fun decode(o: JsonObject, text: (String) -> String): TrainingPlan? {
        val weeks = (o["weeks"] as? JsonArray)?.take(PlanDraft.MAX_WEEKS)?.map { w ->
            (w as? JsonArray).orEmpty().take(PlanDraft.MAX_RUNS_A_WEEK).map { d -> RunWorkouts.decode(d as JsonObject, text) ?: return null }
        }.orEmpty()
        if (weeks.all { it.isEmpty() }) return null
        return TrainingPlan(
            id = o.str("id") ?: return null,
            name = text(o.str("name") ?: return null),
            description = o.str("description", 2000)?.let(text).orEmpty(),
            level = o.str("level", 40)?.let(text).orEmpty(),
            weeks = weeks,
        ).takeIf { plan -> plan.workouts.map { it.id }.let { it.size == it.toSet().size } } // progress is kept by workout id
    }

    internal fun encode(p: TrainingPlan) = jsonOf(
        "id" to JsonPrimitive(p.id), "name" to JsonPrimitive(p.name), "description" to JsonPrimitive(p.description), "level" to JsonPrimitive(p.level),
        "weeks" to JsonArray(p.weeks.map { w -> JsonArray(w.map(RunWorkouts::encode)) }),
    )

    val all: List<TrainingPlan> get() = section.items

    /** A plan by id, also when its pack is turned off, so a plan in progress carries on. */
    operator fun get(id: String): TrainingPlan? = section.find(id)

    fun workout(id: String): RunWorkout? = all.asSequence().flatMap { it.workouts }.firstOrNull { it.id == id }

    /** The first workout of [plan] not yet done, or null when the plan is complete. */
    fun next(plan: TrainingPlan, done: Set<String>): RunWorkout? = plan.workouts.firstOrNull { it.id !in done }

    /** Adds a plan to a file to share: one from a pack as it is, one from the plan editor as the user's own. */
    fun share(file: ShareFile, plan: TrainingPlan, own: Boolean = false): String = section.addTo(file, plan.id, if (own) encode(plan) else null)
}

/**
 * Target paces from the runner's fitness, measured as an equivalent 5K time from recent best
 * efforts (Riegel's formula, T2 = T1 x (D2/D1)^1.06).
 */
object Paces {
    fun riegel(timeS: Double, fromM: Double, toM: Double): Double = timeS * (toM / fromM).pow(1.06)

    /** Equivalent 5K time from best efforts of 1K or longer in runs since [sinceMs]. */
    fun fiveKTimeS(runs: List<CompletedRun>, sinceMs: Long): Double? =
        runs.filter { it.startMs >= sinceMs }
            .flatMap { it.bestEfforts }
            .filter { it.distanceM >= 1000 }
            .minOfOrNull { riegel(it.durationS, it.distanceM, 5000.0) }

    /** Seconds per km for an effort, or null for walking or with no fitness estimate. */
    fun target(effort: Effort, fiveKTimeS: Double?): Double? {
        if (fiveKTimeS == null || effort == Effort.WALK) return null
        return fiveKTimeS / 5.0 * effort.factorOf5k
    }
}

/** Fastest time for each standard distance over all runs. */
object PersonalRecords {
    data class Pr(val effort: BestEffort, val runId: String, val dateMs: Long)

    fun of(runs: List<CompletedRun>): List<Pr> =
        BestEfforts.section.items.sortedBy { it.meters }.mapNotNull { d ->
            // By distance: the name a run was saved with changes with the language and with the file.
            runs.flatMap { r -> r.bestEfforts.filter { it.distanceM == d.meters }.map { Pr(it.copy(name = d.name), r.id, r.startMs) } }.minByOrNull { it.effort.durationS }
        }

    /** Names of efforts in [run] that beat every earlier run. */
    fun newIn(run: CompletedRun, earlier: List<CompletedRun>): List<String> {
        val before = of(earlier.filter { it.startMs < run.startMs && it.id != run.id }).associateBy { it.effort.distanceM }
        return run.bestEfforts.filter { e -> before[e.distanceM]?.let { e.durationS < it.effort.durationS } ?: earlier.isNotEmpty() }.map { it.name }
    }
}
