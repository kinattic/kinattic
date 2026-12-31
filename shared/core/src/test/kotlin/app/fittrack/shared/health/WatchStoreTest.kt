package app.fittrack.shared.health

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class WatchStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val store by lazy { WatchStore(tmp.root) { ZoneOffset.UTC } }
    private val t0 = 1_767_261_600L // 2026-01-01 10:00
    private val day: LocalDate = Instant.ofEpochSecond(t0).atZone(ZoneOffset.UTC).toLocalDate()

    @Test fun `a minute reported in parts keeps all of them`() {
        store.add(WatchContent(minutes = listOf(WatchMinute(t0, steps = 10, heartRate = 72))))
        store.add(WatchContent(minutes = listOf(WatchMinute(t0, oxygen = 98, stress = 20))))
        assertEquals(WatchMinute(t0, steps = 10, heartRate = 72, oxygen = 98, stress = 20), store.minutes(day).single())
        assertEquals(t0 * 1000 to 98.0, store.latest(day)[Metric.OXYGEN_SATURATION])
    }

    @Test fun `steps of a stretch`() {
        store.add(WatchContent(minutes = listOf(WatchMinute(t0, 50), WatchMinute(t0 + 60, 0), WatchMinute(t0 + 120, 70), WatchMinute(t0 + 86_400, 9))))
        assertEquals(listOf(t0 * 1000 to 50, (t0 + 120) * 1000 to 70), store.steps(t0 * 1000, (t0 + 600) * 1000))
    }

    /** Walking and running are counted apart, from midnight on; at midnight comes the total of the day that ended. */
    @Test fun `counters add up to a day`() {
        val midnight = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        store.add(WatchContent(counts = listOf(
            WatchCount(t0, 6, 1000, 700.0), WatchCount(t0 + 3600, 6, 1500, 1000.0), WatchCount(t0 + 3600, 1, 400, 500.0), WatchCount(midnight, 6, 2000, 1400.0), WatchCount(midnight + 900, 6, 30, 20.0),
        )))
        val days = store.snapshot(day, (midnight + 7200) * 1000, "Watch").days
        assertEquals(listOf(2400L, 30L), days.map { it.steps })
        assertEquals(1900.0, days.first().distanceM!!, 0.01)
    }

    @Test fun `nights are split by long gaps`() {
        val h = 3600L
        val spans = listOf(SavedSleep(0, 2 * h), SavedSleep(2 * h + 600, 5 * h, deep = true), SavedSleep(9 * h, 10 * h), SavedSleep(14 * h, 14 * h + 300))
        assertEquals(listOf(2, 1), WatchStore.nights(spans).map { it.size })
    }

    @Test fun `sleep that was corrected replaces what was there`() {
        store.add(WatchContent(sleep = listOf(WatchSleep(t0, t0 + 3600, SleepStage.LIGHT))))
        store.add(WatchContent(sleep = listOf(WatchSleep(t0 + 60, t0 + 1800, SleepStage.DEEP), WatchSleep(t0 + 1800, t0 + 7200, SleepStage.REM))))
        assertEquals(listOf(SleepStage.DEEP, SleepStage.REM), store.sleep().map { it.kind })
        val night = store.snapshot(day.minusDays(1), (t0 + 86_400) * 1000, "Watch").sleeps.single()
        assertEquals(90.0, night.stageMinutes.getValue(SleepStage.REM), 0.01)
    }

    @Test fun `old minutes are forgotten`() {
        store.add(WatchContent(minutes = listOf(WatchMinute(t0, 5), WatchMinute(t0 - 10 * 86_400, 6)), counts = listOf(WatchCount(t0 - 10 * 86_400, 1, 5, 5.0))))
        store.forgetMinutesBefore(day.minusDays(5))
        assertEquals(1, store.minutes(day).size)
        assertTrue(store.minutes(day.minusDays(10)).isEmpty())
        assertTrue(File(tmp.root, "counts").list()!!.isEmpty())
    }

    @Test fun `a workout comes with its route and what a route says about it`() {
        val route = (0..600).map { listOf((t0 + it).toDouble(), 48.0 + it * 2.7e-5, 11.0, 500.0 + it / 10.0) }
        store.add(WatchContent(workouts = listOf(WatchWorkout(t0, t0 + 600, ActivityType.RUNNING, "Running", route = route, heartRate = listOf(listOf(t0 + 1.0, 120.0), listOf(t0 + 2.0, 140.0))))))
        val e = store.snapshot(day, (t0 + 700) * 1000, "Watch").exercises.single()
        assertEquals(TrackState.ROUTE, e.track)
        assertEquals(1800.0, e.routeDistanceM!!, 20.0)
        assertEquals(130.0, e.heartRateAvg!!, 0.01)
        assertTrue(e.elevationGainM!! > 40)
        assertEquals(listOf(120, 140), store.heartRate(t0 * 1000, (t0 + 5) * 1000).map { it.second })
        // Told again with other numbers: still one.
        store.add(WatchContent(workouts = listOf(WatchWorkout(t0, t0 + 660, ActivityType.RUNNING, "Running"))))
        assertEquals(t0 + 660, store.workouts().single().end)
    }

    @Test fun `a forgotten workout takes its route along and leaves the minutes`() {
        val route = (0..60).map { listOf((t0 + it).toDouble(), 48.0 + it * 2.7e-5, 11.0, 500.0) }
        store.add(WatchContent(
            minutes = listOf(WatchMinute(t0, 90, heartRate = 130)),
            workouts = listOf(WatchWorkout(t0, t0 + 600, ActivityType.RUNNING, "Running", route = route), WatchWorkout(t0 + 7200, t0 + 7800, ActivityType.RUNNING, "Running")),
        ))
        val id = store.workouts().first { it.start == t0 }.id
        assertTrue(store.tracks.load(id)!!.points.isNotEmpty())
        store.forgetWorkout(id)
        assertNull(store.tracks.load(id))
        assertEquals(listOf(t0 + 7200), store.workouts().map { it.start })
        assertEquals(130, store.minutes(day).single().heartRate)
    }

    /** Files from when the band was part of the app. */
    @Test fun `what older versions saved is still read`() {
        File(tmp.root, "minutes").mkdirs()
        File(tmp.root, "minutes/$day.csv").writeText("$t0,50,40,72,,98\n${t0 + 60},0,0,,61,")
        File(tmp.root, "workouts.json").writeText("""[{"id":7,"start":$t0,"end":${t0 + 600},"complete":true,"hasRoute":true,"hasHeartRate":true}]""")
        File(tmp.root, "sleep.json").writeText("""[{"start":${t0 - 20_000},"end":${t0 - 10_000},"deep":true}]""")
        assertEquals(WatchMinute(t0, 50, 40.0, 72, null, 98), store.minutes(day).first())
        val s = store.snapshot(day.minusDays(1), (t0 + 7200) * 1000, "Band")
        assertEquals(61.0, s.days.last().restingHeartRate!!, 0.0)
        assertEquals(1, s.sleeps.size)
        assertTrue("its numbers are only in the log, so it is left alone there", s.exercises.isEmpty() && s.unsure == setOf(t0.toString()))
        assertNull(store.workouts().single().sport)
        store.add(WatchContent(minutes = listOf(WatchMinute(t0, stress = 40))))
        assertEquals(40, store.minutes(day).first().stress)
        assertEquals(50, store.minutes(day).first().steps)
    }

    /** Saved before misread routes were left out (Dec 29): such a workout is asked for again. */
    @Test fun `a workout saved with a misread route is found`() {
        val t0 = 1_798_570_463L
        File(tmp.root, "workouts.json").writeText("""[{"start":$t0,"end":${t0 + 4020},"sport":"RUNNING","name":"Run","hasRoute":true},{"start":${t0 - 86_400},"end":${t0 - 82_800},"hasRoute":true}]""")
        store.tracks.save(WorkoutTrack(t0.toString(), (0..10).map { WorkoutTrack.Point(-8_192_000L + it * 1000, it * 1e-6, 0.0) }))
        store.tracks.save(WorkoutTrack((t0 - 86_400).toString(), (0..10).map { WorkoutTrack.Point((t0 - 86_400 + it) * 1000, 50.75 + it * 1e-5, 6.16) }))
        assertEquals(setOf(t0), store.misreadRoutes())
    }
}
