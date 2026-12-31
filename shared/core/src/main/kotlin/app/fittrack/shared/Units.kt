package app.fittrack.shared

import java.util.Locale
import app.fittrack.plugin.I18n
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt

/** Kilometres or miles: splits, pace and voice cues follow this. Stored by name. */
@Serializable
enum class DistanceUnit(val meters: Double, val short: String, val paceUnit: String, val speedUnit: String) {
    KM(1000.0, "km", "/km", "km/h"),
    MILE(1609.344, "mi", "/mi", "mph"),
    ;

    /** A speed in km/h, in this unit per hour. */
    fun speed(kmh: Double): Double = kmh * 1000 / meters

    companion object {
        fun of(miles: Boolean) = if (miles) MILE else KM
    }
}

/** Text for pace, distance and time, the same on every screen and in every notification. */
object Format {
    /** "4:05" or "1:04:05". */
    fun clock(totalS: Long): String {
        val t = max(0, totalS)
        val h = t / 3600; val m = (t % 3600) / 60; val sec = t % 60
        return if (h > 0) "%d:%02d:%02d".format(I18n.locale, h, m, sec) else "%d:%02d".format(I18n.locale, m, sec)
    }

    /** Pace in the runner's unit, from seconds per kilometre. */
    fun pace(sPerKm: Double?, unit: DistanceUnit): String {
        if (sPerKm == null || sPerKm.isNaN() || sPerKm <= 0 || sPerKm > 60 * 60) return "–:––"
        val s = (sPerKm * unit.meters / 1000).roundToInt()
        return "%d:%02d".format(I18n.locale, s / 60, s % 60)
    }

    fun distance(m: Double, unit: DistanceUnit): String {
        val v = m / unit.meters
        return if (v < 100) "%.2f".format(I18n.locale, v) else "%.1f".format(I18n.locale, v)
    }

    /** "24.5 km/h". */
    fun speed(kmh: Double, unit: DistanceUnit): String = "%.1f %s".format(I18n.locale, unit.speed(kmh), unit.speedUnit)
}

/** "12:05", or "1:02:05" from an hour on. */
fun formatDuration(totalS: Long): String {
    val h = totalS / 3600; val m = (totalS % 3600) / 60; val s = totalS % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%02d:%02d", m, s)
}
