package app.fittrack.app

import android.bluetooth.BluetoothGattCharacteristic
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.plugins.DeviceConversation
import app.fittrack.app.plugins.DeviceMemory
import app.fittrack.app.plugins.DeviceRadio
import app.fittrack.app.plugins.Watch
import app.fittrack.app.plugins.WatchFolders
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.bandCard
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.app.ui.cardChoices
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.insights.DashboardBuilder
import app.fittrack.insights.LaneKind
import app.fittrack.insights.Records
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SensorPrecision
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.WorkoutControl
import app.fittrack.pluginkit.BandReplay
import app.fittrack.pluginkit.ConnectedDevice
import app.fittrack.pluginkit.DeviceAction
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.LiveBody
import app.fittrack.pluginkit.LiveSport
import app.fittrack.pluginkit.SportSession
import app.fittrack.pluginkit.LiveState
import app.fittrack.run.android.RunPlugin
import app.fittrack.shared.android.ScannedDevice
import app.fittrack.shared.health.TrackStore
import app.fittrack.shared.health.WatchContent
import app.fittrack.shared.health.WatchMinute
import app.fittrack.shared.health.WatchWorkout
import app.fittrack.shared.health.WorkoutTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** Bands and watches that come as a file: what changes in the app once one is installed and paired. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WatchTest {
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val controller get() = app.watches[BAND]!!.watch
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private fun file(name: String) = ContentPack.parse(File(root, "plugins/examples/$name.fittrack").readText())

    private fun install(name: String) {
        ContentLibrary.install(file(name))
        waitFor("plugin") { app.watches[InstalledPlugins.provenanceId(name)] != null }
    }

    @Before fun installBand() = install("huawei-band")

    @After fun deleteThem() {
        listOf("huawei-band", "garmin-watch").forEach { ContentLibrary.delete(it) }
        waitFor("no plugins") { app.watches.all.value.isEmpty() }
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val limit = System.currentTimeMillis() + 10_000
        while (!done()) {
            check(System.currentTimeMillis() < limit) { "no $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun pair() {
        controller.pair(ScannedDevice("AA:BB:CC:DD:EE:FF", "HUAWEI Band 4 Pro-1A2", -50, emptySet()))
        waitFor("paired band") { controller.shown.value.connected }
    }

    private fun hubBand(precision: SensorPrecision) = app.sensors.hub.devices.value.firstOrNull { it.precision == precision }

    private val hc = Provenance(HealthConnectPlugin.ID, "1", deviceKind = Provenance.KIND_AGGREGATOR)
    private fun bandCards() = cardChoices(InstalledPlugin.list(), emptySet(), app::hasBand) { it.hasCard(app) }.map { it.id }.filter { it == BAND || it == HealthConnectPlugin.ID }

    @Test fun `phone notifications are off at first, and the choice is kept`() {
        pair()
        assertFalse(controller.notify.value.on)
        controller.setNotify(true)
        controller.notifyToggle("com.whatsapp")
        waitFor("notifications on") { controller.notify.value.on && controller.notify.value.chosen == setOf("com.whatsapp") }
        // What was chosen is there again after the app started anew.
        ContentLibrary.delete("huawei-band")
        waitFor("no plugins") { app.watches.all.value.isEmpty() }
        install("huawei-band")
        assertTrue(controller.notify.value.on)
        assertEquals(setOf("com.whatsapp"), controller.notify.value.chosen)
        controller.notifyEveryApp()
        waitFor("every app") { controller.notify.value.chosen.isEmpty() }
    }

    @Test fun `a band has a card while its device is connected`() {
        runBlocking { app.records.awaitLoaded() }
        assertEquals(emptyList<String>(), bandCards())
        app.records.append(SampleRecord(hc, Metric.STEPS, System.currentTimeMillis(), 5_000.0, "s"))
        assertEquals(listOf(HealthConnectPlugin.ID), bandCards())
        pair()
        assertEquals("Huawei Band 4 Pro", controller.state.value.paired!!.name)
        assertEquals("what is left in Health Connect is this band's", listOf(BAND), bandCards())
        val day = DashboardBuilder().build(app.records.live.value, System.currentTimeMillis())
        assertNotNull(bandCard(BAND)(app, day) {})

        // A watch that sends a night through Health Connect: both cards, each with its own numbers.
        val now = System.currentTimeMillis()
        app.records.append(SessionRecord(hc, "hc-sl-1~1", ActivityType.SLEEP, "Sleep", now + 1_000, now + 2_000, 1, emptyMap()))
        assertEquals(setOf(BAND, HealthConnectPlugin.ID), bandCards().toSet())
        assertNull("nothing from the Huawei band yet", bandCard(BAND)(app, day) {})
        assertNotNull(bandCard(HealthConnectPlugin.ID)(app, day) {})

        controller.forget()
        waitFor("band forgotten") { app.directBand == null }
        assertEquals(listOf(HealthConnectPlugin.ID), bandCards())
    }

    @Test fun `next to a paired band only what another device measured counts`() {
        val day = 86_400_000L
        val paired = 1_750_000_000_000L
        val now = paired + 10 * day
        fun has(vararg r: Record, at: Long = now) = sendsThroughApp(HealthConnectPlugin.ID, r.toList(), paired, at)
        fun sample(m: Metric, at: Long) = SampleRecord(hc, m, at, 60.0, "s$at")
        assertFalse("before the pairing", has(sample(Metric.HEART_RATE_AVG, paired - day), at = paired + day))
        assertFalse("the day of the pairing", has(sample(Metric.HEART_RATE_AVG, paired), at = paired + day))
        assertFalse("steps of the phone", has(sample(Metric.STEPS, now - day)))
        assertTrue(has(sample(Metric.HEART_RATE_AVG, now - day)))
        assertFalse("silent for over a week", has(sample(Metric.HEART_RATE_AVG, now - 8 * day)))
        fun walk(summary: Map<Metric, Double>) = SessionRecord(hc, "hc-ex-1~1", ActivityType.WALKING, "Walk", now - day, now - day + 1_800_000, 1800, summary)
        assertFalse("a phone app can log a walk", has(walk(emptyMap())))
        assertTrue(has(walk(mapOf(Metric.HEART_RATE_AVG to 90.0))))
    }

    /** A search that hears nothing ends by itself, says why, and leaves its trace in the log. */
    @Test fun `a search always ends with an answer`() {
        shadowOf(app).grantPermissions(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(app.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter).setEnabled(true)
        controller.searchMs = 1_000
        controller.startScan()
        val limit = System.currentTimeMillis() + 40_000
        while (controller.searching.value && System.currentTimeMillis() < limit) Thread.sleep(100)
        assertFalse(controller.searching.value)
        assertNotNull(controller.searchNote.value)
        assertTrue(controller.journal.value.toString(), controller.journal.value.any { "search" in it })
    }

    @Test fun `its heart rate reaches a workout and only then`() {
        pair()
        assertNull(hubBand(SensorPrecision.LATE))
        app.sensors.hub.acquire("test", SensorHub.FOR_WORKOUTS)
        waitFor("band among the sensors") { hubBand(SensorPrecision.LATE)?.connected == true }
        assertNull("not connected yet, so nothing live", hubBand(SensorPrecision.WRIST))
        app.sensors.hub.release("test")
        waitFor("band gone") { hubBand(SensorPrecision.LATE) == null }
        // A workout that has no use for a heart rate leaves the band alone.
        app.sensors.hub.acquire("test", setOf(Metric.POWER))
        waitFor("workout") { app.sensors.hub.needed.value }
        Thread.sleep(200)
        assertNull(hubBand(SensorPrecision.LATE))
        app.sensors.hub.release("test")
    }

    @Test fun `a plugin that is off is not the band`() {
        pair()
        ContentLibrary.setEnabled("huawei-band", false)
        waitFor("switched off") { app.directBand == null }
        ContentLibrary.setEnabled("huawei-band", true)
        waitFor("still paired") { app.directBand != null }
    }

    /** Soccer with the phone put away: the band's recording arrives later and the match is worked out again. */
    @Test fun `a match played without the phone is updated after the sync`() {
        runBlocking { app.records.awaitLoaded() }
        ContentLibrary.install(file("soccer"))
        try {
            val soccer = InstalledPlugins.sports.items.single()
            val start = System.currentTimeMillis() - 7_200_000
            val match = LiveSport(soccer, LiveState(soccer.id, start), LiveBody(75.0, null))
            match.tick(start + 1_800_000)
            match.finish("live-m", start + 1_800_000)!!.forEach { app.records.append(it) }
            fun stored() = app.records.live.value.filterIsInstance<SessionRecord>().filter { it.id.startsWith("live-m") }
            Thread.sleep(3_000)
            assertEquals("nothing from the band yet", "live-m", stored().single().id)

            // The band's workout began a little earlier and ran on.
            TrackStore(File(app.filesDir, "huaweiband/tracks")).save(WorkoutTrack(
                "9", points = (0..2000).map { WorkoutTrack.Point(start - 60_000 + it * 1000L, 48.0 + it * 3.0 / 111_195, 11.0) },
                speeds = (0..2000).map { WorkoutTrack.Speed(start - 60_000 + it * 1000L, 3.0) },
            ))
            val copy = SessionRecord(
                Provenance(BAND, "1", "Huawei Band 4 Pro", Provenance.KIND_AGGREGATOR), "hb-ex-9~1", ActivityType.RUNNING, "Run", start - 60_000, start + 1_940_000, 2000,
                mapOf(Metric.DISTANCE to 6000.0), tags = mapOf("source" to "Huawei Band 4 Pro", "track" to "route"),
            )
            app.records.append(copy)
            waitFor("updated match") { stored().singleOrNull()?.tags?.get(BandReplay.FROM_TAG) == "GPS" }
            val updated = stored().single()
            assertEquals(5400.0, updated.summary[Metric.DISTANCE]!!, 10.0)
            assertEquals(10.8, updated.tags.getValue("result.topSpeed").toDouble(), 0.01)
            assertEquals("one workout, not two", listOf(updated.id), Records.workouts(app.records.live.value).map { it.id })
            assertTrue("an update is not a deletion", app.records.retractedSessions().isEmpty())
            val lane = runBlocking { WorkoutTimelines(app).load(updated, app.records.live.value) }.lanes.single { it.kind == LaneKind.SPEED }
            assertEquals("Huawei Band 4 Pro", lane.traces.single().source)
            // Nothing new: it stays as it is.
            app.records.append(SampleRecord(Provenance("x", "1"), Metric.STEPS, start, 1.0, "s2"))
            Thread.sleep(3_000)
            assertEquals(updated.id, stored().single().id)
        } finally { ContentLibrary.delete("soccer") }
    }

    /** A match logged by hand, then the band's workout attached to it by hand: the sport's results come from the band (user, Dec 29). */
    @Test fun `a match logged by hand gets its results from the band workout attached to it`() {
        runBlocking { app.records.awaitLoaded() }
        pair()
        ContentLibrary.install(file("soccer"))
        try {
            val soccer = InstalledPlugins.sports.items.single()
            val start = System.currentTimeMillis() - 7_200_000
            app.records.append(soccer.record("hand-m", "Soccer", start, SportSession(30, 75.0), 300.0))
            fun stored() = app.records.live.value.filterIsInstance<SessionRecord>().filter { it.id.startsWith("hand-m") }
            // The band's workout began ten minutes after the time that was typed in and ran on for twenty minutes more.
            val from = start + 600_000
            TrackStore(File(app.filesDir, "huaweiband/tracks")).save(WorkoutTrack(
                "10", points = (0..1800).map { WorkoutTrack.Point(from + it * 1000L, 48.0 + it * 3.0 / 111_195, 11.0) },
                speeds = (0..1800).map { WorkoutTrack.Speed(from + it * 1000L, 3.0) },
            ))
            val copy = SessionRecord(
                Provenance(BAND, "1", "Huawei Band 4 Pro", Provenance.KIND_AGGREGATOR), "hb-ex-10~1", ActivityType.RUNNING, "Run", from, from + 1_800_000, 1800,
                mapOf(Metric.DISTANCE to 3600.0), tags = mapOf("source" to "Huawei Band 4 Pro", "track" to "route"),
            )
            app.records.append(copy)
            controller.linkWorkout(copy.id, "hand-m")
            waitFor("worked out from the band") { stored().singleOrNull()?.tags?.get(BandReplay.FROM_TAG) == "GPS" }
            val updated = stored().single()
            assertEquals(10.8, updated.tags.getValue("result.topSpeed").toDouble(), 0.01)
            assertEquals("stretched to the band's end", start to from + 1_800_000, updated.startEpochMs to updated.endEpochMs)
            assertEquals(2400L, updated.activeSeconds)
            assertNull("still logged by hand", updated.tags["live"])
            assertEquals("the whole of the band's way", 5400.0, updated.summary[Metric.DISTANCE]!!, 30.0)
            assertEquals("one workout, not two", listOf(updated.id), Records.workouts(app.records.live.value).map { it.id })
            // Nothing new: it stays as it is.
            Thread.sleep(4_000)
            assertEquals(updated.id, stored().single().id)
        } finally { ContentLibrary.delete("soccer") }
    }

    /** The band's own copy holds one value a minute: it must not replace the beats recorded live. */
    @Test fun `charts keep the live beats`() = runBlocking {
        pair()
        app.records.awaitLoaded()
        val start = System.currentTimeMillis() - 7_200_000
        val end = start + 1_800_000
        val run = SessionRecord(Provenance(RunPlugin.ID, "1"), "run-1", ActivityType.RUNNING, "Run", start, end, 1800, emptyMap())
        app.records.append(run)
        app.records.append(SeriesRecord(Provenance(RunPlugin.ID, "1", "Huawei Band 4 Pro"), Metric.HEART_RATE, (0..360).map { SeriesRecord.Point(start + it * 5_000L, 140.0) }))
        app.records.append(SessionRecord(
            Provenance(BAND, "1", "Huawei Band 4 Pro", Provenance.KIND_AGGREGATOR), "hb-ex-7~1", ActivityType.RUNNING, "Run", start, end, 1800, emptyMap(),
            tags = mapOf("source" to "Huawei Band 4 Pro", "track" to "hr"),
        ))
        TrackStore(File(app.filesDir, "huaweiband/tracks")).save(WorkoutTrack("7", heartRate = (0..30).map { WorkoutTrack.Beat(start + it * 60_000L, 139) }))
        val lane = WorkoutTimelines(app).load(run, app.records.live.value).lanes.single { it.kind == LaneKind.HEART_RATE }
        assertEquals(361, lane.traces.single().points.size)
    }

    /** A route whose times are from another year must not stretch the clock of the charts: that froze the page. */
    @Test fun `route points from another time stay out of the charts`() = runBlocking {
        pair()
        app.records.awaitLoaded()
        val start = System.currentTimeMillis() - 7_200_000
        val end = start + 1_800_000
        val run = SessionRecord(
            Provenance(BAND, "1", "Huawei Band 4 Pro", Provenance.KIND_AGGREGATOR), "hb-ex-8~1", ActivityType.RUNNING, "Run", start, end, 1800, emptyMap(),
            tags = mapOf("source" to "Huawei Band 4 Pro", "track" to "route"),
        )
        app.records.append(run)
        fun point(t: Long, i: Int) = WorkoutTrack.Point(t, 48.0 + i * 3.0 / 111_195, 11.0, 500.0 + i % 5)
        TrackStore(File(app.filesDir, "huaweiband/tracks")).save(WorkoutTrack("8", points = (0..5).map { point(it * 1000L, it) } + (0..1800).map { point(start + it * 1000L, it) }))
        val timeline = WorkoutTimelines(app).load(run, app.records.live.value)
        assertEquals(start, timeline.startMs)
        assertEquals(end, timeline.endMs)
        assertEquals(setOf(LaneKind.SPEED, LaneKind.ALTITUDE), timeline.lanes.map { it.kind }.toSet())
    }

    /** The band was part of the app before: its key, settings and data carry on, without pairing again. */
    @Test fun `a band paired with an older version stays paired`() {
        ContentLibrary.delete("huawei-band")
        waitFor("no plugin") { app.watches[BAND] == null }
        val s = app.settingsOf(BAND)
        val keys = """{"secret":"00112233445566778899aabbccddeeff","phoneAddress":"FF:FF:FF:01:02:03","phoneId":"0A"}"""
        mapOf("paired" to "AA:BB:CC:DD:EE:01|Huawei Band 4 Pro", "keys" to keys, "known" to "1", "lastSync" to "1700000000000", "pairedSince" to "1690000000000", "autoHeartRate" to "2", "autoOxygen" to "1", "oxygenAnswer" to "yes")
            .forEach { (k, v) -> s.putString(k, v) }
        prefsNamed(app, "plugin.app.plugins").putString("off", BAND)
        File(app.filesDir, "huaweiband").mkdirs()
        val now = System.currentTimeMillis() / 60_000 * 60
        File(app.filesDir, "huaweiband/workouts.json").writeText("""[{"id":$now,"start":$now,"end":${now + 600},"complete":true,"hasRoute":true}]""")
        TrackStore(File(app.filesDir, "huaweiband/tracks")).save(WorkoutTrack("$now", heartRate = listOf(WorkoutTrack.Beat(now * 1000, 120))))
        val old = SessionRecord(Provenance(BAND, "0.1.0", "Huawei Band 4 Pro", Provenance.KIND_AGGREGATOR), "hb-ex-$now~1", ActivityType.RUNNING, "Run", now * 1000, (now + 600) * 1000, 600, emptyMap(), tags = mapOf("track" to "hr"))
        app.records.append(old)
        assertEquals("its charts are there without the plugin", 1, app.recordingOf(old)!!.heartRate.size)

        install("huawei-band")
        val state = controller.state.value
        assertEquals("AA:BB:CC:DD:EE:01", state.paired!!.address)
        assertEquals(1700000000000L, state.lastSyncEpochMs)
        assertEquals(1690000000000L, controller.pairedSinceEpochMs)
        assertEquals(mapOf("keys" to keys, "known" to "1", "oxygen" to "yes"), DeviceMemory.decode(s.getString(Watch.KEY_MEMORY)))
        assertEquals(mapOf("dayHeartRate" to "always", "autoOxygen" to "on"), app.pluginAnswers.of(BAND, listOf("dayHeartRate", "autoOxygen")))
        assertNotNull(app.directBand)
        assertEquals(1, app.recordingOf(old)!!.heartRate.size)

        // A sync does not touch the workouts it copied back then.
        runBlocking { controller.said(DeviceAction.Synced) }
        assertTrue(app.records.live.value.any { it is SessionRecord && it.id == old.id })
        controller.forget()
        waitFor("band forgotten") { app.directBand == null }
        assertNull(s.getString(Watch.KEY_MEMORY))
    }

    @Test fun `what a watch hands over is in the log after the sync`() {
        runBlocking { app.records.awaitLoaded() }
        install("garmin-watch")
        val id = InstalledPlugins.provenanceId("garmin-watch")
        val watch = app.watches[id]!!.watch
        watch.pair(ScannedDevice("AA:BB:CC:DD:EE:02", "Forerunner 165", -50, emptySet()))
        waitFor("paired watch") { watch.state.value.paired != null }
        assertEquals("Forerunner 165", watch.state.value.paired!!.name)
        val start = System.currentTimeMillis() / 1000 - 7200
        fun mine() = app.records.live.value.filter { it.provenance.pluginId == id }
        runBlocking {
            val run = WatchWorkout(start, start + 1800, ActivityType.RUNNING, "Running", distanceM = 5000.0, route = (0..1800 step 10).map { listOf((start + it).toDouble(), 48.0 + it * 2.5e-5, 11.0) }, heartRate = listOf(listOf(start + 5.0, 140.0)))
            watch.said(DeviceAction.Save("workout", JsonNull, WatchContent(workouts = listOf(run))))
            watch.said(DeviceAction.Save("minutes", JsonNull, WatchContent(minutes = listOf(WatchMinute(start, steps = 120, heartRate = 90, stress = 30)))))
            watch.said(DeviceAction.Fit(ByteArray(20), "4/1/7/100"))
            assertTrue("not before the end", mine().isEmpty())
            watch.said(DeviceAction.Synced)
        }
        val stored = mine().filterIsInstance<SessionRecord>().single()
        assertTrue(stored.id, stored.id.startsWith("garminwatch-ex-$start"))
        assertEquals("Forerunner 165", stored.tags["source"])
        assertEquals("route", stored.tags["track"])
        assertEquals(181, app.recordingOf(stored)!!.route!!.size)
        assertTrue(mine().filterIsInstance<SampleRecord>().map { it.metric }.containsAll(listOf(Metric.STEPS, Metric.STRESS, Metric.HEART_RATE_AVG)))
        assertEquals(30.0, watch.state.value.latest.getValue(Metric.STRESS).second, 0.0)
        assertNotNull(watch.state.value.lastSyncEpochMs)
        assertTrue(watch.journal.value.toString(), watch.journal.value.any { "unreadable file 4/1/7/100" in it })
        assertTrue("an unreadable file is not asked for again", "4/1/7/100" in File(app.filesDir, "watches/garmin-watch/copied.json").readText())

        // Both are bands to the rest of the app.
        pair()
        assertEquals(setOf(BAND, id), app.bandPlugins.filter { it.direct && it.shown.value.connected }.map { it.manifest.id }.toSet())
        assertEquals(id, app.sourceOf(Provenance("run", "1", "Forerunner 165", "ble_sensor")).pluginId)

        // Deleted, its workouts and what is behind them stay.
        ContentLibrary.delete("garmin-watch")
        waitFor("no plugin") { app.watches[id] == null }
        assertEquals(181, app.recordingOf(stored)!!.route!!.size)
        val readings = runBlocking { WatchFolders.readings(app.filesDir, emptySet(), start * 1000 - 1, start * 1000 + 60_000) }
        assertTrue(readings.getValue(id).any { it.metric == Metric.STEPS })
    }

    /** The plugin's code decides when the watch is ready; only then it hears what is wanted. */
    @Test fun `a watch is asked for things once it let us in`() = runBlocking {
        val script = listOf(
            "function onConnect() { device.subscribe('notify'); device.timer(50); }",
            "function onTimer() { watch.ready({ model: 'M', software: '1', battery: 80 }); }",
            "function onWanted(list) { device.write('write', [1, list.length], false); }",
            "function onSync(since) { device.write('write', [2, since]); watch.synced(); }",
            "function onSettings() { device.write('write', [3, settings.autoOxygen]); }",
        )
        val plugin = InstalledPlugins.devices.items.single { it.isWatch }.let { p -> DevicePlugin(p.pack, p.spec.copy(code = p.spec.code!!.copy(script = script))) }
        val sent = CopyOnWriteArrayList<String>()
        val said = CopyOnWriteArrayList<DeviceAction>()
        val radio = object : DeviceRadio {
            override suspend fun subscribe(service: UUID, characteristic: UUID, indicate: Boolean) { sent += "subscribe" }
            override suspend fun write(service: UUID, characteristic: UUID, bytes: ByteArray, withResponse: Boolean) { sent += bytes.joinToString(" ") + if (withResponse) " with receipt" else "" }
            override suspend fun read(service: UUID, characteristic: UUID) = ByteArray(0)
            override suspend fun bond() = Unit
            override fun properties(service: UUID, characteristic: UUID) = BluetoothGattCharacteristic.PROPERTY_WRITE
        }
        val device = object : ConnectedDevice {
            override val address = "A"; override val packetSize = 20; override val phoneMaker = ""; override val phoneModel = ""
            override val zone: ZoneId = ZoneId.of("UTC"); override val person: ConnectedDevice.Person? = null
            override fun isCopied(key: String) = false
        }
        val talk = DeviceConversation(plugin, radio, plugin.session(HashMap(), device = device), paired = false, object : DeviceConversation.Listener {
            override fun reading(value: Double) = Unit
            override fun sensor(metric: Metric, value: Double) = Unit
            override fun press(control: WorkoutControl) = Unit
            override fun question(text: String?) = Unit
            override fun paired() = Unit
            override fun remember() = Unit
            override suspend fun watch(action: DeviceAction) { said += action }
        })
        talk.wanted(setOf(Metric.HEART_RATE))
        val job = launch(Dispatchers.Default) { talk.run() }
        withTimeout(10_000) {
            talk.awaitReady()
            talk.settings(mapOf("autoOxygen" to 1.0))
            talk.sync(7)
            talk.sayGoodbye()
            talk.sync(8)
            while (said.size < 3) delay(5)
        }
        job.cancel()
        assertEquals("a watch without quick writes gets them the other way", listOf("subscribe", "1 1 with receipt", "3 1 with receipt", "2 7 with receipt", "1 0 with receipt", "2 8 with receipt"), sent.toList())
        assertEquals("M", (said[0] as DeviceAction.Ready).model)
        assertEquals(DeviceAction.Synced, said[1])
    }

    private companion object { const val BAND = "app.fittrack.source.huaweiband" }
}
