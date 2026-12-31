// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.shared.fit

import app.fittrack.shared.fit.Samples.MIDNIGHT
import app.fittrack.shared.fit.Samples.T
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.shared.health.HealthImport
import app.fittrack.shared.health.SleepStage
import app.fittrack.shared.health.TrackState
import app.fittrack.shared.health.WatchStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.ZoneOffset

class FitReadingsTest {
    @get:Rule val folder = TemporaryFolder()
    private val store by lazy { WatchStore(folder.newFolder(), zone = { ZoneOffset.UTC }) }
    private val day = LocalDate.of(2025, 12, 25)

    @Test fun `a run with its route`() {
        val w = FitReadings.of(Samples.run()).workouts.single()
        val track = w.track()
        assertEquals(1201, track.points.size)
        assertEquals(4.6, track.points.first().lat, 1e-6)
        assertEquals(-74.08, track.points.first().lon, 1e-6)
        assertEquals(2600.0, track.points.first().alt!!, 0.2)
        assertEquals(3600.0, track.distanceM(), 5.0)
        assertEquals(3.0, track.speeds[100].v, 0.0)
        assertEquals(1080L, w.activeS)
        assertEquals("without what resting would have burnt", 260.0, w.kcal!!, 0.0)
        assertEquals(3200L, w.steps)
        assertNull("no power meter", w.powerAvg)
        assertEquals(139.0, w.heartRateAvg!!, 0.0)
        assertEquals(48.3, FitReadings.of(Samples.run()).days.single().vo2Max!!, 1e-9)
    }

    @Test fun `an indoor ride with power`() {
        store.add(FitReadings.of(Samples.ride()))
        val e = store.snapshot(day, (T + 3600) * 1000, "Edge").exercises.single()
        assertEquals(ActivityType.CYCLING_INDOOR, e.type)
        assertEquals(TrackState.HEART_RATE, e.track)
        assertEquals(mapOf(Metric.POWER_AVG to 205.0, Metric.POWER_MAX to 210.0, Metric.CADENCE_AVG to 88.0), e.more)
        assertNull(e.steps)
    }

    @Test fun `a day adds up, and midnight belongs to the day before`() {
        store.add(FitReadings.of(Samples.day()))
        store.add(FitReadings.of(Samples.hrv()))
        // Told a second time, as with a file that has grown.
        store.add(FitReadings.of(Samples.day()))
        val (first, second) = store.snapshot(day, (MIDNIGHT + 90_000) * 1000, "Watch").days
        assertEquals("walked and run, not cycled", 6900L, first.steps)
        assertEquals(5500.0, first.distanceM!!, 0.0)
        assertEquals(40L, second.steps)
        assertEquals(48.0, first.restingHeartRate!!, 0.0)
        assertEquals(96.0, first.oxygenPct!!, 0.0)
        assertEquals(52.5, first.wellness.getValue(Metric.HEART_RATE_VARIABILITY), 0.0)
        assertEquals(22.0, first.wellness.getValue(Metric.STRESS), 0.0)
        assertEquals(62.0, first.wellness.getValue(Metric.BODY_BATTERY), 0.0)
        assertEquals(14.5, first.wellness.getValue(Metric.RESPIRATORY_RATE), 0.0)
        val beats = store.heartRate(MIDNIGHT * 1000, (MIDNIGHT + 90_000) * 1000)
        assertEquals("times stay in order over the edge of 16 bits", 26, beats.size)
        assertEquals((MIDNIGHT + 3720 + 24 * 3000) * 1000, beats.last().first)
        val steps = store.steps(MIDNIGHT * 1000, (MIDNIGHT + 86_400) * 1000)
        assertEquals(listOf(500, 1000, 900, 4500), steps.map { it.second })
        assertEquals(60.0, store.latest(day).getValue(Metric.BODY_BATTERY).second, 0.0)
    }

    @Test fun `a night and a nap`() {
        store.add(FitReadings.of(Samples.night()))
        store.add(FitReadings.of(Samples.night()))
        val (night, nap) = store.snapshot(day.minusDays(1), T * 1000 + 40_000_000, "Watch").sleeps
        assertEquals((MIDNIGHT - 3600) * 1000, night.startEpochMs)
        assertEquals(mapOf(SleepStage.LIGHT to 60.0, SleepStage.DEEP to 30.0, SleepStage.AWAKE to 10.0, SleepStage.REM to 20.0), night.stageMinutes)
        assertEquals(1_500_000L, nap.endEpochMs - nap.startEpochMs)
        assertTrue(nap.stageMinutes.isEmpty())
    }

    @Test fun `becomes records of the activity log`() {
        listOf(Samples.run(), Samples.day(), Samples.night(), Samples.hrv()).forEach { store.add(FitReadings.of(it)) }
        val import = HealthImport("garmin", "1", "ga-", "Garmin")
        val snapshot = store.snapshot(day.minusDays(1), (MIDNIGHT + 90_000) * 1000, "Forerunner 165")
        val plan = import.plan(snapshot, emptyList(), 1)
        val run = plan.emit.filterIsInstance<SessionRecord>().single { it.activity == ActivityType.RUNNING }
        assertEquals(1080L, run.activeSeconds)
        assertEquals(HealthImport.TRACK_ROUTE, run.tags[HealthImport.TAG_TRACK])
        assertEquals(store.workouts().single().id, HealthImport.exerciseId(run.id))
        assertTrue(plan.emit.filterIsInstance<SampleRecord>().any { it.metric == Metric.VO2_MAX && it.value == 48.3 })
        assertTrue("nothing changes the second time", import.plan(snapshot, plan.emit, 2).isEmpty)
        val without = import.plan(snapshot.copy(days = snapshot.days.map { it.copy(wellness = emptyMap()) }), plan.emit, 3)
        assertTrue("values that are gone are taken back", without.retract.isNotEmpty() && without.retract.all { r -> HealthImport.WELLNESS.values.any { "ga-$it-" in r } })
    }

    @Test fun `big endian, short times and fields of other apps`() {
        val hr = FitWriter.u8(3, 100)
        val f = FitWriter(FileType.ACTIVITY, T)
            .define(1, 20, FitWriter.at(T), hr, FitWriter.u16(7, 0x1234), bigEndian = true, developer = 3)
            .data(1, FitWriter.at(T), hr, FitWriter.u16(7, 0x1234), bigEndian = true, extra = byteArrayOf(1, 2, 3))
            .define(2, 20, hr)
            .data(0x80 or (2 shl 5) or (((T - GARMIN_EPOCH + 5) and 31).toInt()), hr)
            .data(0x80 or (2 shl 5) or (((T - GARMIN_EPOCH + 31) and 31).toInt()), hr)
            .toBytes()
        val m = Fit.parse(f, setOf(20))
        assertEquals(listOf(T, T + 5, T + 31), m.map { it.timeS })
        assertEquals(0x1234, m[0].int(7))
        assertEquals("two files after each other", 6, Fit.parse(f + f, setOf(20)).size)
        assertTrue(runCatching { Fit.parse(f.copyOf(f.size - 5), setOf(20)) }.exceptionOrNull() is FitException)
        assertTrue(runCatching { Fit.parse(f.also { it[30] = (it[30] + 1).toByte() }, setOf(20)) }.exceptionOrNull() is FitException)
    }
}
