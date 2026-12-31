package app.fittrack.planner.android

import app.fittrack.plugin.DataKind
import app.fittrack.planner.PlanIdea
import app.fittrack.planner.ModelOption
import app.fittrack.planner.PlanContent
import app.fittrack.content.ContentKind
import app.fittrack.content.BringsContent
import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.plugin.Capability
import app.fittrack.plugin.CardNumbers
import app.fittrack.plugin.CardStat
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginRole
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.Record
import app.fittrack.plugin.SourcePlugin
import app.fittrack.plugin.TabPlace
import app.fittrack.plugin.tr
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * The AI assistant as a plugin like the others. Its [controller] is there before any plugin is attached, because
 * the host hands its provider to them for quick imports.
 */
class PlannerPlugin(val controller: PlannerController) : SourcePlugin, BringsContent {
    override val manifest = PluginManifest(
        id = PlannerController.ID,
        name = tr("AI assistant"),
        version = VERSION,
        description = tr("Workouts, meals and plans made by an AI provider of your choice, based on your data."),
        roles = setOf(PluginRole.TOOL),
        look = PluginLook("sparkle", light = "#2B5BE0", dark = "#4F7CFF"),
        produces = emptySet(),
        capabilities = setOf(Capability.NETWORK),
        reads = DataKind.all,
        title = tr("Assistant"),
        brings = tr("The Assistant tab: ask for workouts, meals and plans based on your data"),
        tab = TabPlace("PLANNER", tr("Assistant"), "sparkle", place = TabPlace.HISTORY + 10),
    )

    override fun status(records: List<Record>) =
        if (controller.connected.value.isEmpty()) PluginStatus(PluginStatus.State.NEEDED, tr("Connect your AI provider in the settings of the Assistant tab"))
        else PluginStatus(PluginStatus.State.READY, controller.settings.value.provider.label)

    override fun homeNumbers(records: List<Record>, nowMs: Long): CardNumbers {
        val today = LocalDate.now().toString()
        val plan = controller.plans.value.sortedByDescending { it.createdEpochMs }.firstOrNull { p -> p.days.any { it.date == today } }
        val now = plan?.days?.firstOrNull { it.date == today }?.items?.filter { it.kind in workouts }
        return CardNumbers(
            listOf(
                CardStat(tr("Workouts today"), now?.size?.toString()),
                CardStat(tr("Time"), now?.sumOf { it.durationMin ?: 0 }?.toString(), "min"),
                CardStat(tr("Days left"), plan?.days?.count { it.date >= today }?.toString()),
            ),
        )
    }

    override val changes: Flow<Any?> get() = controller.plans
    override val contentKinds get() = listOf(
        ContentKind(PlanContent.section, tr("Weekly plans")),
        ContentKind(ModelOption.section, tr("AI models")),
        ContentKind(PlanIdea.section, tr("Example requests")),
    )

    override val options get() = controller.options
    override val dataFolders get() = PlannerController.dataFolders

    override fun attach(context: PluginContext) = Unit
    override fun detach() = Unit

    private companion object {
        const val VERSION = "1"
        val workouts = setOf(PlanItemType.RIDE, PlanItemType.RUN, PlanItemType.STRENGTH, PlanItemType.SPORT, PlanItemType.CARDIO)
    }
}
