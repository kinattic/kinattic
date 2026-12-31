package app.fittrack.app

import android.Manifest
import android.app.Application
import android.app.job.JobScheduler
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import app.fittrack.app.plugins.HostContext
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.insights.DashboardBuilder
import app.fittrack.insights.Records
import app.fittrack.phone.android.CounterMark
import app.fittrack.phone.android.PhonePlugin
import app.fittrack.phone.android.StepMinutes
import app.fittrack.phone.android.StepRecording
import app.fittrack.phone.android.StepSpan
import app.fittrack.phone.android.StepsTogether
import app.fittrack.phone.android.Walks
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.HostState
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.RecordingSource
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.shared.android.OwnSteps
import app.fittrack.shared.health.WatchContent
import app.fittrack.shared.health.WatchMinute
import app.fittrack.shared.health.WatchStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** The phone stands in for a watch that stayed at home, and never counts next to one that was worn. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhoneStepsTest {
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val phone get() = app.phone.controller

    // Yesterday, so that every walk is over whatever the time is now.
    private val day = LocalDate.now(ZoneId.systemDefault()).minusDays(1)
    private fun at(hour: Int, minute: Int = 0) = day.atTime(hour, minute).atZone(ZoneId.systemDefault()).toEpochSecond()
    private fun walked(from: Long, minutes: Int, steps: Int = 105) = List(minutes) { WatchMinute(from + it * 60L, steps, Walks.distanceM(steps, 180.0)) }
    private fun find(minutes: List<WatchMinute>, now: Long = at(23)) = Walks.find(minutes, now) { 80.0 }

    private fun phoneCounted(minutes: List<WatchMinute>) = WatchStore(File(app.filesDir, "phone")).add(WatchContent(minutes = minutes))
    private fun log(days: Long = 2) = runBlocking { phone.log(days) }
    private fun live() = app.records.live.value
    private fun walks() = live().filterIsInstance<SessionRecord>().filter { it.provenance.pluginId == PhonePlugin.ID }
    private fun counted() = Records.workouts(live())
    private fun watchWalk(from: Long, to: Long, id: String = "hc-ex-1~a") = SessionRecord(
        Provenance(HealthConnectPlugin.ID, "1", "Watch", Provenance.KIND_AGGREGATOR), id, ActivityType.OTHER, "Workout", from * 1000, to * 1000, to - from,
        mapOf(Metric.ACTIVE_ENERGY_BURNED to 150.0),
    )

    // ---- the counter ----

    private fun mark(total: Long, minute: Double, boot: Int = 1) = CounterMark(boot, total, (at(9) * 1000 + minute * 60_000).toLong())

    @Test fun `steps go into the minute they were taken in`() {
        assertEquals(mapOf(at(9, 1) to 12), StepMinutes.between(mark(100, 1.0), mark(112, 1.2), 0))
        // Five minutes handed over in one go.
        val five = StepMinutes.between(mark(0, 0.0), mark(500, 4.9), 0)
        assertEquals(List(5) { 100 }, five.values.toList())
        // An hour at the desk, then a few steps.
        assertEquals(mapOf(at(10) to 20), StepMinutes.between(mark(0, 0.0), mark(20, 60.0), 0))
        // The app was not running for an hour of walking.
        val hour = StepMinutes.between(mark(0, 0.0), mark(6001, 59.5), 0)
        assertEquals(60, hour.size)
        assertEquals(6001, hour.values.sum())
    }

    @Test fun `the counter starts again with the phone`() {
        assertEquals(40, StepMinutes.between(mark(5000, 0.0), mark(40, 30.0, boot = 2), at(9, 29) * 1000).values.sum())
        assertEquals(40, StepMinutes.between(mark(5000, 0.0), mark(40, 30.0), at(9, 29) * 1000).values.sum())
        assertTrue("two days unseen", StepMinutes.between(mark(0, 0.0), mark(9000, 2 * 1440.0), 0).isEmpty())
        assertEquals(CounterMark(3, 77, 5), CounterMark.decode(CounterMark(3, 77, 5).encode()))
        assertNull(CounterMark.decode("x")); assertNull(CounterMark.decode(null))
    }

    // ---- walks ----

    @Test fun `a walk is found, with a short stop in it`() {
        val w = find(walked(at(9), 12) + walked(at(9, 14), 16)).single()
        assertEquals(ActivityType.WALKING, w.type)
        assertEquals(at(9) * 1000, w.startEpochMs)
        assertEquals(at(9, 30) * 1000, w.endEpochMs)
        assertEquals(28 * 60L, w.activeSeconds)
        assertEquals(28 * 105L, w.steps)
        assertEquals(28 * 105 * 1.8 * 0.414, w.distanceM!!, 0.01)
        assertEquals("half a kcal per kg and km", 80 * w.distanceM!! / 1000 * 0.5, w.activeKcal!!, 0.01)
    }

    @Test fun `moving about the house is no walk, and a run is a run`() {
        assertTrue(find(walked(at(9), 60, 30)).isEmpty())
        assertTrue(find(walked(at(9), 9)).isEmpty())
        assertTrue("on and off", find((0 until 10).flatMap { walked(at(9, it * 4), 1) }).isEmpty())
        assertEquals(2, find(walked(at(9), 12) + walked(at(9, 20), 12)).size)
        assertEquals(ActivityType.RUNNING, find(walked(at(9), 20, 165)).single().type)
        assertTrue("may still go on", find(walked(at(9), 20), now = at(9, 25)).isEmpty())
    }

    // ---- next to a watch ----

    @Test fun `without a watch the walk counts, and only once however often it is looked for`() {
        phoneCounted(walked(at(9), 30))
        log(); log(5); log()
        val w = walks().single()
        assertEquals("Walk", w.title)
        assertEquals(Provenance.KIND_PHONE, w.provenance.deviceKind)
        assertEquals(listOf(w.id), counted().map { it.id })
        assertEquals(3150.0, Records.stepsPerDay(live().filterIsInstance<SampleRecord>()) { day }[day]!!, 0.0)
    }

    @Test fun `a watch that syncs later takes over, and keeps its walk`() {
        phoneCounted(walked(at(9), 30))
        log()
        app.records.append(watchWalk(at(9, 1), at(9, 32)))
        assertEquals(listOf("hc-ex-1~a"), counted().map { it.id })
        assertEquals("hc-ex-1~a", Records.countedInstead(walks().single(), live())?.id)
        // The phone's copy changes: withdrawing the old one must not take the watch's along.
        phoneCounted(walked(at(9, 30), 5))
        log()
        assertEquals(35 * 60L, walks().single().activeSeconds)
        assertEquals(listOf("hc-ex-1~a"), counted().map { it.id })
    }

    @Test fun `only the time nothing else recorded counts`() {
        phoneCounted(walked(at(9), 60))
        log()
        val all = walks().single()
        // Its battery died after half an hour. The overlap is under half of either, or all of one: never twice.
        app.records.append(watchWalk(at(8, 30), at(9, 20)))
        val rest = counted().single { it.provenance.pluginId == PhonePlugin.ID }
        assertEquals(40 * 60L, rest.activeSeconds)
        assertEquals(all.summary.getValue(Metric.ACTIVE_ENERGY_BURNED) * 40 / 60, rest.summary.getValue(Metric.ACTIVE_ENERGY_BURNED), 0.01)
        assertNull(Records.countedInstead(all, live()))
        // One started in KinAttic covers the rest.
        app.records.append(watchWalk(at(9, 15), at(10), "run").copy(provenance = Provenance("app.fittrack.source.run", "1", "phone", "gps")))
        assertEquals(setOf("hc-ex-1~a", "run"), counted().map { it.id }.toSet())
        // The band's card goes on showing what the band recorded.
        assertEquals("hc-ex-1~a", DashboardBuilder().build(live(), System.currentTimeMillis()).vitals?.lastActivity?.id)
    }

    @Test fun `a deleted workout does not come back as the phone's walk`() {
        phoneCounted(walked(at(9), 30) + walked(at(15), 30))
        log()
        app.records.append(watchWalk(at(9), at(9, 30)))
        app.deleteWorkout(live().filterIsInstance<SessionRecord>().first { it.id == "hc-ex-1~a" })
        assertEquals(listOf(at(15) * 1000), counted().map { it.startEpochMs })
        app.deleteWorkout(walks().single())
        log(); log(5)
        assertEquals(emptyList<SessionRecord>(), counted())
    }

    @Test fun `steps of the watch and the phone are put together without doubles`() {
        // The watch was worn until 12, with a gap in it, and the phone was there all day.
        val watch = walked(at(9), 30) + walked(at(11, 30), 30)
        val worn = watch.map { it.time * 1000 }
        assertEquals(6300L + 30 * 105, StepsTogether.of(6300, worn, watch + walked(at(15), 30)))
        assertNull("worn all along", StepsTogether.of(6300, worn, watch))
        assertNull("not worn at all", StepsTogether.of(0, emptyList(), watch))

        app.bandSource = object : RecordingSource {
            override val connected = true
            override suspend fun recorded(metric: Metric, fromMs: Long, toMs: Long) =
                mapOf("Watch" to if (metric == Metric.STEPS) watch.filter { it.time * 1000 in fromMs..toMs }.map { SeriesRecord.Point(it.time * 1000, it.steps.toDouble()) } else emptyList())
            override fun requestSync() = false
        }
        phoneCounted(watch + walked(at(15), 30))
        log(); log()
        val samples = live().filterIsInstance<SampleRecord>()
        assertEquals(9450.0, samples.single { it.metric == Metric.STEPS_TOGETHER }.value, 0.0)
        // It turns out that the watch was worn in the afternoon too.
        app.bandSource = object : RecordingSource {
            override val connected = true
            override suspend fun recorded(metric: Metric, fromMs: Long, toMs: Long) =
                mapOf("Watch" to if (metric == Metric.STEPS) (watch + walked(at(15), 30)).filter { it.time * 1000 in fromMs..toMs }.map { SeriesRecord.Point(it.time * 1000, it.steps.toDouble()) } else emptyList())
            override fun requestSync() = false
        }
        log()
        assertTrue(live().none { it is SampleRecord && it.metric == Metric.STEPS_TOGETHER })
    }

    // ---- on and off ----

    private fun until(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!done()) { assertTrue("did not happen", System.currentTimeMillis() < end); Thread.sleep(20) }
    }

    private class Recorder : StepRecording {
        val spans = java.util.concurrent.CopyOnWriteArrayList<StepSpan>()
        @Volatile var allowed = true
        override fun supported() = true
        override fun available() = allowed
        override suspend fun read(fromMs: Long, toMs: Long) = spans.filter { it.toMs > fromMs && it.fromMs < toMs }
        fun walk(fromS: Long, minutes: Int) = (0 until minutes step 5).forEach { spans += StepSpan((fromS + it * 60) * 1000, (fromS + it * 60 + 300) * 1000 - 1, 525) }
    }

    @Test fun `the phone writes the steps down itself, and the app only fetches them`() {
        val recorder = Recorder().apply { allowed = false }
        val now = System.currentTimeMillis()
        val file = File(app.noBackupFilesDir, "phone-recorded.txt")
        // Google Play services wrote them down before, and that was last read six days ago.
        val former = File(app.noBackupFilesDir, "phone-recording.txt").apply { writeText("${now - 9 * 86_400_000L},$now,${now - 6 * 86_400_000L}") }
        val plugin = PhonePlugin(app, recorder)
        plugin.attach(HostContext(app, plugin.manifest, app.records, app.sensors.hub, app.planner.assist, app.exchange) {})
        val jobs = app.getSystemService(JobScheduler::class.java)
        try {
            assertFalse(former.exists())
            plugin.onHostState(HostState(enabled = true, visible = false))
            assertEquals("has to be allowed first", PluginStatus.State.NEEDED, plugin.status(emptyList()).state)
            assertFalse(plugin.controller.state.value.counting)
            // Being off clears the file in the background: not after the one below is written.
            until { !file.exists() }

            recorder.allowed = true
            file.writeText("${now - 6 * 86_400_000L},${now - 6 * 86_400_000L}")
            // On since six days ago, and nobody opened the app: a walk before that, one five days ago and one yesterday.
            recorder.walk(at(9) - 7 * 86_400L, 30)
            recorder.walk(at(9) - 4 * 86_400L, 30)
            recorder.walk(at(9), 30)
            plugin.onHostState(HostState(enabled = true, visible = false))
            runBlocking { plugin.controller.collect(); plugin.controller.collect() }
            // The fetch that turning it on started may be the one that logs the older walk.
            until { walks().size == 2 }
            assertEquals(listOf(3150L, 3150L), walks().map { it.summary.getValue(Metric.STEPS).toLong() })
            assertEquals(PluginStatus.State.READY, plugin.status(emptyList()).state)
            assertTrue("the app need not run", jobs.allPendingJobs.none { it.service.className.endsWith("CollectJob") })
            assertNull(shadowOf(app).nextStartedService)
            assertEquals("each only once", 2, counted().size)

            plugin.onHostState(HostState(enabled = false, visible = false))
            until { !file.exists() }
            // What was walked while it was off is not looked up later.
            recorder.walk(at(15), 30)
            plugin.onHostState(HostState(enabled = true, visible = false))
            until { file.exists() }
            runBlocking { plugin.controller.collect() }
            assertEquals(2, walks().size)
        } finally { plugin.close() }
    }

    @Test fun `without the steps permission of Health Connect it goes on with the counter, and says so`() {
        shadowOf(app as Application).grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)
        shadowOf(app.getSystemService(Context.SENSOR_SERVICE) as SensorManager).addSensor(ShadowSensor.newInstance(Sensor.TYPE_STEP_COUNTER))
        val plugin = PhonePlugin(app, Recorder().apply { allowed = false })
        plugin.attach(HostContext(app, plugin.manifest, app.records, app.sensors.hub, app.planner.assist, app.exchange) {})
        val jobs = app.getSystemService(JobScheduler::class.java)
        try {
            plugin.onHostState(HostState(enabled = true, visible = false))
            assertTrue(plugin.controller.state.value.counting)
            assertEquals(PluginStatus.State.NEEDED, plugin.status(emptyList()).state)
            until { jobs.allPendingJobs.any { it.service.className.endsWith("CollectJob") } }
        } finally { plugin.close() }
    }

    @Test fun `the phone's own steps in Health Connect are told from a band's`() = runBlocking {
        val phones = OwnSteps.origin(app)
        assertTrue(phones("android"))
        assertTrue(phones("com.android.healthconnect.phone.jd5bdd37e1a8d3667a05d0abebfc4a89e"))
        assertFalse(phones("nodomain.freeyourgadget.gadgetbridge"))
        assertFalse(phones("com.sec.android.app.shealth"))
    }

    @Test fun `no permission for a health service is left`() {
        val asked = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse("android.permission.FOREGROUND_SERVICE_HEALTH" in asked)
        assertTrue(Manifest.permission.RECEIVE_BOOT_COMPLETED in asked)
    }

    @Test fun `it counts once allowed, until it is turned off`() {
        assertFalse(phone.state.value.counting)
        assertEquals("no counter in this phone", PluginStatus.State.NEEDED, app.phone.status(emptyList()).state)
        val sensors = shadowOf(app.getSystemService(Context.SENSOR_SERVICE) as SensorManager)
        val counter = ShadowSensor.newInstance(Sensor.TYPE_STEP_COUNTER)
        sensors.addSensor(counter)
        shadowOf(app as Application).grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)
        val plugin = PhonePlugin(app)
        plugin.attach(HostContext(app, plugin.manifest, app.records, app.sensors.hub, app.planner.assist, app.exchange) {})
        try {
            plugin.onHostState(HostState(enabled = true, visible = false))
            assertTrue(plugin.controller.state.value.counting)
            until { sensors.listeners.isNotEmpty() }
            assertNull("no service, so no notification", shadowOf(app).nextStartedService)
            fun shows(total: Float) = sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(counter).setValues(floatArrayOf(total)).setTimestamp(SystemClock.elapsedRealtimeNanos()).build())
            shows(1000f)
            Thread.sleep(5)
            shows(1042f)
            until { plugin.controller.state.value.stepsToday > 0 }
            assertEquals("what was counted before it was on is not taken over", 42, plugin.controller.state.value.stepsToday)
            plugin.onHostState(HostState(enabled = false, visible = false))
            assertFalse(plugin.controller.state.value.counting)
            until { sensors.listeners.isEmpty() }
        } finally { plugin.close() }
        assertNotNull(app.plugin(PhonePlugin.ID))
    }
}
