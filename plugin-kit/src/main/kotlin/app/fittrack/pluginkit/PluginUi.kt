package app.fittrack.pluginkit

import app.fittrack.plugin.Metric
import app.fittrack.plugin.SessionRecord
import kotlinx.serialization.Serializable
import java.time.ZoneId
import app.fittrack.plugin.dayOf

/**
 * What a plugin adds to the app's screens. The plugin says what to show, the app draws it, so every
 * plugin looks like the rest of the app and follows its language, text size and cover screen layout.
 */
@Serializable
data class UiSpec(
    /** One of [icons], or null when [iconPath] is given. */
    val icon: String? = null,
    /** An icon of its own: SVG path data on a 24 x 24 grid, drawn as 2 wide lines. */
    val iconPath: String? = null,
    /** Its color in the light and in the dark look. Needed in every plugin that is installed. */
    val colors: ColorScheme? = null,
    /** One of [names], in plugins made before API 3. Still used for those that are installed already. */
    val color: String? = null,
    val homeCard: CardSpec? = null,
    val tab: TabSpec? = null,
    /** Asked in the plugin's settings; formulas can use the answers. */
    val settings: List<InputSpec> = emptyList(),
) {
    companion object {
        val icons = setOf("bike", "dumbbell", "food", "flame", "scale", "heart", "bolt", "moon", "steps", "watch", "clock", "sparkle", "run", "route", "star")
        val names = setOf("blue", "orange", "indigo", "pink", "green", "cyan", "yellow", "purple", "magenta", "lime")
    }
}

/** A plugin's color for each look of the app, as "#RRGGBB". */
@Serializable
data class ColorScheme(/** On white cards. */ val light: String, /** On near-black cards. */ val dark: String)

/** How well a plugin's colors can be seen. Contrast is that of WCAG 2: from 1, the same color, to 21, black on white. */
object PluginColors {
    /** The app's cards, which numbers, icons and bars in the plugin's color are drawn on. */
    const val LIGHT_CARD = "#FFFFFF"
    const val DARK_CARD = "#16161B"
    /** The least for icons and large numbers, and what small text should have. */
    const val MIN_CONTRAST = 3.0
    const val GOOD_CONTRAST = 4.5

    private val pattern = Regex("#[0-9a-fA-F]{6}")

    /** Red, green and blue as one number, or null when it is not "#RRGGBB". */
    fun rgb(hex: String): Int? = if (pattern.matches(hex)) hex.drop(1).toInt(16) else null

    fun contrast(a: String, b: String): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    private fun luminance(hex: String): Double {
        val v = requireNotNull(rgb(hex)) { "\"$hex\" is not a color like #1A2B3C" }
        fun part(shift: Int) = ((v shr shift and 0xFF) / 255.0).let { if (it <= 0.04045) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
    }

    /** Each color with its look and the card it is seen on. */
    internal fun pairs(s: ColorScheme) = listOf(Triple("light", s.light, LIGHT_CARD), Triple("dark", s.dark, DARK_CARD))
}

/** A card on Home: up to three numbers and a bar. */
@Serializable
data class CardSpec(val stats: List<StatSpec>, /** Formula from 0 (empty) to 1 (full). */ val progress: String? = null)

/** A button in the bottom bar that opens the plugin's own page, with more numbers above the list. */
@Serializable
data class TabSpec(val label: String, val stats: List<StatSpec> = emptyList())

@Serializable
data class StatSpec(val label: String, val value: String, val unit: String = "", val decimals: Int = 0)

/** The number an answer stands for, or null when it is not allowed. */
fun InputSpec.number(answer: String): Double? =
    if (options.isNotEmpty()) options.firstOrNull { it.id == answer }?.value
    else answer.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= (min ?: -Double.MAX_VALUE) && it <= (max ?: Double.MAX_VALUE) }

/** Settings as formulas see them; an answer that is missing or no longer allowed counts as the default. */
fun UiSpec.numbers(answers: Map<String, String>): Map<String, Double> =
    settings.mapNotNull { s -> (answers[s.key]?.let(s::number) ?: s.number(s.default))?.let { s.key to it } }.toMap()

/** Numbers a plugin's Home card and page can show, by the names formulas use. */
object ScreenValues {
    val sport = setOf(
        "todayMinutes", "todayKcal", "weekSessions", "weekMinutes", "weekKcal", "monthSessions", "monthMinutes", "monthKcal",
        "totalSessions", "lastMinutes", "lastKcal", "daysSinceLast",
    )
    val device = setOf("latest", "hoursSinceLatest", "todayAverage", "todayLowest", "todayHighest", "todayCount", "todayKcal", "weekAverage", "monthAverage", "normal")

    /** The last 7 and 30 days, today included. Values about the last session are missing before the first one. */
    fun ofSport(sessions: List<SessionRecord>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Map<String, Double> {
        val today = dayOf(nowMs, zone)
        fun since(days: Long) = sessions.filter { val d = dayOf(it.startEpochMs, zone); d > today.minusDays(days) && d <= today }
        fun List<SessionRecord>.minutes() = sumOf { it.activeSeconds } / 60.0
        fun List<SessionRecord>.kcal() = sumOf { it.summary[Metric.ACTIVE_ENERGY_BURNED] ?: 0.0 }
        return buildMap {
            since(1).let { put("todayMinutes", it.minutes()); put("todayKcal", it.kcal()) }
            since(7).let { put("weekSessions", it.size.toDouble()); put("weekMinutes", it.minutes()); put("weekKcal", it.kcal()) }
            since(30).let { put("monthSessions", it.size.toDouble()); put("monthMinutes", it.minutes()); put("monthKcal", it.kcal()) }
            put("totalSessions", sessions.size.toDouble())
            sessions.maxByOrNull { it.startEpochMs }?.let {
                put("lastMinutes", listOf(it).minutes()); put("lastKcal", listOf(it).kcal())
                put("daysSinceLast", (today.toEpochDay() - dayOf(it.startEpochMs, zone).toEpochDay()).toDouble())
            }
        }
    }

    /** [readings] oldest first. Values about readings that do not exist are missing. */
    fun ofDevice(readings: List<MarkerReading>, todayKcal: Double, normal: Double, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Map<String, Double> {
        val today = dayOf(nowMs, zone)
        fun since(days: Long) = readings.filter { val d = dayOf(it.timeEpochMs, zone); d > today.minusDays(days) && d <= today }.map { it.value }
        return buildMap {
            readings.lastOrNull()?.let { put("latest", it.value); put("hoursSinceLatest", (nowMs - it.timeEpochMs) / 3_600_000.0) }
            val t = since(1)
            if (t.isNotEmpty()) { put("todayAverage", t.average()); put("todayLowest", t.min()); put("todayHighest", t.max()) }
            put("todayCount", t.size.toDouble())
            put("todayKcal", todayKcal)
            put("normal", normal)
            since(7).takeIf { it.isNotEmpty() }?.let { put("weekAverage", it.average()) }
            since(30).takeIf { it.isNotEmpty() }?.let { put("monthAverage", it.average()) }
        }
    }

}

/** Checks SVG path data without drawing it, so a broken icon is refused instead of failing on a screen. */
internal object IconPath {
    private val counts = mapOf('M' to 2, 'L' to 2, 'H' to 1, 'V' to 1, 'C' to 6, 'S' to 4, 'Q' to 4, 'T' to 2, 'A' to 7, 'Z' to 0)
    private val token = Regex("[A-Za-z]|[-+]?(\\d+\\.?\\d*|\\.\\d+)|[\\s,]+")

    /** Null when fine, else what is wrong. */
    fun problem(path: String): String? {
        if (path.length > 2000) return "iconPath is longer than 2000 characters"
        if (path.trim().firstOrNull() !in setOf('M', 'm')) return "iconPath must start with M"
        var at = 0
        var command = ' '
        var numbers = 0
        fun complete(): Boolean = command == ' ' || counts.getValue(command.uppercaseChar()).let { n -> if (n == 0) numbers == 0 else numbers > 0 && numbers % n == 0 }
        while (at < path.length) {
            val m = token.matchAt(path, at) ?: return "iconPath has something unreadable at character ${at + 1}"
            val t = m.value
            if (t[0].isLetter()) {
                if (t[0].uppercaseChar() !in counts) return "iconPath uses ${t[0]}, which is not a path command"
                if (!complete()) return "iconPath has the wrong number of values after $command"
                command = t[0]; numbers = 0
            } else if (t[0] != ',' && !t[0].isWhitespace()) {
                if (t.toDouble() !in -24.0..24.0) return "iconPath goes outside the 24 x 24 grid ($t)"
                numbers++
            }
            at = m.range.last + 1
        }
        return if (complete()) null else "iconPath has the wrong number of values after $command"
    }
}
