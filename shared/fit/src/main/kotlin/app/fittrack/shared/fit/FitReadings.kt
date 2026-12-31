// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.shared.fit

import app.fittrack.shared.health.SleepStage
import app.fittrack.shared.health.WatchContent
import app.fittrack.shared.health.WatchCount
import app.fittrack.shared.health.WatchDay
import app.fittrack.shared.health.WatchMinute
import app.fittrack.shared.health.WatchSleep
import app.fittrack.shared.health.WatchWorkout
import kotlin.math.roundToInt

/** The kinds of FIT files that hold something worth keeping, by the number in their first message. */
object FileType {
    const val ACTIVITY = 4
    const val MONITOR_A = 15
    const val MONITOR_DAILY = 28
    const val MONITOR = 32
    const val METRICS = 44
    const val SLEEP = 49
    const val HRV = 68
}

/** Understands what is in the FIT files of a watch. The meaning of the messages and fields follows Gadgetbridge. */
object FitReadings {
    private const val FILE_ID = 0
    private const val SESSION = 18
    private const val RECORD = 20
    private const val EVENT = 21
    private const val MONITORING = 55
    private const val PHYSIOLOGY = 140
    private const val RESTING = 211
    private const val STRESS = 227
    private const val VO2_MAX = 229
    private const val OXYGEN = 269
    private const val SLEEP_RAW = 274
    private const val SLEEP_STAGE = 275
    private const val RESPIRATION = 297
    private const val HRV = 370
    private const val NAP = 412
    private val ALL = setOf(FILE_ID, SESSION, RECORD, EVENT, MONITORING, PHYSIOLOGY, RESTING, STRESS, VO2_MAX, OXYGEN, SLEEP_RAW, SLEEP_STAGE, RESPIRATION, HRV, NAP)

    private const val EVENT_SLEEP = 74

    fun of(file: ByteArray): WatchContent {
        val all = Fit.parse(file, ALL)
        val by = all.groupBy { it.number }
        val id = by[FILE_ID]?.firstOrNull() ?: throw FitException("FIT file doesn't say what it is")
        return when (id.int(0)) {
            FileType.ACTIVITY -> WatchContent(workouts = workouts(by), days = vo2(by))
            FileType.MONITOR, FileType.MONITOR_A, FileType.MONITOR_DAILY -> monitoring(all)
            FileType.SLEEP -> WatchContent(sleep = sleep(id, by))
            FileType.METRICS -> WatchContent(days = vo2(by))
            FileType.HRV -> WatchContent(days = by[HRV].orEmpty().mapNotNull { m -> m.scaled(1, 128.0)?.takeIf { it > 0 }?.let { WatchDay(m.timeS ?: return@mapNotNull null, hrv = it) } })
            else -> WatchContent()
        }
    }

    private fun vo2(by: Map<Int, List<FitMessage>>): List<WatchDay> =
        by[VO2_MAX].orEmpty().mapNotNull { m -> WatchDay(m.time(0) ?: m.timeS ?: return@mapNotNull null, vo2Max = m.scaled(2, 10.0)?.takeIf { it > 0 } ?: return@mapNotNull null) } +
            // Kept as multiples of resting, each 3.5 ml of oxygen.
            by[PHYSIOLOGY].orEmpty().mapNotNull { m -> WatchDay(m.timeS ?: return@mapNotNull null, vo2Max = m.scaled(7, 65_536.0)?.times(3.5)?.takeIf { it in 10.0..100.0 } ?: return@mapNotNull null) }

    // ---- the day ----

    private fun monitoring(all: List<FitMessage>): WatchContent {
        val minutes = java.util.TreeMap<Long, WatchMinute>()
        fun add(time: Long, m: WatchMinute) { val t = time - time % 60; val n = m.copy(time = t); minutes[t] = minutes[t]?.with(n) ?: n }
        val counts = ArrayList<WatchCount>()
        val days = ArrayList<WatchDay>()
        var clock: Long? = null
        for (m in all) when (m.number) {
            MONITORING -> {
                val before = clock
                val short = m.whole(26)
                // Between two full times only the last 16 bits are written.
                val time = (if (short != null && before != null) before + ((short - ((before - GARMIN_EPOCH) and 0xffff)).toInt()).toShort() else m.timeS ?: before) ?: continue
                clock = time
                m.int(27)?.takeIf { it > 0 }?.let { add(time, WatchMinute(0, heartRate = it)) }
                val kind = m.int(5) ?: m.int(24)?.and(0x1f) ?: 0
                val steps = m.whole(3)
                val distance = m.scaled(2, 100.0)
                if ((steps != null || distance != null) && kind !in NOT_ON_FOOT) counts += WatchCount(time, kind, steps ?: 0, distance ?: 0.0)
            }
            STRESS -> {
                val time = m.time(1) ?: m.timeS ?: continue
                val stress = m.int(0)?.takeIf { it in 0..100 }
                val battery = m.int(3)?.takeIf { it in 0..100 }
                if (stress != null || battery != null) add(time, WatchMinute(0, stress = stress, bodyBattery = battery))
            }
            OXYGEN -> m.int(0)?.takeIf { it in 1..100 }?.let { add(m.timeS ?: continue, WatchMinute(0, oxygen = it)) }
            RESPIRATION -> m.scaled(0, 100.0)?.takeIf { it > 0 }?.let { add(m.timeS ?: continue, WatchMinute(0, respiration = it)) }
            // The value of the day itself comes before the average of the week, as on the watch.
            RESTING -> (m.int(1)?.takeIf { it > 0 } ?: m.int(0)?.takeIf { it > 0 })?.let { days += WatchDay(m.timeS ?: continue, restingHeartRate = it) }
        }
        return WatchContent(minutes.values.toList(), counts, days)
    }

    /** Cycling and swimming: what is counted there are not steps. */
    private val NOT_ON_FOOT = setOf(2, 5)

    // ---- sleep ----

    private fun sleep(id: FitMessage, by: Map<Int, List<FitMessage>>): List<WatchSleep> {
        val naps = by[NAP].orEmpty().filter { it.int(5) != 1 }.mapNotNull { WatchSleep(it.time(0) ?: return@mapNotNull null, it.time(2) ?: return@mapNotNull null).takeIf { n -> n.end > n.start } }
        val stages = by[SLEEP_STAGE].orEmpty().mapNotNull { m -> (m.timeS ?: return@mapNotNull null) to m.int(0) }
        if (stages.none { (_, s) -> s in ASLEEP }) {
            // Watches without a sleep page of their own only keep a value for each minute asleep.
            val raw = by[SLEEP_RAW].orEmpty().size
            val start = id.time(4)
            return naps + if (raw >= 20 && start != null) listOf(WatchSleep(start, start + raw * 60L)) else emptyList()
        }
        // A stage is written down when it ends, so it began where the one before ended, or when sleep did.
        val begins = by[EVENT].orEmpty().filter { it.int(0) == EVENT_SLEEP && it.int(1) == 0 }.mapNotNull { m -> m.timeS?.let { it to null } }
        val spans = ArrayList<WatchSleep>()
        var from: Long? = null
        for ((time, stage) in (begins + stages).sortedBy { it.first }) {
            val kind = STAGES[stage]
            val start = from ?: (time - 60)
            if (stage != null && kind != null && time > start) {
                val last = spans.lastOrNull()
                if (last != null && last.stage == kind && last.end == start) spans[spans.lastIndex] = last.copy(end = time) else spans += WatchSleep(start, time, kind)
            }
            from = time
        }
        return naps + spans
    }

    private val STAGES = mapOf(1 to SleepStage.AWAKE, 2 to SleepStage.LIGHT, 3 to SleepStage.DEEP, 4 to SleepStage.REM)
    private val ASLEEP = setOf(2, 3, 4)

    // ---- workouts ----

    private fun workouts(by: Map<Int, List<FitMessage>>): List<WatchWorkout> {
        val records = by[RECORD].orEmpty().filter { it.timeS != null }.sortedBy { it.timeS }
        // One for each sport of a triathlon.
        return by[SESSION].orEmpty().mapNotNull { s ->
            val start = s.time(2) ?: return@mapNotNull null
            val seconds = s.scaled(7, 1000.0) ?: s.scaled(8, 1000.0) ?: return@mapNotNull null
            val end = maxOf(start + Math.round(seconds), start + 1)
            workout(s, start, end, records.filter { it.timeS!! in start..end })
        }
    }

    private fun workout(s: FitMessage, start: Long, end: Long, records: List<FitMessage>): WatchWorkout {
        val number = s.int(5) ?: 0
        val sport = Sport.of(number, s.int(6) ?: 0)
        val powers = records.mapNotNull { it.int(7) }
        val total = s.int(11)
        return WatchWorkout(
            start, end, sport.type, sport.name, sport.treadmill,
            activeS = s.scaled(8, 1000.0)?.let(Math::round),
            // The app counts what a workout burns on top of just being there.
            kcal = total?.let { it - (s.int(196) ?: 0) }?.takeIf { it > 0 }?.toDouble(),
            distanceM = s.scaled(9, 100.0)?.takeIf { it > 0 },
            // A stride is two steps.
            steps = if (number in ON_FOOT) s.whole(10)?.times(2) else null,
            climbM = s.int(22)?.toDouble(),
            heartRateAvg = s.int(16)?.toDouble(), heartRateMax = s.int(17)?.toDouble(),
            powerAvg = s.int(20)?.toDouble()?.takeIf { it > 0 } ?: powers.takeIf { l -> l.any { it > 0 } }?.average()?.roundToInt()?.toDouble(),
            powerMax = s.int(21)?.toDouble()?.takeIf { it > 0 } ?: powers.maxOrNull()?.toDouble()?.takeIf { it > 0 },
            cadenceAvg = if (number == CYCLING) s.int(18)?.toDouble()?.takeIf { it > 0 } else null,
            route = records.mapNotNull { r ->
                val lat = r.scaled(0, SEMICIRCLES) ?: return@mapNotNull null
                val lon = r.scaled(1, SEMICIRCLES) ?: return@mapNotNull null
                // Zero and zero is a watch that has not found itself yet.
                if (lat == 0.0 && lon == 0.0) null else listOfNotNull(r.timeS!!.toDouble(), lat, lon, r.scaled(78, 5.0, 500.0) ?: r.scaled(2, 5.0, 500.0))
            },
            heartRate = records.mapNotNull { r -> r.int(3)?.takeIf { it > 0 }?.let { listOf(r.timeS!!.toDouble(), it.toDouble()) } },
            speed = records.mapNotNull { r -> (r.scaled(73, 1000.0) ?: r.scaled(6, 1000.0))?.let { listOf(r.timeS!!.toDouble(), it) } },
        )
    }

    private const val CYCLING = 2
    private val ON_FOOT = setOf(1, 11, 17)
    /** A half turn of the earth is 2^31 of them. */
    private const val SEMICIRCLES = 2147483648.0 / 180
}
