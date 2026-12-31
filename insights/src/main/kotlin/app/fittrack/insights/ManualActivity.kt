package app.fittrack.insights

import app.fittrack.content.ContentSection
import app.fittrack.content.Sections
import app.fittrack.content.number
import app.fittrack.content.str
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.plugin.InstalledPluginList
import app.fittrack.plugin.InstalledSport
import app.fittrack.shared.BandHeartRate
import kotlin.math.roundToInt

/**
 * Activities logged by hand on the home screen: a game of indoor soccer with no band on, a swim,
 * a dance class. Each becomes an ordinary workout [SessionRecord], so the dashboard, history and
 * calorie maths count it like any other.
 */
object ManualActivity {
    const val PLUGIN_ID = "app.fittrack.source.manual"
    const val VERSION = "1.0"
    /** Tag holding the sport's name as the user picked or typed it ("Soccer"). */
    const val TAG_SPORT = "sport"
    const val TAG_INTENSITY = "intensity"

    /**
     * A sport to start from. [name] is the English name stored with the record; [label] is what the
     * screen shows. [countsAs] is the workout kind it adds to in totals; [met] is its moderate effort
     * in the 2024 Adult Compendium of Physical Activities. A sport from an installed [plugin] works out
     * its own energy instead.
     */
    data class Preset(val name: String, val countsAs: ActivityType, val met: Double, val label: String = tr(name), val plugin: InstalledSport? = null)

    /** From the content packs; the standard ones are external-packs/standard/activities-standard.json. */
    val section = ContentSection(Sections.ACTIVITIES, Preset::name) { o, p ->
        val name = o.str("name", 60) ?: return@ContentSection null
        val countsAs = countsAsChoices.firstOrNull { it.name == (o.str("countsAs") ?: "OTHER") } ?: return@ContentSection null
        val met = o.number("met")?.takeIf { it > 1 && it <= 25 } ?: return@ContentSection null
        Preset(name, countsAs, met, p.pack.text(name))
    }

    /** Always there, so an activity can be logged with every pack turned off. */
    private val other get() = Preset("Other", ActivityType.OTHER, 5.0)

    /** Sports to pick from, "Other" last. An installed sport plugin takes the place of a pack's sport with the same name. */
    val presets: List<Preset> get() {
        val plugins = InstalledPluginList.current.sportsOn.map { Preset(it.name, it.countsAs, 0.0, it.label, it) }
        val packs = section.items.filter { it.name != "Other" }
        val merged = packs.map { p -> plugins.firstOrNull { it.name == p.name } ?: p }
        return merged + plugins.filter { p -> packs.none { it.name == p.name } } + (section.items.firstOrNull { it.name == "Other" } ?: other)
    }

    /** Kinds a logged activity can count as (no meals or sleep). */
    val countsAsChoices = listOf(
        ActivityType.RUNNING, ActivityType.CYCLING, ActivityType.WALKING, ActivityType.STRENGTH,
        ActivityType.SWIMMING, ActivityType.HIKING, ActivityType.OTHER,
    )

    enum class Intensity(val factor: Double) { LIGHT(0.75), MODERATE(1.0), HARD(1.25) }

    /** Body weight used when no weigh-in exists yet. */
    const val DEFAULT_WEIGHT_KG = 70.0

    /**
     * Active energy (on top of resting) for [minutes] at [met] scaled by [intensity]: (MET - 1) x kg x hours,
     * the same "active = gross minus 1 MET" rule the home gym uses.
     */
    fun estimateKcal(met: Double, intensity: Intensity, weightKg: Double, minutes: Int): Double {
        val m = (met * intensity.factor - 1.0).coerceAtLeast(0.0)
        return m * weightKg * minutes / 60.0
    }

    /** METs of the standard activities until Dec 2026, before they moved to the 2024 Compendium. */
    private val metBefore2024 = mapOf("Basketball" to 6.5, "Futsal" to 8.0, "Tennis" to 7.0, "Walking" to 3.5, "Yoga" to 2.5)

    /**
     * The estimate for an activity logged earlier, worked out again with today's effort values and the
     * weight of the day it happened. Null when it must stay: calories typed by hand are not marked as
     * such, so only a figure that is exactly what the app would have suggested at the time is replaced.
     */
    fun recalculate(s: SessionRecord, bodies: BodyLog): Double? {
        val saved = s.summary[Metric.ACTIVE_ENERGY_BURNED] ?: return null
        val loggedMs = s.id.removePrefix("manual-").takeIf { it != s.id }?.toLongOrNull(36) ?: return null
        val minutes = (s.activeSeconds / 60).toInt()
        val knownKg = bodies.knownWeightAt(loggedMs) ?: DEFAULT_WEIGHT_KG
        val kg = bodies.weightAt(s.endEpochMs) ?: DEFAULT_WEIGHT_KG
        if (s.provenance.pluginId != PLUGIN_ID) return recalculatePlugin(s, minutes, saved, knownKg, kg, bodies.knownBodyAt(loggedMs), bodies.bodyAt(s.endEpochMs))
        val intensity = Intensity.entries.firstOrNull { it.name == s.tags[TAG_INTENSITY] } ?: return null
        val sport = s.tags[TAG_SPORT] ?: return null
        val met = (section.items.firstOrNull { it.name == sport } ?: other.takeIf { it.name == sport })?.met ?: return null
        fun kcal(met: Double, kg: Double) = estimateKcal(met, intensity, kg, minutes).roundToInt().toDouble()
        val suggested = listOfNotNull(met, metBefore2024[sport]).map { kcal(it, knownKg) }
        return if (saved in suggested) kcal(met, kg) else null
    }

    /** The same for a sport from an installed plugin, by its own formula. Tracked sessions were measured, so they stay. */
    private fun recalculatePlugin(s: SessionRecord, minutes: Int, saved: Double, knownKg: Double, kg: Double, known: HeartRateEnergy.Body?, body: HeartRateEnergy.Body?): Double? {
        val sport = InstalledPluginList.current.sports.firstOrNull { it.provenanceId == s.provenance.pluginId } ?: return null
        if (s.tags["live"] != null || minutes <= 0) return null
        val effort = s.tags[TAG_INTENSITY] ?: return null
        val inputs = s.tags.filterKeys { it.startsWith("input.") }.mapKeys { it.key.removePrefix("input.") }
        val bpm = s.summary[Metric.HEART_RATE_AVG]
        fun kcal(kg: Double, body: HeartRateEnergy.Body?) = sport.activeKcal(
            minutes, kg, effort, inputs, bpm, heartRateKcal(bpm, minutes, body), s.summary[Metric.DISTANCE]?.div(1000),
        )?.roundToInt()?.toDouble()
        return if (kcal(knownKg, known) == saved) kcal(kg, body) else null
    }

    /** Active kcal for an average heart rate, by the same formula every other activity uses. */
    fun heartRateKcal(avgBpm: Double?, minutes: Int, body: HeartRateEnergy.Body?): Double? =
        if (avgBpm == null || body == null) null else HeartRateEnergy.activeFromAverage(avgBpm, minutes * 60L, body)

    /** On an activity whose calories come from a band's heart rate: the name of the band. */
    const val TAG_BAND = "band_heart_rate"

    /**
     * An activity logged by hand with the heart rate a band measured meanwhile, and its calories from that.
     * Typed calories and a typed heart rate stay, and so does an activity the band covers less than half of.
     */
    fun withBand(s: SessionRecord, band: DeviceRecording, bodies: BodyLog): SessionRecord? {
        val ours = TAG_BAND in s.tags
        if (!ours && (Metric.HEART_RATE_AVG in s.summary || recalculate(s, bodies) == null)) return null
        val body = bodies.bodyAt(s.endEpochMs) ?: return null
        val hr = BandHeartRate.energy(band, s.startEpochMs, s.endEpochMs, body) ?: return null
        if (s.activeSeconds <= 0 || hr.coveredS < s.activeSeconds * 0.5) return null
        val fromBeats = hr.activeKcal * s.activeSeconds / hr.coveredS
        val kcal = if (s.provenance.pluginId == PLUGIN_ID) fromBeats else {
            val sport = InstalledPluginList.current.sports.firstOrNull { it.provenanceId == s.provenance.pluginId } ?: return null
            val effort = s.tags[TAG_INTENSITY] ?: return null
            val inputs = s.tags.filterKeys { it.startsWith("input.") }.mapKeys { it.key.removePrefix("input.") }
            sport.activeKcal((s.activeSeconds / 60).toInt(), body.weightKg, effort, inputs, hr.avgBpm.toDouble(), fromBeats, s.summary[Metric.DISTANCE]?.div(1000)) ?: return null
        }
        return s.copy(
            summary = s.summary + mapOf(
                Metric.ACTIVE_ENERGY_BURNED to kcal.roundToInt().toDouble(),
                Metric.HEART_RATE_AVG to hr.avgBpm.toDouble(), Metric.HEART_RATE_MAX to hr.maxBpm.toDouble(),
            ),
            tags = s.tags + mapOf(TAG_BAND to band.name, EnergySource.TAG to EnergySource.HEART_RATE, EnergySource.DEVICES_TAG to band.name),
        )
    }

    fun record(
        id: String,
        title: String,
        countsAs: ActivityType,
        startEpochMs: Long,
        minutes: Int,
        kcal: Double,
        distanceKm: Double? = null,
        intensity: Intensity? = null,
    ): SessionRecord {
        require(minutes > 0) { "duration must be positive" }
        val summary = buildMap {
            put(Metric.ACTIVE_ENERGY_BURNED, kcal.roundToInt().toDouble())
            distanceKm?.takeIf { it > 0 }?.let { put(Metric.DISTANCE, it * 1000) }
        }
        return SessionRecord(
            provenance = Provenance(PLUGIN_ID, VERSION, deviceKind = "manual"),
            id = id,
            activity = countsAs,
            title = title.trim(),
            startEpochMs = startEpochMs,
            endEpochMs = startEpochMs + minutes * 60_000L,
            activeSeconds = minutes * 60L,
            summary = summary,
            tags = buildMap {
                put(TAG_SPORT, title.trim())
                intensity?.let { put(TAG_INTENSITY, it.name) }
            },
        )
    }
}
