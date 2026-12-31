package app.fittrack.homegym.android

import app.fittrack.content.ShareFile
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.RoutineContent
import app.fittrack.homegym.workout.RoutineExercise
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.plugin.plan.PlanAction
import app.fittrack.plugin.plan.PlanExercise
import app.fittrack.plugin.plan.PlanHost
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.plugin.plan.PlanOf
import app.fittrack.plugin.plan.PlanSupport
import app.fittrack.plugin.plan.PlannerCapability
import app.fittrack.plugin.tr

/** Strength routines in the assistant's plans: the person's routines and exercises, and starting or saving one. */
internal class GymPlans(private val controller: () -> GymController) : PlanSupport {
    override val planKind = PlanItemType.STRENGTH

    override fun planCapability(): PlannerCapability {
        val gym = controller()
        return PlannerCapability(
            PlanItemType.STRENGTH,
            "Home gym: the app runs strength routines with sets, reps, weights and rest timers.",
            facts = listOfNotNull(
                "Person's weight unit: ${gym.settings.value.unit.label}",
                gym.routines.value.take(15).takeIf { it.isNotEmpty() }
                    ?.joinToString("; ", "Routines the person already has (may be used as ref): ") { "${it.id} = ${it.name}" },
            ),
            vocabulary = gym.catalog.value.all.map { "${it.id} = ${it.name} (${it.equipment.label}, ${it.muscle.label})" },
        )
    }

    private fun routine(plan: PlanOf, ref: String): Routine? =
        RoutineContent.section.read(plan.preview).firstOrNull { it.id == ref } ?: controller().routines.value.firstOrNull { it.id == ref }

    private fun exerciseName(plan: PlanOf, id: String): String =
        controller().catalog.value[id]?.name ?: ExerciseCatalog.section.read(plan.preview).firstOrNull { it.id == id }?.name ?: id

    override fun expandPlanned(item: PlanItem, plan: PlanOf): PlanItem? = routine(plan, item.ref ?: return null)?.let { r ->
        item.copy(
            title = item.title.ifBlank { r.name },
            exercises = r.exercises.map { e ->
                val first = e.sets.firstOrNull()
                PlanExercise(e.exerciseId, exerciseName(plan, e.exerciseId), e.sets.size, first?.reps, first?.weightKg, first?.durationS, e.restSeconds)
            },
        )
    }

    override fun planActions(item: PlanItem, plan: PlanOf, host: PlanHost): List<PlanAction> {
        val gym = controller()
        item.ref?.let { ref -> routine(plan, ref) }?.let { r ->
            return listOf(
                PlanAction(tr("Start"), primary = true) {
                    if (gym.active.value != null) return@PlanAction tr("Finish the workout in progress first")
                    // Installing first brings any new exercises the routine uses.
                    host.ensureInstalled(item)
                    gym.startRoutine(r)
                    host.openOngoing(HomeGymPlugin.ID)
                    tr("Started \"{0}\"{1}", r.name, "")
                },
                PlanAction(tr("Save routine")) { host.ensureInstalled(item); tr("Saved routine \"{0}\"{1}", r.name, "") },
            )
        }
        val (routine, skipped) = toRoutine(item) ?: return emptyList()
        val note = if (skipped > 0) (if (skipped > 1) tr(" ({0} unknown exercises left out)", skipped) else tr(" ({0} unknown exercise left out)", skipped)) else ""
        return listOf(
            PlanAction(tr("Start"), primary = true) {
                if (gym.active.value != null) return@PlanAction tr("Finish the workout in progress first")
                gym.saveRoutine(routine)
                gym.startRoutine(routine)
                host.openOngoing(HomeGymPlugin.ID)
                tr("Started \"{0}\"{1}", routine.name, note)
            },
            PlanAction(tr("Save routine")) { gym.saveRoutine(routine); tr("Saved routine \"{0}\"{1}", routine.name, note) },
        )
    }

    /** A routine from the item's own exercises, with how many of them the catalog does not know. */
    private fun toRoutine(item: PlanItem): Pair<Routine, Int>? {
        val gym = controller()
        val catalog = gym.catalog.value
        var skipped = 0
        val exercises = item.exercises.mapNotNull { e ->
            val ex = catalog[e.exerciseId] ?: catalog.all.firstOrNull { it.name.equals(e.name.trim(), ignoreCase = true) }
            if (ex == null) { skipped++; return@mapNotNull null }
            RoutineExercise(
                exerciseId = ex.id,
                restSeconds = e.restSeconds,
                sets = List(e.sets) { SetEntry(weightKg = e.weightKg, reps = e.reps, durationS = e.durationS) },
            )
        }
        if (exercises.isEmpty()) return null
        return gym.newRoutine(item.title.ifBlank { tr("AI workout") }).copy(exercises = exercises, notes = item.notes) to skipped
    }

    override fun shareRef(id: String, file: ShareFile): String? = controller().catalog.value[id]?.let { ExerciseCatalog.share(file, it) }
}
