package app.fittrack.smarttrainer.android

import android.content.Context
import app.fittrack.plugin.plan.PlanAction
import app.fittrack.plugin.plan.PlanHost
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.plugin.plan.PlanOf
import app.fittrack.plugin.plan.PlanSupport
import app.fittrack.plugin.plan.PlannerCapability
import app.fittrack.plugin.plan.RidePhase
import app.fittrack.plugin.tr
import app.fittrack.smarttrainer.workout.Workout
import kotlin.math.roundToInt

/** Ride workouts in the assistant's plans: what the trainer can do, and riding or saving a planned ride. */
internal class RidePlans(private val context: Context, private val controller: () -> SmartTrainerController) : PlanSupport {
    override val planKind = PlanItemType.RIDE

    override fun planCapability() = PlannerCapability(
        PlanItemType.RIDE,
        "Indoor smart trainer in ERG mode: the app runs ride workouts and sets the trainer's power for each phase.",
        facts = listOf("Rider FTP: ${controller().rideSettings().ftpW} W (targets are % of this)"),
    )

    private fun ride(plan: PlanOf, ref: String): Workout? =
        Workout.section.read(plan.preview).firstOrNull { it.id == ref } ?: Workout.section.find(Workout.currentId(ref))

    override fun expandPlanned(item: PlanItem, plan: PlanOf): PlanItem? = ride(plan, item.ref ?: return null)?.let { w ->
        item.copy(
            title = item.title.ifBlank { w.name },
            durationMin = w.duration / 60,
            phases = w.phases.mapIndexed { n, ph -> RidePhase((w.phaseEnd(n) - ph.start) / 60.0, ph.ftpRatio * 100, ph.notes) },
        )
    }

    private fun start(w: Workout, host: PlanHost) {
        controller().startRide(w)
        host.openTab(SmartTrainerPlugin.ID)
    }

    override fun planActions(item: PlanItem, plan: PlanOf, host: PlanHost): List<PlanAction> {
        item.ref?.let { ref -> ride(plan, ref) }?.let { w ->
            return listOf(
                PlanAction(tr("Ride now"), primary = true) { host.ensureInstalled(item); start(w, host); null },
                PlanAction(tr("Save to Ride")) { host.ensureInstalled(item); tr("Saved \"{0}\" to your ride workouts", w.name) },
            )
        }
        val w = toWorkout(item, plan) ?: return emptyList()
        fun save() { WorkoutLibrary(context).save(w); host.listsChanged() }
        return listOf(
            PlanAction(tr("Ride now"), primary = true) { save(); start(w, host); null },
            PlanAction(tr("Save to Ride")) { save(); tr("Saved \"{0}\" to your ride workouts", w.name) },
        )
    }

    /** A ride from the item's own phases, when the plan wrote one instead of pointing at a workout. */
    private fun toWorkout(item: PlanItem, plan: PlanOf): Workout? {
        var t = 0
        val phases = item.phases.mapNotNull { ph ->
            val len = (ph.minutes * 60).roundToInt()
            if (len < 1) return@mapNotNull null
            Workout.Phase(start = t, ftpRatio = ph.ftpPercent / 100.0, notes = ph.notes).also { t += len }
        }
        if (phases.isEmpty()) return null
        val id = "ai-" + plan.id.take(8) + "-" + (item.title + item.phases.hashCode()).hashCode().toUInt().toString(36)
        return Workout(id = id, name = item.title.ifBlank { tr("AI ride") }, description = item.notes, duration = t, phases = phases)
    }
}
