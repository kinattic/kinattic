package app.fittrack.insights

import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Record
import app.fittrack.plugin.InstalledDevice
import app.fittrack.plugin.InstalledPluginList
import java.time.LocalDate
import java.time.ZoneId
import app.fittrack.plugin.dayOf

/**
 * What the readings of installed device plugins do to each day's energy burn. Worked out from the
 * stored readings every time, so it follows a deleted reading, a new weigh-in or a plugin update.
 *
 * A plugin that is turned off still counts for the readings it took, like everything else recorded
 * by a plugin that is off. [records] must be live ones.
 */
class MarkerEffects(
    records: List<Record>,
    zone: ZoneId = ZoneId.systemDefault(),
    plugins: List<InstalledDevice> = InstalledPluginList.current.devices,
) {
    private class Readings(val plugin: InstalledDevice, val byDay: Map<LocalDate, List<Double>>)

    private val sources = plugins.filter { it.changesBurn }.map { p ->
        Readings(p, p.markerPoints(records).groupBy({ dayOf(it.timeEpochMs, zone) }, { it.value }))
    }

    /**
     * Sum over everything measured, in kcal. Two plugins that measure the same, by their [InstalledDevice.measurement],
     * saw the same fever: their mean counts. 0 without a profile and weight, when there is no resting burn to change.
     */
    fun kcalOn(day: LocalDate, profile: ProfileRecord?, weightKg: Double?): Double {
        if (profile == null || weightKg == null) return 0.0
        val resting by lazy { Energy.restingKcalPerDay(profile, weightKg, day.year) }
        return sources.filter { day in it.byDay }.groupBy { it.plugin.measurement ?: it.plugin.provenanceId }.values
            .sumOf { same -> same.map { it.plugin.effectKcal(it.byDay.getValue(day), weightKg, resting) }.average() }
    }
}
