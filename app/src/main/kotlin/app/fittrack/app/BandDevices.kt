package app.fittrack.app

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.isWorkout
import java.time.ZoneId
import app.fittrack.plugin.dayOf

private const val WEEK_MS = 7 * 86_400_000L

/** What only something worn on the body measures; steps may come from the phone itself. */
private val WORN = setOf(Metric.HEART_RATE_AVG, Metric.HEART_RATE_MIN, Metric.HEART_RATE_MAX, Metric.RESTING_HEART_RATE, Metric.OXYGEN_SATURATION)
private val DAY_METRICS = WORN + Metric.STEPS

/**
 * Whether a device sends its data through an app that the plugin [pluginId] reads, going by the [records] that
 * came from there.
 *
 * Without a band paired with KinAttic itself, steps, heart rate, sleep or a workout are enough. With
 * one, paired at [directSinceEpochMs], the app still holds what that same band sent before and
 * the steps the phone counts. Then only another device counts: heart rate, blood oxygen, sleep or a
 * workout with heart rate, from after the pairing and from the last 7 days.
 */
internal fun sendsThroughApp(
    pluginId: String,
    records: List<Record>,
    directSinceEpochMs: Long?,
    nowEpochMs: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Boolean {
    val mine = records.asSequence().filter { it.provenance.pluginId == pluginId }
    if (directSinceEpochMs == null) return mine.any {
        (it is SampleRecord && it.metric in DAY_METRICS) || (it is SessionRecord && (it.activity.isWorkout || it.activity == ActivityType.SLEEP))
    }
    // Values of a day cover all of it, so the day of the pairing still holds the band's own.
    val firstDay = dayOf(directSinceEpochMs, zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val weekAgo = nowEpochMs - WEEK_MS
    return mine.any {
        when (it) {
            is SampleRecord -> it.metric in WORN && it.timeEpochMs >= maxOf(firstDay, weekAgo)
            is SessionRecord -> it.startEpochMs >= maxOf(directSinceEpochMs, weekAgo) &&
                (it.activity == ActivityType.SLEEP || (it.activity.isWorkout && Metric.HEART_RATE_AVG in it.summary))
            else -> false
        }
    }
}
