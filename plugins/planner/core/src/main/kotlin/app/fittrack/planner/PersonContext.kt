package app.fittrack.planner

import app.fittrack.insights.Records
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt
import app.fittrack.insights.PromptTexts
import app.fittrack.plugin.dayOf
import app.fittrack.plugin.fixed


/** One piece of information the person attached to a request: an English title and its text. */
data class AttachedInfo(val id: String, val title: String, val text: String)

/**
 * Turns the shared record store into a compact, plain-text summary of the person for the
 * prompt: profile, goals, weight trend, recent workouts and eating habits. Only aggregates
 * and the last few weeks go out, never raw series.
 */
class PersonContext(private val zone: ZoneId = ZoneId.systemDefault()) {
    private val texts = PromptTexts(zone)

    /**
     * The person as told by the information they picked in the Plan tab, in their order: today's
     * date, then one block per item. Items with no text are left out.
     */
    fun describeAttached(attached: List<AttachedInfo>, nowEpochMs: Long): String {
        val today = date(nowEpochMs)
        val blocks = attached.filter { it.text.isNotBlank() }.map { "[${it.title}]\n${it.text.trim()}" }
        return (listOf("Today: $today (${today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)})") +
            blocks.ifEmpty { listOf("(The person chose not to share any of their data.)") }).joinToString("\n\n")
    }

    fun describe(allRecords: List<Record>, nowEpochMs: Long): String {
        val records = Records.live(allRecords)
        val today = date(nowEpochMs)
        val out = StringBuilder()
        fun line(s: String) { out.append(s).append('\n') }

        line("Today: $today (${today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)})")

        // Profile
        val profile = Records.latestProfile(records)
        val currentKg = Records.weighIns(records).lastOrNull()?.value
        line(profile?.let { texts.profileLine(it, nowEpochMs) } ?: "Profile: not set (age, sex and height unknown)")

        // Weight
        if (currentKg != null) {
            texts.weight(records, nowEpochMs)?.let(::line)
            if (profile != null) line(texts.burnLine(profile, currentKg, nowEpochMs))
        } else {
            line("Weight: never logged")
        }
        records.filterIsInstance<SampleRecord>().filter { it.metric == Metric.BODY_FAT }.maxByOrNull { it.timeEpochMs }
            ?.let { line("Body fat: ${fmt(it.value)} % on ${date(it.timeEpochMs)}") }

        // Goals
        texts.goalLines(records).forEach(::line)

        // Workouts
        // Meals and sleep left out; a band's copy of a ride the trainer also logged counts once.
        val sessions = Records.workouts(records)
        val recent = sessions.filter { it.startEpochMs >= nowEpochMs - 28 * DAY_MS }.sortedBy { it.startEpochMs }
        if (recent.isEmpty()) {
            line("Workouts in the last 4 weeks: none logged")
        } else {
            line("Workouts in the last 4 weeks (${recent.size}):")
            recent.takeLast(40).forEach { s -> line("- " + texts.session(s)) }
        }
        val older = sessions.filter { it.startEpochMs < nowEpochMs - 28 * DAY_MS && it.startEpochMs >= nowEpochMs - 84 * DAY_MS }
        if (older.isNotEmpty()) {
            val byType = older.groupBy { it.activity }.entries.joinToString(", ") { (t, l) ->
                "${l.size} ${texts.label(t)} (${(l.sumOf { it.activeSeconds } / 3600.0).let { fmt(it) }} h)"
            }
            line("Workouts 5 to 12 weeks ago: $byType")
        }

        // Wearable (Health Connect or a direct band plugin): last 7 days
        val week = nowEpochMs - 7 * DAY_MS
        val samples = records.filterIsInstance<SampleRecord>().filter { it.timeEpochMs >= week }
        val steps = Records.stepsPerDay(samples, ::date)
        val resting = samples.filter { it.metric == Metric.RESTING_HEART_RATE }.map { it.value }
        val sleep = records.filterIsInstance<SessionRecord>().filter { it.activity == ActivityType.SLEEP && it.endEpochMs >= week }
            .map { it.summary[Metric.SLEEP_DURATION] ?: (it.activeSeconds / 60.0) }
        if (steps.isNotEmpty() || resting.isNotEmpty() || sleep.isNotEmpty()) {
            val parts = listOfNotNull(
                steps.takeIf { it.isNotEmpty() }?.let { "average ${it.values.average().roundToInt()} steps/day over ${it.size} days" },
                resting.takeIf { it.isNotEmpty() }?.let { "resting heart rate ${it.average().roundToInt()} bpm" },
                sleep.takeIf { it.isNotEmpty() }?.let { "average sleep ${fmt(it.average() / 60)} h over ${it.size} nights" },
            )
            line("Wearable, last 7 days: " + parts.joinToString(", "))
        }

        // Eating
        line(texts.food(records, nowEpochMs) ?: "Food log, last 14 days: nothing logged")
        return out.toString().trimEnd()
    }

    private fun date(ms: Long): LocalDate = dayOf(ms, zone)

    private fun fmt(v: Double): String = fixed(v, 1, Locale.ROOT)

    companion object {
        private const val DAY_MS = 86_400_000L
    }
}
