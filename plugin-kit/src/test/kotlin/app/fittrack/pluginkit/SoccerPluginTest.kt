package app.fittrack.pluginkit

import app.fittrack.content.ContentPack
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.shared.BandHeartRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The soccer example, and through it what plugins of API 4 can do. */
class SoccerPluginTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val text = File(root, "plugins/examples/soccer.fittrack").readText()
    private val T0 = 1_000_000_000L
    private val man = LiveBody(70.0, HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 40, 70.0, 175.0))
    private fun sport(t: String = text) = ContentPack.parse(t).let { InstalledPlugins.sport(it, it.content.getValue("sports").single()) }
    private fun live(vararg inputs: Pair<String, String>, who: LiveBody = LiveBody(70.0, null), settings: Map<String, String> = emptyMap(), plugin: SportPlugin = sport()) =
        LiveSport(plugin, LiveState("soccer", T0, inputs = mapOf("phone" to "outdoors") + inputs), who, settings)

    /** One second per entry, in km/h, as GPS reports it; null is no GPS. */
    private fun LiveSport.play(kmh: List<Double?>, each: (Long, Int) -> Unit = { _, _ -> }): Long {
        var lat = 52.0
        kmh.forEachIndexed { i, v ->
            val t = T0 + i * 1000L
            if (v != null) { lat += v / 3.6 / 111_195; onFix(t, lat, 13.0, 4f, (v / 3.6).toFloat()) }
            each(t, i)
            tick(t)
        }
        return T0 + (kmh.size - 1) * 1000L
    }

    private fun changed(from: String, to: String): String { assertTrue(from, from in text); return text.replace(from, to) }
    private fun failed(t: String) = PluginConformance.check(ContentPack.parse(t)).failed.map { it.id }

    @Test fun `movement energy equals the open source reference`() {
        // Speed in m/s, acceleration in m/s2, W/kg from MetabolicPowerModel of floodlight 1.2.0 with eccr = 4.66.
        listOf(
            Triple(0.5, 0.0, 1.160), Triple(1.4, 0.0, 3.207), Triple(1.4, 0.7, 6.281), Triple(1.4, -1.5, 1.990),
            Triple(1.0, 3.5, 16.166), Triple(1.0, -3.5, 2.633), Triple(2.4, 0.0, 11.293), Triple(3.0, 0.0, 14.194),
            Triple(4.0, 2.0, 42.114), Triple(5.0, -3.0, 13.406), Triple(7.0, 2.5, 89.678), Triple(8.0, 0.0, 41.489),
        ).forEach { (v, a, power) ->
            val l = live()
            l.forcedAcceleration = a
            l.play(listOf(v * 3.6, v * 3.6, v * 3.6))
            assertEquals("$v m/s, $a m/s2", power, l.results().getValue("averagePower"), power * 0.001)
        }
    }

    @Test fun `a match adds up`() {
        // A minute of play: standing, walking, jogging, a run, a sprint and back, with the speed changing over seconds.
        val minute = List(8) { 0.0 } + List(20) { 5.0 } + listOf(7.5, 9.0) + List(12) { 10.0 } + listOf(13.0, 15.0, 17.0, 17.0, 17.0, 17.0) +
            listOf(20.0, 23.0, 26.0, 27.5, 28.0, 26.0, 21.0, 14.0, 9.0, 5.0, 2.0, 0.0)
        val l = live()
        val end = l.play(List(90) { minute }.flatten())
        val r = l.results()
        val km = minute.sum() / 3600 * 90
        assertEquals(km, l.state.distanceM / 1000, 0.02)
        assertEquals(km / 1.5, r.getValue("averageSpeed"), 0.1)
        assertEquals(28.0, r.getValue("topSpeed"), 0.01)
        assertEquals(90.0, r.getValue("sprints"), 0.0)
        assertEquals(90.0, r.getValue("fastRuns"), 0.0)
        assertEquals("every meter is in one zone", km * 1000, listOf("walkedM", "joggedM", "ranM", "fastM", "sprintedM").sumOf { r.getValue(it) }, 5.0)
        assertEquals("and every second", 90.0, listOf("stoodMin", "walkedMin", "joggedMin", "ranMin", "fastMin").sumOf { r.getValue(it) }, 0.05)
        assertEquals("and all energy", l.kcal(), listOf("kcalEasy", "kcalJogging", "kcalFast").sumOf { r.getValue(it) }, 0.5)
        assertNull("no heart rate, so no hard minutes", r["hardMinutes"])
        // About what players burn: https://pacompendium.com gives 7 to 9.5 MET, 630 to 890 kcal on top of rest.
        assertTrue("${l.kcal()} kcal", l.kcal() in 600.0..1300.0)

        val records = l.finish("x", end)!!
        val s = records.first() as SessionRecord
        assertEquals(km * 1000, s.summary[Metric.DISTANCE]!!, 20.0)
        val speed = records.filterIsInstance<SeriesRecord>().single { it.metric == Metric.SPEED }
        assertEquals("phone", speed.provenance.device)
        assertEquals(28.0, speed.points.maxOf { it.value }, 2.1)
        // Lists show the first group only; the session keeps everything.
        assertEquals(listOf("Average speed", "Top speed", "Sprints", "Changes of pace", "Work rate"), l.plugin.resultsOf(s).map { it.replace(Regex(" [\\d.]+.*"), "") })
        assertEquals(r.keys, l.plugin.savedResults(s).keys)
    }

    @Test fun `a flicker is neither a sprint nor a change of pace`() {
        val l = live()
        l.play(List(10) { 5.0 } + 8.0 + List(10) { 5.0 } + List(10) { 10.0 } + 6.0 + List(10) { 10.0 })
        assertEquals(1.0, l.results().getValue("paceChanges"), 0.0)
        assertEquals(0.0, l.results().getValue("sprints"), 0.0)
    }

    @Test fun `futsal counts sprints from a lower speed`() {
        val run = List(10) { 0.0 } + List(10) { 20.0 } + List(10) { 0.0 }
        assertEquals(0.0, live().also { it.play(run) }.results().getValue("sprints"), 0.0)
        assertEquals(1.0, live("format" to "futsal").also { it.play(run) }.results().getValue("sprints"), 0.0)
        assertEquals(1.0, live(settings = mapOf("bigSprint" to "18")).also { it.play(run) }.results().getValue("sprints"), 0.0)
    }

    @Test fun `heart rate decides the calories unless movement should`() {
        val pace = List(1200) { 5.0 }
        fun kcal(vararg s: Pair<String, String>) = live(who = man, settings = mapOf(*s)).also { l -> l.play(pace) { t, _ -> l.onReading(SensorReading("a", "Strap", Metric.HEART_RATE, 150.0, t)) } }.kcal()
        val byHeart = HeartRateEnergy.activeFromAverage(150.0, 1200, man.body!!)
        assertEquals(byHeart, kcal(), byHeart * 0.02)
        val byWay = live(who = man).also { it.play(pace) }.kcal()
        assertEquals(byWay, kcal("energyFrom" to "movement"), 0.01)
        assertTrue(byWay < byHeart)
    }

    @Test fun `indoors steps give the distance and the phases`() {
        val l = live("phone" to "indoors", "format" to "futsal")
        // The phone reports its total a few steps at a time: 5 minutes walking, 5 running, 5 standing.
        var total = 50_000.0
        l.play(List(901) { null }) { t, i -> total += when { i <= 300 -> 100 / 60.0; i <= 600 -> 165 / 60.0; else -> 0.0 }; if (i % 2 == 0) l.onStepCount(total.toLong(), t) }
        assertEquals(500 * 0.7 + 825, l.state.distanceM, 30.0)
        assertEquals(1325.0, l.state.steps.toDouble(), 5.0)
        val r = l.results()
        assertEquals(5.0, r.getValue("walkedMin"), 0.3)
        assertEquals(5.0, r.getValue("joggedMin"), 0.3)
        listOf("topSpeed", "sprints", "accelerations", "averagePower").forEach { assertNull(it, r[it]) }
    }

    @Test fun `steps start again after a pause and a restart of the phone`() {
        val l = live("phone" to "indoors")
        l.onStepCount(1000, T0); l.onStepCount(1010, T0 + 5000)
        l.pause(T0 + 6000); l.onStepCount(1500, T0 + 50_000); l.resume(T0 + 60_000)
        l.onStepCount(1505, T0 + 62_000); l.onStepCount(3, T0 + 70_000); l.onStepCount(7, T0 + 72_000)
        assertEquals(10 + 5 + 4, l.state.steps)
    }

    @Test fun `with the phone away only heart rate and time count`() {
        val l = live("phone" to "away", "game" to "match")
        l.play(List(601) { 12.0 }) { t, _ -> l.onStepCount(t / 400, t) }
        assertEquals(0.0, l.state.distanceM, 0.0)
        assertEquals(8.5 * 70 / 6, l.kcal(), 0.2)
        assertTrue(l.results().toString(), l.results().isEmpty())
        assertEquals("live and by hand agree", l.plugin.activeKcal(SportSession(10, 70.0, inputs = mapOf("game" to "match")))!!, l.kcal(), 0.2)
    }

    @Test fun `GPS dropouts and jumps make no speed records`() {
        val l = live()
        l.play(List(60) { 8.0 } + List(30) { null } + List(60) { 8.0 })
        l.onFix(T0 + 200_000, 52.5, 13.0, 4f, 60f)
        l.tick(T0 + 200_000)
        assertEquals(8.0, l.results().getValue("topSpeed"), 0.01)
        assertEquals(0.0, l.results().getValue("accelerations"), 0.0)
    }

    @Test fun `a second may take more than a session can`() {
        val hard = "\"kcalPerMinute\": \"100\""
        val l = live(plugin = sport(text.replace(Regex("\"kcalPerMinute\": \"[^\"]*\""), hard)))
        l.play(List(601) { 5.0 })
        assertEquals("over ten minutes the limit is 25 MET", SportPlugin.maxKcal(70.0, 10.0), l.kcal(), 0.1)
    }

    @Test fun `a band that reports now and then still counts`() {
        val l = live(who = man)
        val address = BandHeartRate.LIVE_ADDRESS
        l.play(List(301) { null }) { t, i -> if (i % 60 == 0) l.onReading(SensorReading(address, "Band", Metric.HEART_RATE, 150.0, t)) }
        assertEquals(5.0, l.results().getValue("hardMinutes"), 0.1)
    }

    @Test fun `rules of the new fields refuse`() {
        assertEquals(emptyList<String>(), failed(text))
        assertTrue("readable" in failed(changed("\"api\": 10", "\"api\": 4")))
        assertTrue("live" in failed(changed("\"key\": \"mps\"", "\"key\": \"minutes\"")))
        assertTrue("a value can only use earlier ones", "live" in failed(changed("\"value\": \"pace / 3.6\"", "\"value\": \"slope / 3.6\"")))
        assertTrue("live" in failed(changed("\"minSeconds\": 2", "\"minSeconds\": 0")))
        assertTrue("live" in failed(changed("\"heartRate > 0\"", "\"pulse > 0\"")))
        assertTrue("live-range" in failed(changed("\"value\": \"pace / 3.6\"", "\"value\": \"pace / speedKmh\"")))
        assertTrue("live-tests" in failed(changed("\"accelerations\": 20", "\"accelerations\": 40")))
    }
}
