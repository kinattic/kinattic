package app.fittrack.run.android

import app.fittrack.plugin.plan.PlanAction
import app.fittrack.plugin.plan.PlanHost
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.plugin.plan.PlanOf
import app.fittrack.plugin.plan.PlanSupport
import app.fittrack.plugin.plan.PlannerCapability
import app.fittrack.plugin.tr
import app.fittrack.run.RunWorkout
import app.fittrack.run.RunWorkouts

/** Runs in the assistant's plans: the runs it may use, and opening a planned run on the Run tab. */
internal class RunPlans(private val controller: () -> RunController) : PlanSupport {
    override val planKind = PlanItemType.RUN

    override fun planCapability() = PlannerCapability(
        PlanItemType.RUN,
        "Running: the app guides structured runs outdoors or on a treadmill, with pace targets from the person's own paces.",
        facts = listOf("Runs the app already has may be used as ref, or write new ones in runWorkouts."),
        vocabulary = RunWorkouts.all.map { "${it.id} = ${it.name} (${it.category})" },
    )

    /** The run [item] stands for, if it is one. */
    fun runOf(item: PlanItem, plan: PlanOf): RunWorkout? = item.ref?.takeIf { item.kind == PlanItemType.RUN }?.let { ref ->
        RunWorkouts.section.read(plan.preview).firstOrNull { it.id == ref } ?: RunWorkouts[ref]
    }

    override fun expandPlanned(item: PlanItem, plan: PlanOf): PlanItem? = runOf(item, plan)?.let { r ->
        val timed = r.steps.all { it.durationS != null }
        item.copy(
            title = item.title.ifBlank { r.name },
            durationMin = if (timed) r.steps.sumOf { it.durationS ?: 0 } / 60 else item.durationMin,
            notes = item.notes.ifBlank { r.description },
        )
    }

    override fun planActions(item: PlanItem, plan: PlanOf, host: PlanHost): List<PlanAction> {
        val r = runOf(item, plan) ?: return emptyList()
        return listOf(PlanAction(tr("Open in Run"), primary = true) {
            host.ensureInstalled(item)
            controller().wanted.value = WantedRun(r, start = false)
            host.openTab(RunPlugin.ID)
            null
        })
    }
}
