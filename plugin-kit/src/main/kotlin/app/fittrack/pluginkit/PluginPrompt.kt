package app.fittrack.pluginkit

import app.fittrack.plugin.Metric
import app.fittrack.plugin.PromptInfo
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import kotlinx.serialization.Serializable
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt
import app.fittrack.plugin.dayOf
import app.fittrack.plugin.fixed

/**
 * What an installed plugin tells the AI planner when the person attaches it. The plugin explains
 * its data and picks the numbers; the app adds the recent sessions or readings itself.
 */
@Serializable
data class PromptSpec(
    /** The name in the list the person picks from. */
    val label: String,
    /** One or two sentences for the AI, in English: what the data is and what it means for a plan. */
    val about: String,
    val stats: List<StatSpec> = emptyList(),
)

private const val DAY_MS = 86_400_000L

/** The sessions of an installed sport, as an item to attach to AI requests. */
fun SportPlugin.promptInfo(zone: ZoneId = ZoneId.systemDefault()) =
    PromptInfo(provenanceId, "sessions", pack.text(spec.prompt.label), tr("Totals and each session of the last 4 weeks, sent as numbers and dates"), onByDefault = false) { records, now ->
        val all = records.filterIsInstance<SessionRecord>().filter { it.provenance.pluginId == provenanceId }.sortedBy { it.startEpochMs }
        if (all.isEmpty()) return@PromptInfo null
        val recent = all.filter { it.startEpochMs >= now - 28 * DAY_MS }
        head(spec.name, spec.prompt, ScreenValues.ofSport(all, now, zone) + settingNumbers(spec.ui, provenanceId)) +
            "\nSessions in the last 4 weeks: ${recent.size}" +
            recent.takeLast(20).joinToString("") { "\n- " + line(it, zone) }
    }

private fun SportPlugin.line(s: SessionRecord, zone: ZoneId) = (listOfNotNull(
    "${dayOf(s.startEpochMs, zone)} ${(s.activeSeconds / 60.0).roundToInt()} min",
    s.summary[Metric.ACTIVE_ENERGY_BURNED]?.let { "${it.roundToInt()} kcal" },
    s.summary[Metric.HEART_RATE_AVG]?.let { "avg HR ${it.roundToInt()}" },
    s.tags["intensity"]?.let { "effort ${it.lowercase()}" },
) + resultsOf(s) { it } + spec.inputs.filter { it.logged }.mapNotNull { i ->
    val answer = s.tags["input.${i.key}"] ?: return@mapNotNull null
    "${i.label}: " + (i.options.firstOrNull { it.id == answer }?.label ?: listOf(answer, i.unit).filter { it.isNotBlank() }.joinToString(" "))
}).joinToString()

/**
 * The readings of an installed device, as an item to attach to AI requests. [todayKcal] is what
 * today's readings do to today's burn. Null for a controller, which has no readings.
 */
fun DevicePlugin.promptInfo(zone: ZoneId = ZoneId.systemDefault(), todayKcal: (records: List<Record>, now: Long) -> Double = { _, _ -> 0.0 }): PromptInfo? {
    val m = spec.marker ?: return null
    val prompt = spec.prompt ?: return null
    return PromptInfo(provenanceId, "readings", pack.text(prompt.label), tr("Daily average, lowest and highest reading of the last 14 days"), onByDefault = false) { records, now ->
        val all = readings(records)
        if (all.isEmpty()) return@PromptInfo null
        val days = all.filter { it.timeEpochMs >= now - 14 * DAY_MS }.groupBy { dayOf(it.timeEpochMs, zone) }.toSortedMap()
        fun n(v: Double) = fmt(v, m.decimals)
        head(spec.name, prompt, ScreenValues.ofDevice(all, todayKcal(records, now), m.normal, now, zone) + settingNumbers(spec.ui, provenanceId)) +
            "\n${m.name} in ${m.unit}, usual value ${n(m.normal)}, days with readings in the last 14 days: ${days.size}" +
            days.entries.joinToString("") { (d, r) ->
                val v = r.map { it.value }
                "\n- $d " + if (v.size == 1) n(v[0]) else "average ${n(v.average())}, lowest ${n(v.min())}, highest ${n(v.max())}"
            }
    }
}

private fun settingNumbers(ui: UiSpec, provenanceId: String) = ui.numbers(InstalledPlugins.savedSettings(provenanceId))

/** Name, explanation and the numbers that exist by now. */
private fun head(name: String, p: PromptSpec, values: Map<String, Double>): String {
    val stats = p.stats.mapNotNull { s -> Formula.parse(s.value).evaluate(values)?.let { "${s.label} ${fmt(it, s.decimals)} ${s.unit}".trim() } }
    return "$name: ${p.about}" + if (stats.isEmpty()) "" else "\n" + stats.joinToString()
}

private fun fmt(v: Double, decimals: Int) = fixed(v, decimals, Locale.ROOT)
