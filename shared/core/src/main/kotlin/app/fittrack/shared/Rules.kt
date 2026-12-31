package app.fittrack.shared

import app.fittrack.content.Sections
import app.fittrack.content.typedSection
import app.fittrack.plugin.HeartRatePoint
import kotlinx.serialization.Serializable

/**
 * How a sport reads the GPS: which fixes count, when it pauses by itself and how long a split is.
 * One item of the `trackingRules` section for each sport ("run", "ride"), so a file can change them.
 */
@Serializable
data class MovementRules(
    val id: String,
    val name: String = id,
    /** Fixes less accurate than this are not used for distance. */
    val maxAccuracyM: Float,
    /** Faster than this between two fixes is a GPS jump. */
    val maxSpeedMps: Double,
    val pauseBelowMps: Double,
    val resumeAboveMps: Double,
    val pauseAfterS: Int,
    /** Climbing counts in steps of this size, because GPS altitude wobbles. */
    val climbStepM: Double,
    /** Kilometres or miles in one split. */
    val splitUnits: Double,
) {
    val pauseAfterMs: Long get() = pauseAfterS * 1000L

    init {
        require(maxAccuracyM in 5f..200f && maxSpeedMps in 1.0..100.0 && pauseAfterS in 1..600)
        require(pauseBelowMps in 0.0..10.0 && resumeAboveMps in pauseBelowMps..20.0)
        require(climbStepM in 0.5..50.0 && splitUnits in 0.1..100.0)
    }

    companion object {
        val section = typedSection(Sections.TRACKING_RULES, serializer(), MovementRules::id) { r, pack -> r.copy(name = pack.text(r.name)) }

        /** The rules for [sport]; the ones that come with the app when the file was turned off or deleted. */
        fun of(sport: String): MovementRules = checkNotNull(section.inUse(sport)) { "No tracking rules for $sport" }
    }
}

/**
 * One heart rate zone, from [fromPercent] of the maximum heart rate up to the next zone.
 * The `heartRateZones` section holds them, so a file can bring another model than the usual five.
 */
@Serializable
data class HrZone(val id: String, val name: String, val fromPercent: Double, /** "#RRGGBB" */ val color: String) {
    init { require(fromPercent in 0.0..100.0 && color.matches(Regex("#[0-9A-Fa-f]{6}"))) }

    val argb: Long get() = 0xFF000000L or color.drop(1).toLong(16)
}

object HrZones {
    val section = typedSection(Sections.HEART_RATE_ZONES, HrZone.serializer(), HrZone::id) { z, pack -> z.copy(name = pack.text(z.name)) }

    /** Easiest first. A file with zones of its own replaces the ones that come with the app; without any, those are used. */
    fun all(): List<HrZone> = section.inUse().sortedBy { it.fromPercent }

    fun maxHr(ageYears: Int?): Int = ageYears?.let { (208 - 0.7 * it).toInt() } ?: 190

    fun zoneOf(bpm: Int, maxHr: Int, zones: List<HrZone> = all()): Int =
        zones.indexOfLast { bpm >= it.fromPercent / 100 * maxHr }.coerceAtLeast(0)

    /** Seconds in each zone, from heart rate points (gaps over 10 s not counted). */
    fun timeInZones(points: List<HeartRatePoint>, maxHr: Int, zones: List<HrZone> = all()): List<Double> {
        val out = DoubleArray(zones.size)
        if (zones.isEmpty()) return emptyList()
        points.sortedBy { it.timeEpochMs }.zipWithNext { a, b ->
            val dt = (b.timeEpochMs - a.timeEpochMs) / 1000.0
            if (dt > 0 && dt <= 10) out[zoneOf(a.bpm, maxHr, zones)] += dt
        }
        return out.toList()
    }
}
