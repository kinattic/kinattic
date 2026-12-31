package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.MarkerRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class CollectedDataTest {
    private val day = LocalDate.of(2026, 12, 20)
    private val midnight = day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun at(h: Int, m: Int = 0, s: Int = 0) = midnight + (h * 3600 + m * 60 + s) * 1000L
    private val band = Provenance("band", "1", "Band", Provenance.KIND_AGGREGATOR)
    private val run = Provenance("run", "1", "phone", "gps")
    private val strap = Provenance("run", "1", "Strap", "ble_sensor")
    private fun sourceOf(p: Provenance) = if (p.deviceKind == "ble_sensor") DataSource("sensors", p.device) else DataSource(p.pluginId)
    private fun build(vararg r: Record) = CollectedData.build(r.toList(), ::sourceOf, ZoneOffset.UTC)
    private fun CollectedData.days(key: String) = days(kind(key)!!)
    private fun beats(from: Long, n: Int, stepMs: Long = 5000, bpm: (Int) -> Double) = (0 until n).map { SeriesRecord.Point(from + it * stepMs, bpm(it)) }
    private fun session(p: Provenance, id: String, from: Long, to: Long, summary: Map<Metric, Double>, type: ActivityType = ActivityType.RUNNING, tags: Map<String, String> = emptyMap()) =
        SessionRecord(p, id, type, id, from, to, (to - from) / 1000, summary, tags = tags)

    @Test fun aBandsDayIsOneEntryWithItsRange() {
        val d = build(
            SampleRecord(band, Metric.HEART_RATE_AVG, midnight, 72.0), SampleRecord(band, Metric.HEART_RATE_MIN, midnight, 50.0), SampleRecord(band, Metric.HEART_RATE_MAX, midnight, 150.0),
        ).days("HEART_RATE").single()
        assertEquals(listOf(72.0, 50.0, 150.0), listOf(d.value, d.low, d.high))
        assertTrue(d.entries.single().wholeDay)
    }

    @Test fun aDaysTotalAlreadyHoldsItsWorkoutsAndSourcesAreNeverAddedUp() {
        val data = build(
            SampleRecord(band, Metric.DISTANCE, midnight, 9000.0),
            session(band, "band run", at(18), at(19), mapOf(Metric.DISTANCE to 5000.0)),
            session(run, "run", at(18), at(19), mapOf(Metric.DISTANCE to 5100.0)),
        )
        assertEquals(mapOf("band" to 9.0, "run" to 5.1), data.days("DISTANCE").associate { it.source.pluginId to Math.round(it.value * 10) / 10.0 })
    }

    @Test fun aStrapsBeatsAreItsOwnAndAlsoOnTheRunsPage() {
        val r = session(run, "run", at(18), at(18, 10), mapOf(Metric.HEART_RATE_AVG to 140.0, Metric.HEART_RATE_MAX to 160.0))
        val data = build(
            r, SeriesRecord(strap, Metric.HEART_RATE, beats(at(18), 100) { 130.0 + it % 20 }),
            // The run keeps the same values once more; and a deleted run left its beats behind.
            SeriesRecord(run, Metric.HEART_RATE, beats(at(18), 100) { 130.0 + it % 20 }),
            SeriesRecord(strap, Metric.HEART_RATE, beats(at(20), 100) { 99.0 }),
        )
        val e = data.entries.single()
        assertEquals(DataSource("sensors", "Strap"), e.source)
        assertEquals(100, e.points.size)
        assertEquals("run", e.sessionId)
        assertEquals(1, data.of("run").entries.size)
        assertEquals(1, data.of("sensors").entries.size)
        assertTrue(data.of("band").kinds.isEmpty())
        assertEquals(listOf("run"), data.workoutsOf(e, listOf(r)).map { it.id })
    }

    @Test fun finerReadingsFillTheWorkoutThenTheHours() {
        val r = session(band, "band run", at(18, 30), at(18, 40), mapOf(Metric.HEART_RATE_AVG to 140.0, Metric.HEART_RATE_MAX to 160.0))
        val data = build(SampleRecord(band, Metric.HEART_RATE_AVG, midnight, 70.0), r)
            .plus(DataSource("band"), listOf(SeriesRecord(band, Metric.HEART_RATE, beats(at(17), 120, 60_000) { if (it in 90..100) 150.0 else 60.0 })))
        val d = data.days("HEART_RATE").single()
        assertEquals("the band's own average stays", 70.0, d.value, 0.0)
        // The whole day, 17 h, the start of 18 h up to the workout, and the workout with its own beats.
        assertEquals(listOf(1, 11, 49, 60), d.entries.map { it.readings }.sorted())
        assertEquals(11, d.entries.first { it.sessionId != null }.points.size)
        assertEquals(150.0, d.entries.first { it.sessionId != null }.high!!, 0.0)
        assertEquals(60.0, data.latest(data.kind("HEART_RATE")!!)!!.value, 0.0)
        assertEquals(at(18, 59), data.latest(data.kind("HEART_RATE")!!)!!.timeMs)
    }

    @Test fun hourlyStepsDoNotChangeTheDaysTotal() {
        val steps = listOf(SeriesRecord(band, Metric.STEPS, beats(at(9), 30, 60_000) { 10.0 }))
        assertEquals(5000.0, build(SampleRecord(band, Metric.STEPS, midnight, 5000.0)).plus(DataSource("band"), steps).days("STEPS").single().value, 0.0)
        // Before the first sync of the day, the hours are all there is; a workout in them is not added again.
        val early = build(session(band, "w", at(9), at(9, 30), mapOf(Metric.STEPS to 300.0))).plus(DataSource("band"), steps)
        assertEquals(300.0, early.days("STEPS").single().value, 0.0)
    }

    @Test fun aNightCountsForTheMorningAndBringsItsStages() {
        val d = build(session(band, "Sleep", at(0) - 3_600_000, at(6), mapOf(Metric.SLEEP_DURATION to 390.0, Metric.SLEEP_DEEP to 90.0), ActivityType.SLEEP)).days("SLEEP_DURATION").single()
        assertEquals(day, d.date)
        assertEquals(6.5, d.value, 1e-9)
        assertEquals(listOf("Deep sleep" to 90.0), d.entries.single().parts)
    }

    @Test fun aLaterDayAverageBeatsAnOlderReading() {
        val data = build(SampleRecord(band.copy(deviceKind = null), Metric.OXYGEN_SATURATION, at(8) - 86_400_000, 99.0), SampleRecord(band, Metric.OXYGEN_SATURATION, midnight, 96.0))
        val l = data.latest(data.kinds.single())!!
        assertEquals(96.0, l.value, 0.0)
        assertEquals(day, l.day)
    }

    @Test fun readingsOfAPluginThatIsGoneStayByItsOwnName() {
        val data = build(MarkerRecord(Provenance("pack:thermo", "1"), "m", "temperature", "°C", at(8), 36.8))
        assertEquals("temperature", data.kinds.single().label)
        assertEquals(36.8, data.latest(data.kinds.single())!!.value, 0.0)
    }

    @Test fun aBandsCopyLeadsToTheWorkoutItBelongsTo() {
        val own = session(run, "run", at(18), at(19), emptyMap())
        val copy = session(band, "copy", at(18), at(19), mapOf(Metric.HEART_RATE_AVG to 140.0))
        val data = build(own, copy)
        assertEquals(listOf("run"), data.workoutsOf(data.entries.single(), listOf(own, copy)).map { it.id })
        assertNull(data.kind("STEPS"))
    }
}
