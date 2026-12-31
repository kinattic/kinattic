package app.fittrack.app

import app.fittrack.content.ContentException
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.ShareFile
import app.fittrack.planner.Plan
import app.fittrack.planner.PlanContent
import app.fittrack.planner.PlanReply
import app.fittrack.planner.android.ui.PlanActions
import app.fittrack.plugin.SourcePlugin
import app.fittrack.plugin.latestWeightKg
import app.fittrack.plugin.plan.PlanAction
import app.fittrack.plugin.plan.PlanHost
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.plugin.plan.PlanOf
import app.fittrack.plugin.plan.PlanSupport
import app.fittrack.plugin.plan.PlannerCapability
import app.fittrack.plugin.tr
import app.fittrack.app.plugins.LiveSports
import app.fittrack.insights.ManualActivity
import app.fittrack.pluginkit.Effort
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.SportPlugin
import app.fittrack.pluginkit.SportSession
import app.fittrack.pluginkit.number
import kotlin.math.roundToInt

/**
 * Connects the AI planner to the plugins: tells it what each plugin can run (with the ids it understands), and turns
 * planned items back into rides, routines and meals. Built-in plugins answer for their own kind of item
 * ([PlanSupport]); sports installed from files are handled here.
 */
class PlannerBridge(private val app: FitTrackApp) {
    private val SourcePlugin.id get() = manifest.id

    /** The plugins that carry out plan items, leaving out any that could not start. */
    private fun supports(): List<Pair<String, PlanSupport>> =
        app.plugins.filter { it is PlanSupport && it.id !in app.failedPlugins }.map { it.id to it as PlanSupport }

    private fun supportFor(kind: PlanItemType) = supports().firstOrNull { it.second.planKind == kind }

    fun capabilities(): List<PlannerCapability> {
        val own = supports().filter { (id, _) -> app.isOn(id) }.mapNotNull { (_, s) -> s.planCapability() }
        val sports = plannable().takeIf { it.isNotEmpty() }?.let { sports ->
            PlannerCapability(PlanItemType.SPORT, "Sports the person installed: the app times them live and works out their calories.", vocabulary = sports.map(::describe))
        }
        return (own + listOfNotNull(sports)).sortedBy { it.type.ordinal }
    }

    /** Installed sports whose files say how to plan them. */
    private fun plannable(): List<SportPlugin> = InstalledPlugins.sports.items.filter { it.spec.plan != null }

    private fun describe(s: SportPlugin): String {
        val plan = s.spec.plan!!
        val questions = s.spec.inputs.filter { it.live }.joinToString("; ") { i ->
            "${i.key} (${i.label}): " + if (i.options.isNotEmpty()) i.options.joinToString(", ") { "${it.id} = ${it.label}" } else "${i.min} to ${i.max} ${i.unit}".trim()
        }
        return "${s.id} = ${s.spec.name}. ${plan.about} Usually ${plan.minutes} min." + if (questions.isEmpty()) "" else " Questions: $questions"
    }

    /** Also one that is only in the plan because someone else has it: then it is null. */
    private fun sport(ref: String): SportPlugin? = InstalledPlugins.sports.items.firstOrNull { it.id == ref }

    private fun effortOf(item: PlanItem) = Effort.entries.firstOrNull { it.name.equals(item.effort?.trim(), ignoreCase = true) } ?: Effort.MODERATE

    /** The answers in the plan that the sport's questions allow. */
    private fun answersOf(item: PlanItem, s: SportPlugin) = s.spec.inputs.mapNotNull { i -> item.inputs[i.key]?.takeIf { i.number(it) != null }?.let { i.key to it } }.toMap()

    private fun sportActions(item: PlanItem, s: SportPlugin, onSport: (String) -> Unit) = listOf(
        PlanAction(tr("Start"), primary = true) {
            if (app.liveSports.active.value != null) return@PlanAction tr("Finish the workout in progress first")
            app.liveSports.planned.value = LiveSports.Planned(s.provenanceId, effortOf(item), answersOf(item, s))
            onSport(s.provenanceId)
            null
        },
        PlanAction(tr("Log as done")) {
            val now = System.currentTimeMillis()
            val records = app.records.live.value
            val minutes = (item.durationMin ?: s.spec.plan?.minutes ?: 60).coerceIn(1, 1440)
            val session = SportSession(minutes, records.latestWeightKg() ?: ManualActivity.DEFAULT_WEIGHT_KG, effortOf(item), answersOf(item, s))
            val kcal = s.activeKcal(session) ?: return@PlanAction tr("The calories could not be worked out")
            app.logActivity(s.record("manual-" + now.toString(36), s.spec.name, now - minutes * 60_000L, session, kcal))
            tr("Logged {0}: {1} min, {2} kcal", s.label, minutes, kcal.roundToInt())
        },
    )

    /** What a plugin sees of [plan]. */
    fun planOf(plan: Plan) = PlanOf(plan.id, plan.title, plan.content)

    /**
     * @param onSport shows the page of an installed sport, by its id in records; it asks how to play and starts.
     * @param openTab shows a plugin's tab, by the plugin's id.
     * @param openOngoing shows a plugin's tab with its workout going on.
     * @param listsChanged a plugin saved a workout to its lists.
     */
    fun actions(onSport: (String) -> Unit, openTab: (String) -> Unit, openOngoing: (String) -> Unit, listsChanged: () -> Unit) = object : PlanActions {
        override fun share(plan: Plan) = this@PlannerBridge.share(plan)
        override fun actionsFor(item: PlanItem, plan: Plan): List<PlanAction> {
            if (item.kind == PlanItemType.SPORT) return item.ref?.let(::sport)?.let { sportActions(item, it, onSport) }.orEmpty()
            val (id, support) = supportFor(item.kind) ?: return emptyList()
            if (!app.isOn(id)) return emptyList()
            val host = object : PlanHost {
                override fun ensureInstalled(item: PlanItem) = ensureInstalled(plan, item)
                override fun openTab(pluginId: String) = openTab(pluginId)
                override fun openOngoing(pluginId: String) = openOngoing(pluginId)
                override fun listsChanged() = listsChanged()
            }
            return support.planActions(item, planOf(plan), host)
        }
        override fun canInstall(plan: Plan) = installPack(plan)?.let { ContentLibrary.standing(it) == ContentLibrary.Standing.NEW } == true
        override fun install(plan: Plan): String? = try {
            installPack(plan)?.let { ContentLibrary.install(it); tr("Added to your lists") }
        } catch (e: ContentException) { e.message }
    }

    // --- Plans written in the content formats (items point at content with "ref") -----------------

    private fun installPack(plan: Plan): ContentPack? = PlanReply.pack(plan, tr("AI plan: {0}", plan.title))

    /** Adds the plan's own content to the lists when [item] points into it; nothing for items that point at the app's lists. */
    private fun ensureInstalled(plan: Plan, item: PlanItem) {
        if (PlanReply.ownItem(plan, item) == null) return
        val pack = installPack(plan) ?: return
        if (ContentLibrary.standing(pack) == ContentLibrary.Standing.NEW) ContentLibrary.install(pack)
    }

    /** Fills plan items in from what they point at, so the Plan tab shows the workout, routine or meal. */
    fun expand(plan: Plan): Plan {
        val of = planOf(plan)
        val supports = supports().map { it.second }
        fun item(i: PlanItem): PlanItem {
            val ref = i.ref ?: return if (i.foods.isEmpty()) i else supports.firstOrNull { it.planKind == PlanItemType.MEAL }?.expandPlanned(i, of) ?: i
            if (i.kind == PlanItemType.SPORT) return sport(ref)?.let { s ->
                val chosen = answersOf(i, s)
                val answers = s.spec.inputs.filter { it.key in chosen }.map { q -> s.pack.text(q.options.firstOrNull { it.id == chosen[q.key] }?.label ?: "${q.label}: ${chosen[q.key]} ${q.unit}".trim()) }
                i.copy(title = i.title.ifBlank { s.label }, durationMin = i.durationMin ?: s.spec.plan?.minutes, notes = i.notes.ifBlank { answers.joinToString(" · ") })
            } ?: i
            return supports.firstOrNull { it.planKind == i.kind }?.expandPlanned(i, of) ?: i
        }
        return plan.copy(days = plan.days.map { d -> d.copy(items = d.items.map(::item)) }, mealTemplate = plan.mealTemplate.map(::item))
    }

    /** The plan as a file to share, with the user's own exercises and foods it mentions. */
    fun share(plan: Plan): ContentPack {
        val file = ShareFile()
        val exercises = supportFor(PlanItemType.STRENGTH)?.second
        val foods = supportFor(PlanItemType.MEAL)?.second
        PlanContent.share(
            file, plan, own = app.planner.isOwn(plan),
            exerciseId = { id -> exercises?.shareRef(id, file) ?: id },
            foodId = { id -> foods?.shareRef(id, file) ?: id },
        )
        return file.build(plan.title, plan.summary)
    }
}
