package app.fittrack.plugin.plan

import app.fittrack.content.ContentPack
import app.fittrack.content.ShareFile
import kotlinx.serialization.json.JsonObject

/** What a plugin sees of a plan: its id and title, and the workouts, routines, foods and meals the AI wrote for it. */
class PlanOf(val id: String, val title: String, val content: Map<String, List<JsonObject>>) {
    /** The plan's own content as a pack that is read but not installed. */
    val preview: ContentPack by lazy { ContentPack(id = "plan-preview", name = title.ifBlank { "plan" }, content = content) }
}

/** What the app does for a plugin's plan actions. */
interface PlanHost {
    /** Adds the plan's own content to the lists when [item] points into it; nothing for items that point at the lists. */
    fun ensureInstalled(item: PlanItem)

    /** Shows the plugin's tab. */
    fun openTab(pluginId: String)

    /** Shows the plugin's tab with the workout going on there. */
    fun openOngoing(pluginId: String)

    /** The plugin's lists changed (a workout was saved), for pages that show them. */
    fun listsChanged()
}

/**
 * A built-in plugin that carries out one kind of plan item: it tells the assistant what it can do, fills planned
 * items in from what they point at, and turns them into its own workouts or meals. The app keeps nothing of this per
 * plugin, so a plugin brings its own words and actions.
 */
interface PlanSupport {
    val planKind: PlanItemType

    /** What to tell the assistant, with the ids it may use. */
    fun planCapability(): PlannerCapability?

    /** [item] filled in from what it points at, or null to show it as planned. */
    fun expandPlanned(item: PlanItem, plan: PlanOf): PlanItem?

    /** What the person can do with [item]. Empty when there is nothing to start or log. */
    fun planActions(item: PlanItem, plan: PlanOf, host: PlanHost): List<PlanAction>

    /** Puts what [id] names (an exercise, a food) in [file] when it is the person's own, and returns the id to use. */
    fun shareRef(id: String, file: ShareFile): String? = null
}
