package app.fittrack.pluginkit

import app.fittrack.content.ContentPack
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LiveSportTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val text = File(root, "plugins/examples/tennis.fittrack").readText()
    private fun sport(t: String = text) = ContentPack.parse(t).let { InstalledPlugins.sport(it, it.content.getValue("sports").single()) }
    private val gps get() = sport(text.replace("[\"HEART_RATE\"]", "[\"HEART_RATE\", \"GPS\", \"SPEED\"]"))
    private val who = LiveBody(70.0, null)
    private val T0 = 1_000_000_000L
    private fun live(p: SportPlugin = sport(), who: LiveBody = this.who) = LiveSport(p, LiveState(p.id, T0), who)
    private fun LiveSport.run(from: Int, to: Int, each: (Long) -> Unit = {}) { for (s in from..to) { val t = T0 + s * 1000L; each(t); tick(t) } }
    private fun hr(t: Long, bpm: Double) = SensorReading("a", "Strap", Metric.HEART_RATE, bpm, t)

    @Test fun `pauses and time with the app closed do not count`() {
        val l = live()
        l.run(0, 600)
        l.pause(T0 + 600_000); l.run(601, 900); l.resume(T0 + 900_000)
        l.run(901, 1200)
        assertEquals(900, l.seconds)
        val again = LiveSport(l.plugin, l.state, who)
        again.restored(T0 + 5_000_000)
        assertTrue(again.state.paused)
        again.resume(T0 + 5_000_000); again.tick(T0 + 5_300_000)
        assertEquals(1200, again.seconds)
        // A short interruption goes on by itself.
        val quick = LiveSport(l.plugin, l.state, who)
        quick.restored(T0 + 1_230_000)
        assertTrue(!quick.state.paused)
    }

    @Test fun `calories match the same session logged by hand`() {
        val l = live()
        l.run(0, 3600)
        val byHand = l.plugin.activeKcal(SportSession(60, 70.0))!!
        assertEquals(byHand, l.kcal(), 0.01)
        val s = l.finish("x", T0 + 3_600_000)!!.single() as SessionRecord
        assertEquals(byHand, s.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 0.5)
        assertEquals(3600, s.activeSeconds)
        assertEquals(T0 + 3_600_000, s.endEpochMs)
        assertNull(s.summary[Metric.DISTANCE])
    }

    @Test fun `a strap worn long enough decides the calories and is stored`() {
        val body = HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 40, 70.0, 175.0)
        val with = LiveBody(70.0, body)
        val l = live(who = with)
        l.run(0, 1200) { l.onReading(hr(it, 150.0)) }
        val expected = HeartRateEnergy.activeFromAverage(150.0, 1200, body)
        assertEquals(expected, l.kcal(), expected * 0.02)
        assertEquals(150.0, l.values(T0 + 1_200_000)["heartRate"]!!, 0.0)
        assertNull(l.values(T0 + 1_220_000)["heartRate"])
        val records = l.finish("x", T0 + 1_200_000)!!
        val session = records.first() as SessionRecord
        assertEquals(150.0, session.summary[Metric.HEART_RATE_MAX]!!, 0.0)
        assertEquals("Strap", (records[1] as SeriesRecord).provenance.device)

        // Two minutes with a strap count by heart rate, the rest by the way it was played.
        val brief = live(who = with)
        brief.run(0, 1200) { if (it < T0 + 120_000) brief.onReading(hr(it, 190.0)) }
        val byMet = (8.0 - 1) * 70 / 60
        assertEquals(HeartRateEnergy.activeFromAverage(190.0, 125, body) + byMet * (1200 - 125) / 60, brief.kcal(), 5.0)
    }

    @Test fun `two straps count once and a slipped one is ignored`() {
        val body = HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 40, 70.0, 175.0)
        val one = live(who = LiveBody(70.0, body)).also { l -> l.run(0, 1200) { l.onReading(hr(it, 150.0)) } }
        val two = live(who = LiveBody(70.0, body))
        two.run(0, 1200) {
            two.onReading(hr(it, 152.0)); two.onReading(SensorReading("b", "Band", Metric.HEART_RATE, if (it > T0 + 600_000) 75.0 else 148.0, it))
        }
        assertEquals(one.kcal(), two.kcal(), one.kcal() * 0.02)
        assertEquals(152.0, two.values(T0 + 1_200_000)["heartRate"]!!, 0.0)
        assertEquals(20.0, two.results()["hardMinutes"]!!, 0.1)
        val s = two.finish("x", T0 + 1_200_000)!!
        assertEquals(3, s.size) // the session and both devices as they measured
        val session = s.first() as SessionRecord
        assertEquals("Strap, Band", session.tags["devices"])
        assertEquals(listOf("Hard minutes 20 min"), two.plugin.resultsOf(session))
    }

    @Test fun `only accepted data reaches the plugin`() {
        val l = live()
        l.run(0, 60) { l.onReading(SensorReading("p", "Pedals", Metric.POWER, 200.0, it)); l.onFix(it, 52.0 + it / 1e6, 13.0, 5f) }
        assertTrue(l.state.sensors.isEmpty())
        assertEquals(0.0, l.state.distanceM, 0.0)
        assertNull(l.values(T0 + 60_000)["power"])
    }

    @Test fun `power, cadence and a marker of a device plugin come in, results go back`() {
        val rowing = text.replace("[\"HEART_RATE\"]", "[\"HEART_RATE\", \"POWER\", \"CADENCE\", \"bodyTemperature\"]")
            .replace(Regex("\"kcalPerMinute\": \"[^\"]*\""), "\"kcalPerMinute\": \"if(power > 0, power * 0.06 / 4.184 / 0.24, 5)\"")
            .replace("\"results\": [", "\"results\": [ { \"key\": \"peak\", \"label\": \"Peak\", \"value\": \"power * (cadence > 0)\", \"total\": \"highest\" }, { \"key\": \"heat\", \"label\": \"Heat\", \"value\": \"bodyTemperature\", \"total\": \"latest\" }, { \"key\": \"rate\", \"label\": \"Rate\", \"value\": \"cadence\", \"total\": \"average\" },")
        val l = live(sport(rowing))
        l.markers = mapOf("bodyTemperature" to 37.4)
        l.run(0, 600) { l.onReading(SensorReading("p", "Rower", Metric.POWER, if (it == T0 + 300_000) 400.0 else 200.0, it)); l.onReading(SensorReading("p", "Rower", Metric.CADENCE, 24.0, it)) }
        assertEquals(200 * 600 / 4184.0 / 0.24, l.kcal(), 1.0)
        assertEquals(400.0, l.results()["peak"]!!, 0.0)
        assertEquals(37.4, l.results()["heat"]!!, 0.0)
        assertEquals(24.0, l.results()["rate"]!!, 0.01)
    }

    @Test fun `a speed sensor carries the distance while GPS is out`() {
        val l = live(gps)
        l.run(0, 100) { l.onFix(it, 52.0 + (it - T0) / 1000 * 3.0 / 111_195, 13.0, 5f); l.onReading(SensorReading("w", "Wheel", Metric.SPEED, 10.8, it)) }
        assertEquals(300.0, l.state.distanceM, 5.0)
        assertTrue(l.state.track.size > 50 && l.state.track.zipWithNext().all { (a, b) -> b.t > a.t && b.lat > a.lat })
        l.run(101, 200) { l.onReading(SensorReading("w", "Wheel", Metric.SPEED, 10.8, it)) }
        assertEquals(600.0, l.state.distanceM, 30.0)
    }

    @Test fun `GPS adds up the way and ignores drift, jumps and pauses`() {
        val l = live(gps)
        // About 1.4 m a second to the north: a slow walk, less per fix than GPS drifts.
        l.run(0, 1000) { l.onFix(it, 52.0 + (it - T0) / 1000 * 1.4 / 111_195, 13.0, 5f) }
        assertEquals(1.4, l.state.distanceM / 1000, 0.01)
        val after = l.state.distanceM
        l.run(1001, 1300) { l.onFix(it, 52.0 + 1400 / 111_195.0 + (it / 1000 % 2) * 1.0 / 111_195, 13.0, 5f) }
        l.onFix(T0 + 1_301_000, 53.0, 13.0, 5f)
        l.onFix(T0 + 1_302_000, 52.1, 13.0, 80f)
        assertEquals(after, l.state.distanceM, 3.0)
        l.pause(T0 + 1_302_000); l.onFix(T0 + 1_400_000, 52.02, 13.0, 5f); l.resume(T0 + 1_500_000)
        l.onFix(T0 + 1_501_000, 52.03, 13.0, 5f)
        assertEquals(after, l.state.distanceM, 3.0)
        val s = l.finish("x", T0 + 1_502_000)!!.first() as SessionRecord
        assertEquals(1400.0, s.summary[Metric.DISTANCE]!!, 10.0)
    }

    @Test fun `under a minute is not kept`() {
        val l = live()
        l.run(0, 40)
        assertNull(l.finish("x", T0 + 41_000))
    }

    @Test fun `live rules refuse`() {
        fun failed(t: String) = PluginConformance.check(ContentPack.parse(t)).failed.map { it.id }
        assertTrue("live" in failed(text.replace("\"value\": \"heartRateMax\"", "\"value\": \"power\"")))
        assertTrue("live" in failed(text.replace("[\"HEART_RATE\"]", "[\"HEARTRATE\"]")))
        assertTrue("live" in failed(text.replace("[\"HEART_RATE\"]", "[\"POWER\"]")))
        assertTrue("live" in failed(text.replace("\"total\": \"sum\"", "\"total\": \"all\"")))
        assertTrue("live-range" in failed(text.replace("\"heartRate >= hardFrom\"", "\"100 / heartRate\"")))
        assertTrue("live-range" in failed(text.replace("heartRateKcalPerMinute, (met", "-heartRateKcalPerMinute, (met")))
        assertTrue("live-tests" in failed(text.replace("\"hardMinutes\": 30 }", "\"hardMinutes\": 20 }")))
        assertTrue("readable" in failed(text.replace("\"api\": 10", "\"api\": 1")))
        assertTrue("live" in failed(text.replace("\"activeKcal\": \"", "\"activeKcal\": \"0 * distanceKm + ")))
        // Without the block it is still a sport, tracked by heart rate.
        val plain = text.replace(Regex("\"live\": \\{\\s*\"accepts.*?(?=\"ui\")", RegexOption.DOT_MATCHES_ALL), "")
        assertEquals(emptyList<String>(), failed(plain))
        val l = live(sport(plain))
        l.run(0, 1800)
        assertEquals(l.plugin.activeKcal(SportSession(30, 70.0))!!, l.kcal(), 0.01)
    }
}
