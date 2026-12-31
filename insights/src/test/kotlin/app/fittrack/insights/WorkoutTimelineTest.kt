package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutTimelineTest {
    private val t0 = 1_800_000_000_000L
    private val trainer = Provenance("trainer", "1", "KICKR", "smart_trainer")
    private fun sensor(name: String) = Provenance("trainer", "1", name, "ble_sensor")
    private fun points(seconds: IntProgression, value: (Int) -> Double) = seconds.map { SeriesRecord.Point(t0 + it * 1000L, value(it)) }
    private fun hr(s: Int) = 120.0 + s / 20
    private val ride = SessionRecord(trainer, "r", ActivityType.CYCLING_INDOOR, "Ride", t0, t0 + 600_000, 600, emptyMap())

    @Test fun putsPowerAndHeartRateOfTheRideOnOneClock() {
        val records = listOf(
            ride,
            SeriesRecord(trainer, Metric.HEART_RATE, points(0..600) { hr(it) }),
            SeriesRecord(trainer, Metric.POWER, points(0..600) { 200.0 }),
            SeriesRecord(trainer, Metric.TARGET_POWER, points(0..600) { 210.0 }),
            // The next ride of the day and another plugin's data stay out.
            SeriesRecord(trainer, Metric.POWER, points(700..900) { 999.0 }),
            SeriesRecord(trainer.copy(pluginId = "gym"), Metric.HEART_RATE, points(0..600) { 60.0 }),
        )
        val t = WorkoutTimeline.build(ride, records)
        assertEquals(listOf(LaneKind.POWER, LaneKind.HEART_RATE), t.lanes.map { it.kind })
        assertEquals(listOf("KICKR"), t.lanes[0].traces.map { it.source })
        assertEquals(200.0, t.lanes[0].traces[0].at(t0 + 300_000)!!, 0.0)
        assertEquals(210.0, t.lanes[0].target!!.at(t0 + 300_000)!!, 0.0)
        assertEquals(135.0, t.lanes[1].traces[0].at(t0 + 300_000)!!, 0.0)
    }

    @Test fun aStrapIsShownOnceUnderItsOwnNameButATrainersOwnPowerStaysNextToThePedals() {
        val records = listOf(
            ride,
            SeriesRecord(trainer, Metric.HEART_RATE, points(0..600) { hr(it) }),
            SeriesRecord(sensor("Strap"), Metric.HEART_RATE, points(0..600 step 5) { hr(it) }),
            SeriesRecord(trainer, Metric.POWER, points(0..600) { 200.0 }),
            SeriesRecord(sensor("Pedals"), Metric.POWER, points(0..600 step 5) { 215.0 }),
        )
        val t = WorkoutTimeline.build(ride, records)
        assertEquals(listOf("KICKR", "Pedals"), t.lanes.first { it.kind == LaneKind.POWER }.traces.map { it.source })
        assertEquals(listOf("Strap"), t.lanes.first { it.kind == LaneKind.HEART_RATE }.traces.map { it.source })
    }

    @Test fun bandHeartRateReplacesItsCoarseLiveCopy() {
        val live = points(5..600 step 60) { 130.0 }
        val records = listOf(
            ride,
            SeriesRecord(trainer, Metric.POWER, points(0..600) { 200.0 }),
            SeriesRecord(trainer, Metric.HEART_RATE, live),
            SeriesRecord(sensor("Band (Gadgetbridge)"), Metric.HEART_RATE, live),
        )
        val band = ExtraTrace(LaneKind.HEART_RATE, "Band (Gadgetbridge)", points(0..600 step 60) { 128.0 }, insteadOf = "Gadgetbridge")
        val lane = WorkoutTimeline.build(ride, records, listOf(band)).lanes.first { it.kind == LaneKind.HEART_RATE }
        assertEquals(1, lane.traces.size)
        assertEquals(128.0, lane.traces[0].at(t0 + 30_000)!!, 0.0)
    }

    @Test fun aRideStoredAgainIsNotDrawnTwiceAndMilesConvert() {
        val speed = SeriesRecord(trainer, Metric.SPEED, points(0..600 step 10) { 30.0 })
        val lane = WorkoutTimeline.build(ride, listOf(ride, speed, speed), miles = true).lanes.single()
        assertEquals(61, lane.traces.single().points.size)
        assertEquals("mph", lane.unit)
        assertEquals(18.64, lane.traces[0].at(t0)!!, 0.01)
    }

    @Test fun aPauseIsAHoleAndLongRidesAreThinned() {
        val trace = TimelineTrace("KICKR", points(0..200) { 100.0 } + points(400..600) { 300.0 })
        assertNull(trace.at(t0 + 300_000))
        val lines = trace.stretches(t0, t0 + 600_000, 10_000)
        assertEquals(2, lines.size)
        assertTrue(lines.all { it.size in 20..22 })
        assertEquals(setOf(100.0, 300.0), lines.flatten().map { it.value }.toSet())
        // One reading a minute, as from a band, is a line, not a row of dots.
        assertEquals(1, TimelineTrace("Band", points(0..600 step 60) { 120.0 }).stretches(t0, t0 + 600_000, 1_000).size)
    }

    @Test fun nothingMeasuredGivesNoLanes() {
        val zeros = SeriesRecord(trainer, Metric.CADENCE, points(0..600) { 0.0 })
        assertEquals(emptyList<TimelineLane>(), WorkoutTimeline.build(ride, listOf(ride, zeros)).lanes)
    }

    /** A device with a wrong clock (here 1970) must not stretch the clock of the charts over years: drawing that froze the app. */
    @Test fun valuesFarFromTheWorkoutStayOff() {
        val wrong = (0..300).map { SeriesRecord.Point(it * 1000L, 500.0) }
        val right = points(0..600 step 10) { 500.0 + it / 100 }
        val t = WorkoutTimeline.build(ride, listOf(ride), listOf(ExtraTrace(LaneKind.ALTITUDE, "Band", wrong + right), ExtraTrace(LaneKind.HEART_RATE, "Band", wrong.map { it.copy(value = 90.0) })))
        assertEquals(t0, t.startMs)
        assertEquals(t0 + 600_000, t.endMs)
        assertEquals(right.size, t.lanes.single { it.kind == LaneKind.ALTITUDE }.traces.single().points.size)
        assertTrue(t.lanes.none { it.kind == LaneKind.HEART_RATE })
    }
}
