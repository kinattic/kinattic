package app.fittrack.smarttrainer.workout

import app.fittrack.plugin.tr

import app.fittrack.plugin.AiLookup
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.math.roundToInt
import app.fittrack.content.looseNumber
import app.fittrack.content.string

/** Request and parser for AI quick import of an ERG ride workout (a named workout or a description). */
object WorkoutLookup {
    fun request(query: String, ftpW: Int) = AiLookup(
        task = "A structured indoor cycling workout for a smart trainer in ERG mode: either a known named workout " +
            "(from a training app, coach or book) or one built from the person's description.",
        query = query,
        replyShape = """
            {"name": "Workout name", "description": "One or two sentences: purpose and structure",
             "phases": [{"minutes": 10, "ftpPercent": 55, "notes": "Warm up"}, {"minutes": 0.5, "ftpPercent": 120, "notes": "Interval 1"}, ...],
             "notes": "..."}
        """.trimIndent(),
        rules = listOf(
            "List every phase in order with its length in minutes (decimals allowed, e.g. 0.5 for 30 s) and its power target as % of FTP.",
            "Write out repeats one phase at a time (4 x 4 min on / 3 min off is 8 phases), and include warm-up and cool-down.",
            "For a ramp, split it into steps of 1 minute or less.",
            "The rider's FTP is $ftpW W; targets are percentages, not watts.",
            "Keep the whole workout under 4 hours.",
        ),
        maxOutputTokens = 6_000,
    )

    /** The workout, or null when the reply had no usable phases. */
    fun parse(o: JsonObject, id: String): Workout? {
        val raw = (o["phases"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        var t = 0
        val phases = ArrayList<Workout.Phase>()
        raw.forEach { p ->
            val len = ((p.looseNumber("minutes") ?: return@forEach) * 60).roundToInt()
            if (len < 1 || t + len > MAX_SECONDS) return@forEach
            val ratio = ((p.looseNumber("ftpPercent") ?: return@forEach) / 100.0).coerceIn(0.0, 3.0)
            val notes = p.string("notes").orEmpty().take(80)
            // Back-to-back phases at the same target merge into one.
            val last = phases.lastOrNull()
            if (last != null && last.ftpRatio == ratio && last.notes == notes) { t += len; return@forEach }
            phases += Workout.Phase(start = t, ftpRatio = ratio, notes = notes)
            t += len
        }
        if (phases.isEmpty()) return null
        return Workout(
            id = id,
            name = o.string("name")?.takeIf { it.isNotBlank() }?.take(80) ?: tr("AI workout"),
            description = o.string("description").orEmpty().take(400),
            duration = t,
            phases = phases,
        )
    }

    fun notes(o: JsonObject): String = o.string("notes").orEmpty().take(300)

    private const val MAX_SECONDS = 4 * 3600

}
