package app.fittrack.ui

import androidx.compose.runtime.Composable
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.I18n
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.plugin.trData
import app.fittrack.shared.health.HealthImport
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import app.fittrack.plugin.dayOf

private val dayFmt = DateTimeFormatter.ofPattern(tr("EEE d MMM"), I18n.locale)
private val whenFmt = DateTimeFormatter.ofPattern(tr("EEE d MMM, HH:mm"), I18n.locale)
private fun formatSleep(minutes: Double): String = "${(minutes / 60).toInt()} h ${(minutes % 60).roundToInt().toString().padStart(2, '0')}"
private fun Double.thousands() = String.format(I18n.locale, "%,d", roundToInt())
private fun day(ms: Long) = dayOf(ms)

/** What a band measured on one day. */
data class BandDay(val date: LocalDate, val steps: Double?, val restingHr: Double?, val restingIsLowest: Boolean, val sleepMin: Double?)

/** The daily values one band plugin saved in the last week, newest first; days with nothing are left out. */
fun recentBandDays(all: List<Record>, pluginId: String): List<BandDay> {
    val mine = all.filter { it.provenance.pluginId == pluginId }
    val samples = mine.filterIsInstance<SampleRecord>()
    fun by(metric: Metric) = samples.filter { it.metric == metric }.associate { day(it.timeEpochMs) to it.value }
    val steps = by(Metric.STEPS)
    val rhr = by(Metric.RESTING_HEART_RATE)
    val low = by(Metric.HEART_RATE_MIN)
    // A night counts for the morning it ended.
    val sleep = mine.filterIsInstance<SessionRecord>().filter { it.activity == ActivityType.SLEEP }
        .groupBy { day(it.endEpochMs) }.mapValues { (_, v) -> v.sumOf { it.summary[Metric.SLEEP_DURATION] ?: (it.activeSeconds / 60.0) } }
    val today = LocalDate.now(ZoneId.systemDefault())
    return (0L until 7L).map { today.minusDays(it) }.map { d ->
        BandDay(d, steps[d], rhr[d] ?: low[d], rhr[d] == null && low[d] != null, sleep[d])
    }.filter { it.steps != null || it.restingHr != null || it.sleepMin != null }
}

/** The newest workouts one band plugin saved. */
fun recentBandWorkouts(all: List<Record>, pluginId: String): List<SessionRecord> = all.filterIsInstance<SessionRecord>()
    .filter { it.provenance.pluginId == pluginId && it.activity != ActivityType.SLEEP }
    .sortedByDescending { it.startEpochMs }.take(10)

@Composable
fun BandDaysCard(days: List<BandDay>) {
    FitCard {
        days.forEach { d ->
            val parts = listOfNotNull(
                d.restingHr?.let { if (d.restingIsLowest) tr("{0} bpm lowest", it.roundToInt()) else tr("{0} bpm resting", it.roundToInt()) },
                d.sleepMin?.let { tr("{0} sleep", formatSleep(it)) },
            )
            ListRow(
                FitIcons.Steps, FitColors.Vitals,
                d.date.format(dayFmt),
                parts.joinToString(" · ").ifEmpty { tr("No heart rate or sleep") },
                trailing = d.steps?.let { tr("{0} steps", it.thousands()) } ?: "–",
            )
        }
    }
}

/** On a page in [PickWorkouts]. [partOf] is the KinAttic workout a band workout belongs to, if any. */
@Composable
fun BandWorkoutsCard(workouts: List<SessionRecord>, partOf: (SessionRecord) -> SessionRecord?, onOpen: (SessionRecord) -> Unit) {
    FitCard {
        workouts.forEach { w ->
            val start = Instant.ofEpochMilli(w.startEpochMs).atZone(ZoneId.systemDefault()).format(whenFmt)
            val kcal = w.summary[Metric.ACTIVE_ENERGY_BURNED]?.let { "${it.roundToInt()} kcal" }
            val hr = w.summary[Metric.HEART_RATE_AVG]?.let { " · ${it.roundToInt()} bpm" } ?: ""
            val km = w.summary[Metric.DISTANCE]?.takeIf { it >= 50 }?.let { " · " + String.format(I18n.locale, "%.2f km", it / 1000) } ?: ""
            val hasRoute = w.tags[HealthImport.TAG_TRACK].let { it == HealthImport.TRACK_ROUTE || it == HealthImport.TRACK_CONSENT }
            val whole = partOf(w)
            PickableWorkout(w.id, trData(w.title), inCard = true) {
                ListRow(
                    if (hasRoute) FitIcons.Route else FitIcons.Flame, if (hasRoute) FitColors.Vitals else FitColors.Energy, trData(w.title),
                    listOfNotNull("$start · ${w.activeSeconds / 60} min$km$hr", whole?.let { tr("part of {0}", trData(it.title)) }).joinToString(" · "),
                    trailing = kcal,
                    onClick = { onOpen(w) },
                    subtitleLines = if (whole != null) 2 else 1,
                )
            }
        }
    }
}
