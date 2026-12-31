package app.fittrack.pluginkit

import app.fittrack.content.ContentPack
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.TrackPoint
import app.fittrack.shared.BandHeartRate
import app.fittrack.shared.health.WorkoutTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A match with the phone put away: what counts live, and what the band adds once it has synced. */
class BandReplayTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val text = File(root, "plugins/examples/soccer.fittrack").readText()
    private fun plugin(t: String) = ContentPack.parse(t).let { InstalledPlugins.sport(it, it.content.getValue("sports").single()) }
    private val soccer = plugin(text)
    private val T0 = 1_700_000_000_000L
    private val who = LiveBody(70.0, HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 40, 70.0, 175.0))
    private val name = "Huawei Band 4 Pro"

    private fun match(vararg inputs: Pair<String, String>) = LiveSport(soccer, LiveState("soccer", T0, inputs = mapOf(*inputs)), who, emptyMap())
    private fun LiveSport.ends(seconds: Int) = finish("live-1", T0 + seconds * 1000L)!!
    private fun gps(speeds: List<WorkoutTrack.Speed>, heart: List<Pair<Long, Double>> = emptyList()) = DeviceRecording(
        name, mapOf(Metric.SPEED to speeds.map { SeriesRecord.Point(it.t, it.v * 3.6) }, Metric.HEART_RATE to heart.map { SeriesRecord.Point(it.first, it.second) }),
        speeds.take(1).map { TrackPoint(it.t, 0.0, 0.0, null) }, copies = listOf("hb-ex-1"),
    )

    /** A minute of play in m/s, second by second. */
    private val minute = List(10) { 0.0 } + List(20) { 1.4 } + List(18) { 2.8 } + listOf(4.0, 6.0, 7.5, 7.5, 7.0, 5.0, 3.0, 2.0) + List(4) { 1.4 }
    private fun play(seconds: Int) = (1..seconds).map { WorkoutTrack.Speed(T0 + it * 1000L, minute[it % 60]) }

    @Test fun `by default the phone stays out of it`() {
        val l = match()
        assertFalse(l.usesPhoneGps || l.usesPhoneSteps)
        assertTrue(soccer.usesPhoneGps(mapOf("phone" to "outdoors")) && soccer.usesPhoneSteps(mapOf("phone" to "outdoors")))
        assertTrue(!soccer.usesPhoneGps(mapOf("phone" to "indoors")) && soccer.usesPhoneSteps(mapOf("phone" to "indoors")))
        // Whatever the phone would say from the bench does not count.
        repeat(120) { l.onFix(T0 + it * 1000L, 52.0 + it * 0.0001, 13.0, 4f, 5f); l.onStepCount(it * 3L, T0 + it * 1000L); l.tick(T0 + it * 1000L) }
        assertEquals(0.0, l.state.distanceM, 0.0)
        assertEquals(0, l.state.steps)
    }

    @Test fun `a sport asks only for what it uses`() {
        assertEquals(setOf(Metric.HEART_RATE, Metric.SPEED, Metric.STEPS), match().wants)
        assertEquals("the phone counts them", setOf(Metric.HEART_RATE, Metric.SPEED), match("phone" to "outdoors").wants)
        val dull = plugin(File(root, "plugins/examples/tennis.fittrack").readText().replace(Regex("\"accepts\": \\[[^]]*]"), "\"accepts\": [\"GPS\"]"))
        assertEquals(emptySet<Metric>(), LiveSport(dull, LiveState("tennis", T0), who, emptyMap()).wants)
    }

    @Test fun `steps of two devices count once`() {
        val l = match()
        for (s in 0..120 step 10) {
            l.onReading(SensorReading("band-direct:A", "A", Metric.STEPS, 1000.0 + s * 2, T0 + s * 1000L))
            l.onReading(SensorReading("band-direct:B", "B", Metric.STEPS, 9000.0 + s * 2, T0 + s * 1000L + 500))
            l.tick(T0 + s * 1000L + 600)
        }
        assertEquals(240, l.state.steps)
        assertTrue("steps are not a sensor's trace", l.state.sensors.isEmpty())
    }

    @Test fun `steps of a band in reach give the distance live`() {
        // Asked every 10 s, whether the band's total moves each time or once a minute.
        for (every in listOf(10, 60)) {
            val l = match()
            for (s in 0..1200) {
                if (s % 10 == 0) l.onBandSteps(4_000L + (s / every) * every * 160L / 60, T0 + s * 1000L)
                l.tick(T0 + s * 1000L)
            }
            assertEquals("every $every s", 3200.0, l.state.distanceM, 200.0)
            assertEquals("every $every s", 3200.0, l.state.steps.toDouble(), 5.0)
        }
    }

    @Test fun `out of reach nothing is made up`() {
        val l = match()
        for (s in 0..60) { if (s % 10 == 0) l.onBandSteps(s * 2L, T0 + s * 1000L); l.tick(T0 + s * 1000L) }
        val before = l.state
        for (s in 61..900) l.tick(T0 + s * 1000L)
        l.onBandSteps(2_000, T0 + 901_000L); l.tick(T0 + 902_000L)
        assertEquals(before.steps, l.state.steps)
        assertTrue(l.state.distanceM < before.distanceM + 60)
        // Midnight: the band starts from 0 again.
        l.onBandSteps(5, T0 + 911_000L); l.onBandSteps(25, T0 + 921_000L)
        assertEquals(before.steps + 20, l.state.steps)
    }

    @Test fun `the band's GPS fills in the whole match`() {
        val seconds = 45 * 60
        val live = match()
        for (s in 1..seconds) {
            // In reach for the first ten minutes only.
            if (s < 600 && s % 5 == 0) live.onReading(SensorReading(BandHeartRate.DIRECT_ADDRESS, name, Metric.HEART_RATE, 120.0, T0 + s * 1000L))
            live.tick(T0 + s * 1000L)
        }
        val stored = live.ends(seconds)
        val old = stored.first() as SessionRecord
        assertTrue(BandReplay.concerns(soccer, old))
        assertEquals(null, old.tags["result.sprints"])
        val beats = (1..seconds step 5).map { T0 + it * 1000L to 155.0 }
        val records = BandReplay.run(soccer, old, stored.filterIsInstance<SeriesRecord>(), gps(play(seconds), beats), who, "live-1~a", emptyMap())!!
        val new = records.first() as SessionRecord
        assertEquals("live-1~a", new.id)
        assertEquals(old.copy(id = new.id, summary = new.summary, tags = new.tags), new)
        assertEquals(minute.sum() * 45, new.summary[Metric.DISTANCE]!!, 15.0)
        assertEquals(27.0, new.tags.getValue("result.topSpeed").toDouble(), 0.01)
        assertEquals(45.0, new.tags.getValue("result.sprints").toDouble(), 1.0)
        assertEquals(45.0, new.tags.getValue("result.hardMinutes").toDouble(), 0.2)
        assertEquals("GPS", new.tags[BandReplay.FROM_TAG])
        assertEquals(name, new.tags[EnergySource.DEVICES_TAG])
        val byHeart = HeartRateEnergy.activeFromAverage(155.0, seconds.toLong(), who.body!!)
        assertEquals(byHeart, new.summary[Metric.ACTIVE_ENERGY_BURNED]!!, byHeart * 0.02)
        val speed = records.drop(1).single() as SeriesRecord
        assertEquals(name to "band", speed.provenance.device to speed.provenance.deviceKind)
        assertEquals("only what is new is stored", Metric.SPEED, speed.metric)
    }

    @Test fun `half time stays out`() {
        val l = match()
        l.tick(T0 + 600_000); l.pause(T0 + 600_000); l.resume(T0 + 1_500_000); l.tick(T0 + 2_100_000)
        val old = l.ends(2100).first() as SessionRecord
        assertEquals("600000-1500000", old.tags[LiveSport.PAUSES_TAG])
        assertEquals(1200L, old.activeSeconds)
        // Walking all the time, also in the break.
        val walk = (1..2100).map { WorkoutTrack.Speed(T0 + it * 1000L, 1.5) }
        val new = BandReplay.run(soccer, old, emptyList(), gps(walk), who, "x", emptyMap())!!.first() as SessionRecord
        assertEquals(1800.0, new.summary[Metric.DISTANCE]!!, 10.0)
        assertEquals(20.0, new.tags.getValue("result.walkedMin").toDouble(), 0.1)
        assertEquals(1200L, new.activeSeconds)
        assertEquals("it can be worked out again", old.tags[LiveSport.PAUSES_TAG], new.tags[LiveSport.PAUSES_TAG])
    }

    @Test fun `ending in a break keeps the break`() {
        val l = match()
        l.tick(T0 + 600_000); l.pause(T0 + 600_000)
        assertEquals("600000-900000", (l.ends(900).first() as SessionRecord).tags[LiveSport.PAUSES_TAG])
    }

    @Test fun `without a workout on the band its minutes count`() {
        val old = match().also { it.tick(T0 + 1_200_000) }.ends(1200).first() as SessionRecord
        // Minutes begin on the clock, not with the session: 10 of walking, 10 of jogging.
        val minutes = (-1..19).map { T0 + it * 60_000L + 20_000 to if (it < 10) 110 else 165 }
        val band = DeviceRecording(name, mapOf(Metric.STEPS to minutes.map { SeriesRecord.Point(it.first, it.second.toDouble()) }, Metric.HEART_RATE to minutes.map { SeriesRecord.Point(it.first + 1_000, 150.0) }))
        val new = BandReplay.run(soccer, old, emptyList(), band, who, "x", emptyMap())!!.first() as SessionRecord
        assertEquals(10 * 110 * 0.7 + 10 * 165, new.summary[Metric.DISTANCE]!!, 60.0)
        assertEquals(2750.0, new.summary[Metric.STEPS]!!, 60.0)
        assertEquals(19.0, new.tags.getValue("result.hardMinutes").toDouble(), 1.0)
        assertNull("no GPS, no sprints", new.tags["result.sprints"])
    }

    @Test fun `a strap keeps counting next to the band`() {
        val l = match()
        for (s in 1..600) { if (s % 5 == 0) l.onReading(SensorReading("strap", "Strap", Metric.HEART_RATE, 160.0, T0 + s * 1000L)); l.tick(T0 + s * 1000L) }
        val stored = l.ends(600)
        val old = stored.first() as SessionRecord
        val new = BandReplay.run(soccer, old, stored.filterIsInstance<SeriesRecord>(), gps(play(600)), who, "x", emptyMap())!!.first() as SessionRecord
        assertEquals(old.summary[Metric.ACTIVE_ENERGY_BURNED]!!, new.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 2.0)
        assertEquals(160.0, new.summary[Metric.HEART_RATE_AVG]!!, 0.0)
    }

    @Test fun `only sessions played without the phone are touched`() {
        val outdoors = match("phone" to "outdoors").also { it.tick(T0 + 600_000) }.ends(600).first() as SessionRecord
        assertFalse(BandReplay.concerns(soccer, outdoors))
        val away = match().also { it.tick(T0 + 600_000) }.ends(600).first() as SessionRecord
        assertNull(BandReplay.run(soccer, away, emptyList(), gps(emptyList()), who, "x", emptyMap()))
        // From before breaks were kept: with one in it, nobody knows when it was.
        val old = away.copy(tags = away.tags - LiveSport.PAUSES_TAG)
        assertTrue(BandReplay.concerns(soccer, old))
        assertFalse(BandReplay.concerns(soccer, old.copy(activeSeconds = 300)))
    }

    /** Logged by hand, then a band workout attached: the band's recording gives it the sport's results, as if played live (user, Dec 29). */
    @Test fun `a match logged by hand gets its results from the band`() {
        val logged = soccer.record("hand-1", "Soccer", T0, SportSession(45, 70.0, Effort.HARD, mapOf("phone" to "outdoors")), 500.0)
        assertFalse("not played live", BandReplay.concerns(soccer, logged))
        assertTrue("whatever the answers said about the phone", BandReplay.replays(soccer, logged))
        val records = BandReplay.run(soccer, logged, emptyList(), gps(play(45 * 60)), who, "hand-1~a", emptyMap())!!
        val new = records.first() as SessionRecord
        assertEquals(minute.sum() * 45, new.summary[Metric.DISTANCE]!!, 15.0)
        assertEquals(45.0, new.tags.getValue("result.sprints").toDouble(), 1.0)
        assertEquals("GPS", new.tags[BandReplay.FROM_TAG])
        assertEquals(logged.startEpochMs to logged.endEpochMs, new.startEpochMs to new.endEpochMs)
        // A sport without movement has nothing to work out.
        val still = plugin(File(root, "plugins/examples/tennis.fittrack").readText().replace(Regex("\"accepts\": \\[[^]]*]"), "\"accepts\": [\"HEART_RATE\"]"))
        assertFalse(BandReplay.replays(still, still.record("hand-2", "Tennis", T0, SportSession(30, 70.0), 200.0)))
    }

    @Test fun `phone conditions are checked`() {
        fun failed(from: String, to: String): List<String> { assertTrue(from in text); return PluginConformance.check(ContentPack.parse(text.replace(from, to))).failed.map { it.id } }
        assertTrue("live" in failed("\"gps\": \"phone == 1\"", "\"gps\": \"speedKmh > 1\""))
        assertTrue("live" in failed("\"steps\": \"phone > 0\"", "\"steps\": \"phone >\""))
    }
}
