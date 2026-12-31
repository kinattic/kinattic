package app.fittrack.nutrition

import app.fittrack.plugin.DataKind
import app.fittrack.plugin.plan.PlanHost
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.plan.PlanOf
import app.fittrack.plugin.plan.PlanSupport
import app.fittrack.content.ShareFile
import app.fittrack.content.ContentKind
import app.fittrack.content.BringsContent
import app.fittrack.plugin.Capability
import app.fittrack.plugin.I18n
import app.fittrack.plugin.CardStat
import app.fittrack.plugin.CardNumbers
import app.fittrack.plugin.StartButton
import app.fittrack.plugin.TabPlace
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginRole
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginOption
import app.fittrack.plugin.tr

import app.fittrack.insights.Energy
import app.fittrack.insights.Records
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.AiAssist
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PromptInfo
import app.fittrack.insights.PromptTexts
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.SourcePlugin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.roundToInt
import app.fittrack.plugin.dayOf

/** One logged food, read back from the session record the plugin emitted. */
data class FoodEntry(
    val id: String,
    val name: String,
    val meal: Meal,
    val timeEpochMs: Long,
    val grams: Double?,
    val foodId: String?,
    val nutrients: Nutrients,
)

/**
 * Nutrition source plugin: food and calorie log, weigh-ins, body profile and goals.
 *
 * Everything it knows goes into the shared store as records (meals as MEAL sessions with
 * DIETARY_ENERGY and macros, weigh-ins as BODY_WEIGHT samples, goals and profile as their own
 * record types), so the dashboard and other plugins read the same data. Only custom foods
 * live in plugin settings.
 */
class NutritionPlugin(
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : SourcePlugin, BringsContent, PlanSupport {
    private val plans = MealPlans(this)
    override val planKind get() = plans.planKind
    override fun planCapability() = plans.planCapability()
    override fun expandPlanned(item: PlanItem, plan: PlanOf) = plans.expandPlanned(item, plan)
    override fun planActions(item: PlanItem, plan: PlanOf, host: PlanHost) = plans.planActions(item, plan, host)
    override fun shareRef(id: String, file: ShareFile) = plans.shareRef(id, file)

    override val manifest = PluginManifest(
        id = ID,
        name = tr("Nutrition"),
        version = VERSION,
        description = tr("Food and calorie log, weigh-ins, and weight and calorie goals."),
        produces = setOf(Metric.DIETARY_ENERGY, Metric.PROTEIN, Metric.CARBOHYDRATES, Metric.FAT, Metric.BODY_WEIGHT),
        capabilities = setOf(Capability.NETWORK),
        reads = DataKind.all,
        roles = setOf(PluginRole.TOOL),
        look = PluginLook("food", light = "#0B7541", dark = "#2FD27A", gradient = "#0F7A45" to "#0B6E78"),
        title = tr("Food, weight and profile"),
        brings = tr("The Food tab: meals, goals and the calorie balance on Home"),
        collects = tr("Meals, macros, weigh-ins, goals, body profile"),
        tab = TabPlace("NUTRITION", tr("Food"), "food", place = 40),
        start = StartButton("food", tr("Food"), tr("Meals and goals"), widget = 1 to tr("+ Food")),
    )

    override fun status(records: List<Record>) =
        if (records.any { it is ProfileRecord }) PluginStatus(PluginStatus.State.ALWAYS, tr("Body profile set"))
        else PluginStatus(PluginStatus.State.NEEDED, tr("Add your body profile: calorie maths needs it"))

    override fun homeNumbers(records: List<Record>, nowMs: Long): CardNumbers {
        val eaten = Records.meals(records).filter { date(it.startEpochMs) == date(nowMs) }
        fun sum(m: Metric) = eaten.sumOf { it.summary[m] ?: 0.0 }
        val goal = Records.latestGoal(records, Metric.DIETARY_ENERGY)?.targetValue
        fun n(v: Double) = String.format(I18n.locale, "%.0f", v)
        return CardNumbers(
            listOf(
                CardStat(tr("Eaten"), n(sum(Metric.DIETARY_ENERGY)), "kcal"),
                CardStat(tr("Protein"), n(sum(Metric.PROTEIN)), "g"),
                CardStat(tr("Goal"), goal?.let(::n), "kcal"),
            ),
            goal?.takeIf { it > 0 }?.let { sum(Metric.DIETARY_ENERGY) / it },
        )
    }

    private var context: PluginContext? = null
    private val ctx get() = checkNotNull(context) { tr("Nutrition plugin is not attached") }
    /** Where the free food search looks. */
    val searchSources by lazy { FoodSources(ctx.settings()) }

    private val provenance = Provenance(ID, VERSION, deviceKind = "manual")
    private val json = Json { ignoreUnknownKeys = true }

    private val _customFoods = MutableStateFlow<List<Food>>(emptyList())
    val customFoods: StateFlow<List<Food>> = _customFoods.asStateFlow()

    /** All live records in the shared store (from every plugin). */
    val records: StateFlow<List<Record>> get() = ctx.records

    override val contentKinds get() = listOf(
        ContentKind(MealContent.section, tr("Meals")),
        ContentKind(FoodCatalog.section, tr("Foods")),
        ContentKind(FoodSources.section, tr("Food sources")),
    )

    /** What is set on the Goals & body part of the page. The rest is in the settings behind the cog. */
    val goalOptions get() = listOf(
        PluginOption(tr("Weigh-in"), tr("Weight (kg)")),
        PluginOption(tr("Weight goal"), tr("Target weight (kg)"), tr("lose gain deadline")),
        PluginOption(tr("Daily calorie goal"), tr("kcal per day"), tr("diet energy")),
        PluginOption(tr("Body profile"), tr("Used to estimate how much you burn at rest (Mifflin-St Jeor). Workouts from other plugins are added on top."), tr("sex age birth year height activity")),
    ).map { it.copy(page = tr("Goals & body")) }

    override val options get() = PluginOptions(
        tr("Food settings"),
        goalOptions + PluginOption(tr("Search sources"), tr("Food sources"), tr("internet web database Open Food Facts USDA key")),
    )

    override val promptInfo: List<PromptInfo>
        get() = PromptTexts(zone).let { t ->
            listOf(
                PromptInfo(ID, "profile", tr("Profile and goals"), tr("Age, sex, height, everyday burn, weight and calorie goals"), text = t::profile),
                PromptInfo(ID, "weight", tr("Weight trend"), tr("Latest weight, changes and weekly averages of 12 weeks"), text = t::weight),
                PromptInfo(ID, "food", tr("Food log"), tr("Average calories and macros of the last 14 days and your most eaten foods"), text = t::food),
            )
        }

    override fun attach(context: PluginContext) {
        if (this.context != null) return
        this.context = context
        _customFoods.value = context.settings().getString(KEY_CUSTOM_FOODS)
            ?.let { runCatching { json.decodeFromString(ListSerializer(Food.serializer()), it) }.getOrNull() }
            .orEmpty()
    }

    override fun detach() {
        context = null
    }

    /** The host's AI provider, for quick import on the add screens (null without one). */
    val ai: AiAssist? get() = context?.ai

    fun catalog(): List<Food> = _customFoods.value + FoodCatalog.foods

    // --- food log ---

    fun logFood(food: Food, grams: Double, meal: Meal, timeEpochMs: Long = clock()): String {
        val n = food.portion(grams)
        return emitMeal("${food.name} (${grams.roundToInt()} g)", n, meal, timeEpochMs,
            mapOf(TAG_FOOD to food.id, TAG_GRAMS to grams.toString(), TAG_NAME to food.name))
    }

    /** A food by id: the user's own first, then every content pack (also packs that are off). */
    fun findFood(id: String): Food? = _customFoods.value.firstOrNull { it.id == id } ?: FoodCatalog.find(id)

    /**
     * Logs a planned meal (content `meals` section): one diary entry per food, catalog foods with their
     * own nutrients, the rest as quick entries. Returns how many entries were logged.
     */
    fun logMeal(m: PlannedMeal, timeEpochMs: Long = clock(), meal: Meal = m.meal, find: (String) -> Food? = ::findFood): Int = m.foods.count { f ->
        val food = f.foodId?.let(find)
        when {
            food != null -> { logFood(food, f.grams, meal, timeEpochMs); true }
            f.nutrients != null -> { quickAdd("${MealContent.nameOf(f, find)} (${f.grams.roundToInt()} g)", f.nutrients, meal, timeEpochMs); true }
            else -> false
        }
    }

    /** A calories-only (or rough macros) entry, for restaurant meals and things not in the catalog. */
    fun quickAdd(name: String, nutrients: Nutrients, meal: Meal, timeEpochMs: Long = clock()): String =
        emitMeal(name.ifBlank { tr("Quick add") }, nutrients, meal, timeEpochMs, mapOf(TAG_NAME to name.ifBlank { "Quick add" }))

    private fun emitMeal(title: String, n: Nutrients, meal: Meal, time: Long, tags: Map<String, String>): String {
        val id = "nutrition-" + UUID.randomUUID()
        ctx.emit(
            SessionRecord(
                provenance = provenance,
                id = id,
                activity = ActivityType.MEAL,
                title = title,
                startEpochMs = time,
                endEpochMs = time,
                activeSeconds = 0,
                summary = mapOf(
                    Metric.DIETARY_ENERGY to n.kcal,
                    Metric.PROTEIN to n.proteinG,
                    Metric.CARBOHYDRATES to n.carbsG,
                    Metric.FAT to n.fatG,
                ),
                tags = tags + (TAG_MEAL to meal.name),
            ),
        )
        return id
    }

    /** Takes an entry out of the diary. Pass what comes back to [restoreEntry] to undo it; null when it is not there. */
    fun deleteEntry(id: String): SessionRecord? {
        val entry = ctx.records.value.firstOrNull { it is SessionRecord && it.id == id } as SessionRecord?
        ctx.retract(id)
        return entry
    }

    /** Puts a deleted entry back as it was. It gets a new id, as the old one stays withdrawn. */
    fun restoreEntry(entry: SessionRecord) = ctx.emit(entry.copy(id = "nutrition-" + UUID.randomUUID()))

    /** Changes how much of [food] an entry is about; its meal and time stay. */
    fun changeAmount(e: FoodEntry, food: Food, grams: Double) {
        logFood(food, grams, e.meal, e.timeEpochMs)
        ctx.retract(e.id)
    }

    /** Changes an entry that is no food from the lists, such as one from Quick add. */
    fun changeEntry(e: FoodEntry, name: String, nutrients: Nutrients) {
        quickAdd(name, nutrients, e.meal, e.timeEpochMs)
        ctx.retract(e.id)
    }

    fun entries(records: List<Record>, day: LocalDate): List<FoodEntry> =
        Records.meals(records).filter { it.provenance.pluginId == ID && date(it.startEpochMs) == day }
            .map(::toEntry).sortedBy { it.timeEpochMs }

    /** Most recently logged distinct foods, for one-tap re-logging. */
    fun recentFoods(records: List<Record>, limit: Int = 8): List<Pair<Food, Double>> {
        val byId = catalog().associateBy { it.id }
        return Records.meals(records).filter { it.provenance.pluginId == ID }.sortedByDescending { it.startEpochMs }
            .mapNotNull { s -> s.tags[TAG_FOOD]?.let { byId[it] ?: FoodCatalog.find(it) }?.let { it to (s.tags[TAG_GRAMS]?.toDoubleOrNull() ?: it.servingG) } }
            .distinctBy { it.first.id }.take(limit)
    }

    /** What was logged lately, each thing once with its last amount, newest first; also what came from Quick add. */
    fun recentEntries(records: List<Record>, limit: Int = 6): List<SessionRecord> =
        Records.meals(records).filter { it.provenance.pluginId == ID }.sortedByDescending { it.startEpochMs }
            .distinctBy { it.tags[TAG_FOOD] ?: it.tags[TAG_NAME] ?: it.title }.take(limit)

    /** Logs [entry] once more, as it was, to [meal]. */
    fun logAgain(entry: SessionRecord, meal: Meal, timeEpochMs: Long = clock()): String {
        val again = entry.copy(id = "nutrition-" + UUID.randomUUID(), startEpochMs = timeEpochMs, endEpochMs = timeEpochMs + (entry.endEpochMs - entry.startEpochMs), tags = entry.tags + (TAG_MEAL to meal.name))
        ctx.emit(again)
        return again.id
    }

    private fun toEntry(s: SessionRecord) = FoodEntry(
        id = s.id,
        name = s.title,
        meal = s.tags[TAG_MEAL]?.let { runCatching { Meal.valueOf(it) }.getOrNull() } ?: Meal.forHour(Instant.ofEpochMilli(s.startEpochMs).atZone(zone).hour),
        timeEpochMs = s.startEpochMs,
        grams = s.tags[TAG_GRAMS]?.toDoubleOrNull(),
        foodId = s.tags[TAG_FOOD],
        nutrients = Nutrients(
            s.summary[Metric.DIETARY_ENERGY] ?: 0.0, s.summary[Metric.PROTEIN] ?: 0.0,
            s.summary[Metric.CARBOHYDRATES] ?: 0.0, s.summary[Metric.FAT] ?: 0.0,
        ),
    )

    fun addCustomFood(name: String, per100g: Nutrients, servingG: Double, servingLabel: String? = null, category: String = "My foods"): Food {
        val food = Food("custom." + UUID.randomUUID(), name.trim(), per100g.kcal, per100g.proteinG, per100g.carbsG, per100g.fatG,
            servingG, servingLabel?.takeIf { it.isNotBlank() } ?: tr("1 serving ({0} g)", servingG.roundToInt()), category, custom = true)
        saveCustomFoods(listOf(food) + _customFoods.value)
        return food
    }

    fun deleteCustomFood(id: String) = saveCustomFoods(_customFoods.value.filter { it.id != id })

    private fun saveCustomFoods(list: List<Food>) {
        _customFoods.value = list
        ctx.settings().putString(KEY_CUSTOM_FOODS, json.encodeToString(ListSerializer(Food.serializer()), list))
    }

    // --- body and goals ---

    fun logWeight(kg: Double, timeEpochMs: Long = clock()): String {
        val id = "nutrition-weight-" + UUID.randomUUID()
        ctx.emit(SampleRecord(provenance, Metric.BODY_WEIGHT, timeEpochMs, kg, id))
        return id
    }

    fun setProfile(sex: ProfileRecord.Sex, birthYear: Int, heightCm: Double, activityFactor: Double) =
        ctx.emit(ProfileRecord(provenance, clock(), sex, birthYear, heightCm, activityFactor))

    /** A weight goal; the start value is the latest weigh-in so progress starts at 0%. */
    fun setWeightGoal(targetKg: Double, deadline: LocalDate?) {
        val current = Records.weighIns(ctx.records.value).lastOrNull()?.value
        ctx.emit(GoalRecord(provenance, "goal-" + UUID.randomUUID(), Metric.BODY_WEIGHT, clock(), targetKg, current,
            deadline?.atTime(23, 59)?.atZone(zone)?.toInstant()?.toEpochMilli()))
    }

    fun setCalorieGoal(kcalPerDay: Double) =
        ctx.emit(GoalRecord(provenance, "goal-" + UUID.randomUUID(), Metric.DIETARY_ENERGY, clock(), kcalPerDay))

    /**
     * Daily intake that meets the weight goal by its deadline, from the profile, the latest weight
     * and the average workout burn of the last 14 days. Null when profile, weight or goal is missing.
     */
    fun suggestCalorieGoal(records: List<Record>): Double? {
        val live = Records.live(records)
        val profile = Records.latestProfile(live) ?: return null
        val weight = Records.weighIns(live).lastOrNull()?.value ?: return null
        val goal = Records.latestGoal(live, Metric.BODY_WEIGHT) ?: return null
        val now = clock()
        val since = now - 14 * DAY_MS
        val activeAvg = Records.workouts(live)
            .filter { it.startEpochMs >= since }
            .sumOf { Energy.activeKcal(it) ?: 0.0 } / 14
        val days = goal.targetEpochMs?.let { (it - now) / DAY_MS } ?: 84 // no deadline: aim for 12 weeks
        val baseline = Energy.baselineKcalPerDay(profile, weight, date(now).year)
        return Energy.suggestedIntake(baseline, activeAvg, weight, goal.targetValue, days, profile.sex)
    }

    private fun date(ms: Long) = dayOf(ms, zone)

    companion object {
        const val ID = "app.fittrack.source.nutrition"
        const val VERSION = "0.1.0"
        const val TAG_MEAL = "meal"
        const val TAG_FOOD = "foodId"
        const val TAG_GRAMS = "grams"
        const val TAG_NAME = "name"
        private const val KEY_CUSTOM_FOODS = "customFoods"
        private const val DAY_MS = 86_400_000L
    }
}
