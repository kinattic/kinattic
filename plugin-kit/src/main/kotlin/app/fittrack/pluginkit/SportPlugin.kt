package app.fittrack.pluginkit

import app.fittrack.content.ContentPack
import app.fittrack.plugin.InstalledSport
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.WorkoutControl
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** How hard a session was, as picked in the log form, and the number formulas see as `effort`. */
enum class Effort(val factor: Double) { LIGHT(0.75), MODERATE(1.0), HARD(1.25) }

/** What the app knows when it asks a sport for its energy. */
data class SportSession(
    val minutes: Int,
    val weightKg: Double,
    val effort: Effort = Effort.MODERATE,
    /** Answers to the plugin's inputs, by key: an option id or a number. Missing ones take their default. */
    val inputs: Map<String, String> = emptyMap(),
    val heartRateAvg: Double? = null,
    /** Active kcal from the app's heart rate formula; null without a heart rate or a body profile. */
    val heartRateKcal: Double? = null,
    /** Answers to the plugin's settings; null for the saved ones. */
    val settings: Map<String, String>? = null,
    /** Set while tracking live, so calories do not jump once a minute. */
    val exactMinutes: Double? = null,
    val distanceKm: Double? = null,
) {
    companion object {
        /** Active kcal for an average heart rate, by the same formula every other activity uses. */
        fun heartRateKcal(avgBpm: Double?, minutes: Int, body: HeartRateEnergy.Body?): Double? =
            if (avgBpm == null || body == null) null else HeartRateEnergy.activeFromAverage(avgBpm, minutes * 60L, body)
    }
}

/** An installed sport. Throws when the file cannot work at all; finer rules are in [PluginConformance]. */
class SportPlugin(val pack: ContentPack, val spec: SportSpec) : InstalledSport {
    override val id: String get() = pack.id
    override val provenanceId: String get() = InstalledPlugins.provenanceId(pack.id)
    override val name: String get() = spec.name
    override val countsAs: ActivityType = workoutKinds.firstOrNull { it.name == spec.countsAs }
        ?: throw IllegalArgumentException("countsAs must be one of ${workoutKinds.joinToString { it.name }}")
    private val compiled = ConcurrentHashMap<String, Formula>()

    /** One of its formulas, read only once however many sessions use it. */
    internal fun formula(text: String): Formula = compiled.getOrPut(text) { Formula.parse(text) }

    internal val formula = formula(spec.energy.activeKcal)

    /** What it lets a controller do while it is tracked. */
    val controls: Set<WorkoutControl> = spec.live?.controls.orEmpty().map { c ->
        possibleControls.firstOrNull { it.name == c } ?: throw IllegalArgumentException("a sport's controls can have ${possibleControls.joinToString { it.name }}, not $c")
    }.toSet()

    init {
        require(spec.api in 1..PluginSections.API) { "this plugin needs a newer version of KinAttic (api ${spec.api})" }
        require(spec.live == null || spec.api >= PluginSections.API_CODE) { "live needs \"api\": ${PluginSections.API_CODE}" }
        // So that an app from before these came says it is too old, instead of finding mistakes in the file.
        require(spec.api >= PluginSections.API_PHONE || spec.live?.phone == null) { "phone needs \"api\": ${PluginSections.API_PHONE}" }
        require(spec.api >= PluginSections.API_GUIDE || (spec.guide == null && controls.isEmpty())) { "guide and a sport's controls need \"api\": ${PluginSections.API_GUIDE}" }
        require(spec.api >= PluginSections.API_SHARED || (spec.plan == null && spec.live?.accepts.orEmpty().none { '.' in it })) { "plan and measurements such as body.temperature need \"api\": ${PluginSections.API_SHARED}" }
        require(spec.api >= PluginSections.API_EFFORTS || newer().isEmpty()) { "${newer().joinToString()} needs \"api\": ${PluginSections.API_EFFORTS}" }
    }

    /** Fields and values in the file that came with [PluginSections.API_EFFORTS]. */
    private fun newer(): List<String> = buildList {
        if (spec.inputs.any { !it.logged }) add("logged")
        val l = spec.live ?: return@buildList
        addAll(l.accepts.filter { it in LiveSpec.newer })
        if (l.values.isNotEmpty()) add("values")
        if (l.speedKmh != null) add("speedKmh")
        addAll(l.results.map { it.total }.filter { it in LiveSpec.counting }.distinct())
        if (l.results.any { it.on != null }) add("on")
        if (l.results.any { it.group.isNotEmpty() }) add("group")
        if (l.results.size > LiveSpec.FEW_RESULTS) add("more than ${LiveSpec.FEW_RESULTS} results")
        if (l.tests.any { it.pattern.isNotEmpty() }) add("pattern")
    }

    override val label: String get() = pack.text(spec.name)

    /** Whether the phone's GPS measures a session with these answers. Otherwise it stays off, and a band brings the way. */
    fun usesPhoneGps(inputs: Map<String, String>, settings: Map<String, String>? = null) =
        LiveSpec.GPS in accepts && applies(spec.live?.phone?.gps, inputs, settings)

    /** The same for the phone's step counter. */
    fun usesPhoneSteps(inputs: Map<String, String>, settings: Map<String, String>? = null) =
        LiveSpec.STEPS in accepts && applies(spec.live?.phone?.steps, inputs, settings)

    /** Movement counts, but the phone is not there to measure it: that is up to a band. */
    fun movesWithoutPhone(inputs: Map<String, String>, settings: Map<String, String>? = null) =
        (LiveSpec.GPS in accepts || LiveSpec.STEPS in accepts) && !usesPhoneGps(inputs, settings) && !usesPhoneSteps(inputs, settings)

    private val accepts: List<String> get() = spec.live?.accepts.orEmpty()

    private fun applies(condition: String?, inputs: Map<String, String>, settings: Map<String, String>?): Boolean {
        if (condition == null) return true
        val values = spec.inputs.mapNotNull { i -> i.number(inputs[i.key] ?: i.default)?.let { i.key to it } }.toMap() +
            spec.ui.numbers(settings ?: InstalledPlugins.savedSettings(provenanceId))
        return formula(condition).evaluate(values) != 0.0
    }

    /** Whether asking for a heart rate would change anything. */
    val usesHeartRate: Boolean get() = "heartRateKcal" in formula.names || "heartRateAvg" in formula.names

    internal fun raw(s: SportSession): Double? {
        val values = HashMap<String, Double>()
        values["minutes"] = s.exactMinutes ?: s.minutes.toDouble()
        values["distanceKm"] = s.distanceKm ?: 0.0
        values["effort"] = s.effort.factor
        values["weightKg"] = s.weightKg
        values["heartRateAvg"] = s.heartRateAvg ?: 0.0
        values["heartRateKcal"] = s.heartRateKcal ?: 0.0
        spec.inputs.forEach { i -> values[i.key] = i.number(s.inputs[i.key] ?: i.default) ?: return null }
        values += spec.ui.numbers(s.settings ?: InstalledPlugins.savedSettings(provenanceId))
        return formula.evaluate(values)
    }

    /**
     * Energy on top of resting for the whole session, or null when it cannot be worked out. Kept
     * between nothing and [maxKcal] whatever the formula says.
     */
    fun activeKcal(s: SportSession): Double? = raw(s)?.coerceIn(0.0, maxKcal(s.weightKg, s.exactMinutes ?: s.minutes.toDouble()))

    override fun activeKcal(
        minutes: Int, weightKg: Double, effort: String, inputs: Map<String, String>,
        heartRateAvg: Double?, heartRateKcal: Double?, distanceKm: Double?,
    ): Double? {
        val e = Effort.entries.firstOrNull { it.name == effort } ?: return null
        return activeKcal(SportSession(minutes, weightKg, e, inputs, heartRateAvg, heartRateKcal, distanceKm = distanceKm))
    }

    /** The session as the record the dashboard, history and goals count. */
    fun record(id: String, title: String, startEpochMs: Long, session: SportSession, kcal: Double, distanceKm: Double? = null): SessionRecord {
        require(session.minutes > 0) { "duration must be positive" }
        return SessionRecord(
            provenance = Provenance(provenanceId, pack.version.toString(), deviceKind = "manual"),
            id = id,
            activity = countsAs,
            title = title.trim(),
            startEpochMs = startEpochMs,
            endEpochMs = startEpochMs + session.minutes * 60_000L,
            activeSeconds = session.minutes * 60L,
            summary = buildMap {
                put(Metric.ACTIVE_ENERGY_BURNED, kcal.roundToInt().toDouble())
                distanceKm?.takeIf { it > 0 }?.let { put(Metric.DISTANCE, it * 1000) }
                session.heartRateAvg?.let { put(Metric.HEART_RATE_AVG, it) }
            },
            tags = buildMap {
                put("sport", spec.name)
                put("intensity", session.effort.name)
                spec.inputs.forEach { i -> put("input.${i.key}", session.inputs[i.key] ?: i.default) }
                put(EnergySource.TAG, if (session.heartRateKcal != null && "heartRateKcal" in formula.names) EnergySource.HEART_RATE else EnergySource.ESTIMATE)
            },
        )
    }

    companion object {
        /** The app can do these for any sport. The others need something to steer, which only a built-in workout has. */
        val possibleControls = setOf(WorkoutControl.PAUSE)

        /** Values every sport formula can use, next to the plugin's own inputs. */
        val variables = setOf("minutes", "effort", "weightKg", "heartRateAvg", "heartRateKcal", "distanceKm")

        /** 25 MET, more than any activity in the Compendium of Physical Activities. */
        fun maxKcal(weightKg: Double, minutes: Double): Double = 24.0 * weightKg * minutes / 60.0
    }
}
