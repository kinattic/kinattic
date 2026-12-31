package app.fittrack.insights

import app.fittrack.content.ContentException
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.InstalledPluginList
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.SportPlugin
import app.fittrack.pluginkit.PluginConformance
import app.fittrack.pluginkit.SportSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

/** From installing a plugin file to the calorie balance and the weight goal. */
class InstalledPluginsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private fun example(name: String) = ContentPack.parse(File(root, "plugins/examples/$name.fittrack").readText())

    private val zone = ZoneOffset.UTC
    private val day = 86_400_000L
    private val now = LocalDate.of(2026, 12, 19).atTime(18, 0).toInstant(zone).toEpochMilli()
    private val p = Provenance("test", "1")
    // Resting 1750 kcal, 2100 with daily life.
    private val body: List<Record> = listOf(ProfileRecord(p, 0, ProfileRecord.Sex.MALE, 1990, 180.0, 1.2), SampleRecord(p, Metric.BODY_WEIGHT, now - 20 * day, 80.0))
    private fun meal(at: Long) = SessionRecord(p, "m$at", ActivityType.MEAL, "food", at, at, 0, mapOf(Metric.DIETARY_ENERGY to 1600.0))
    private fun today(records: List<Record>) = DashboardBuilder(zone).build(records, now).today

    @Before fun start() { InstalledPluginList.current = InstalledPlugins.asList; ContentLibrary.start(tmp.root, PluginConformance::require) }
    @After fun reset() = ContentLibrary.start(tmp.newFolder(), {})

    @Test fun `an installed sport replaces the built-in one and its energy counts`() {
        assertNull(ManualActivity.presets.single { it.name == "Tennis" }.plugin)
        ContentLibrary.install(example("tennis"))
        val plugin = ManualActivity.presets.single { it.name == "Tennis" }.plugin as SportPlugin
        assertEquals("Other", ManualActivity.presets.last().name)
        val session = SportSession(60, 80.0)
        val match = plugin.record("t", "Tennis", now - 3_600_000, session, plugin.activeKcal(session)!!)
        assertEquals(560.0, today(body + match).activeKcal, 0.0)
        assertEquals(2660.0, today(body + match).burnKcal!!, 1e-9)

        ContentLibrary.setEnabled("example-tennis", false)
        assertNull(ManualActivity.presets.single { it.name == "Tennis" }.plugin)
        assertEquals("history stays", 560.0, today(body + match).activeKcal, 0.0)
    }

    @Test fun `a fever raises the burn of its day and the pace towards the goal`() {
        ContentLibrary.install(example("thermometer"))
        val plugin = InstalledPlugins.devices.items.single()
        val days = (1L..4L).map { now - it * day }
        val records = body + GoalRecord(p, "g", Metric.BODY_WEIGHT, now - 20 * day, 78.0, 80.0) + days.map(::meal) + meal(now)
        val fever = (days + now).mapIndexed { i, t -> plugin.record("f$i", 38.5, t) }
        // 10 % of 1750 resting kcal for one degree above 37.5
        assertEquals(0.0, today(records).markerKcal, 0.0)
        assertEquals(175.0, today(records + fever).markerKcal, 1e-6)
        assertEquals(1600.0 - 2100 - 175, today(records + fever).balanceKcal!!, 1e-6)
        fun pace(r: List<Record>) = DashboardBuilder(zone).build(r, now).weight!!.projection!!.kgPerWeek
        assertEquals(-500.0 * 7 / 7700, pace(records), 1e-6)
        assertEquals(-675.0 * 7 / 7700, pace(records + fever), 1e-6)
        assertEquals(-675.0 * 5, HistoryBuilder(zone).build(records + fever, now).nutrition!!.cumulativeBalanceKcal!!, 1e-6)

        // Deleting the reading takes it back, turning the plugin off does not, deleting the plugin does.
        assertEquals(0.0, today(records + fever + RetractionRecord(p, "f4", now)).markerKcal, 0.0)
        ContentLibrary.setEnabled(plugin.id, false)
        assertEquals(175.0, today(records + fever).markerKcal, 1e-6)
        ContentLibrary.delete(plugin.id)
        assertEquals(0.0, today(records + fever).markerKcal, 0.0)
        assertEquals("no profile, no resting burn to change", 0.0, today(fever).markerKcal, 0.0)
    }

    @Test fun `two plugins that measure the same share an entry and count once`() {
        ContentLibrary.install(example("thermometer"))
        val text = File(root, "plugins/examples/thermometer.fittrack").readText().replace("\"example-thermometer\"", "\"other-thermometer\"").replace("\"key\": \"bodyTemperature\"", "\"key\": \"temp\"")
        ContentLibrary.install(ContentPack.parse(text))
        val (one, two) = InstalledPlugins.devices.items
        val readings = listOf(one.record("a", 38.5, now - 1000), two.record("b", 38.5, now))
        assertEquals(175.0, today(body + readings).markerKcal, 1e-6)
        val entries = CollectedData.build(body + readings, { DataSource(it.pluginId) }).entries.filter { it.kind.key == "body.temperature/°C" }
        assertEquals(2, entries.size)
        assertEquals(2, entries.map { it.source }.toSet().size)
        // Readings from before the file had the id belong to it as well.
        assertEquals("body.temperature/°C", Markers.key((readings[0] as app.fittrack.plugin.MarkerRecord).copy(measurement = null), one))
    }

    @Test fun `a plugin that breaks a rule is never installed`() {
        val broken = ContentPack.parse(File(root, "plugins/examples/tennis.fittrack").readText().replace("/ 60)", "/ 6)"))
        assertTrue(assertThrows(ContentException::class.java) { ContentLibrary.install(broken) }.message!!.contains("Calories are always possible"))
        assertTrue(InstalledPlugins.sports.installed.isEmpty())
        assertTrue(ContentLibrary.state.value.packs.all { it.bundled || it.byDefault })
    }
}
