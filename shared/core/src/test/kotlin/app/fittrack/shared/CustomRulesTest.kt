package app.fittrack.shared

import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.SearchSource
import app.fittrack.content.WebSource
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.web.WorkoutSport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The rules of the sports come from content files: a file of one's own wins, and without any the app still works. */
class CustomRulesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Before fun fresh() = ContentLibrary.start(tmp.newFolder())

    private fun install(section: String, items: String) = ContentLibrary.install(
        ContentPack.parse("""{"format":"fittrack-pack","formatVersion":1,"id":"mine","version":1,"name":"Mine","content":{"$section":[$items]}}"""),
    )

    @Test fun `each sport has its rules out of the box`() {
        assertEquals(1.0, MovementRules.of("run").splitUnits, 0.0)
        assertEquals(5.0, MovementRules.of("ride").splitUnits, 0.0)
        assertEquals(11.0, MovementRules.of("run").maxSpeedMps, 0.0)
    }

    @Test fun `a file changes the rules of one sport only`() {
        install(
            "trackingRules",
            """{"id":"run","name":"Run","maxAccuracyM":40,"maxSpeedMps":12,"pauseBelowMps":0.3,"resumeAboveMps":0.8,"pauseAfterS":20,"climbStepM":5,"splitUnits":0.5}""",
        )
        assertEquals(20_000L, MovementRules.of("run").pauseAfterMs)
        assertEquals(0.5, MovementRules.of("run").splitUnits, 0.0)
        assertEquals(5.0, MovementRules.of("ride").splitUnits, 0.0)
    }

    @Test fun `zones of one's own replace the five that come with the app`() {
        assertEquals(5, HrZones.all().size)
        assertEquals(2, HrZones.zoneOf(140, 190))
        install("heartRateZones", """{"id":"hard","name":"Hard","fromPercent":80,"color":"#FF0000"},{"id":"easy","name":"Easy","fromPercent":0,"color":"#00FF00"}""")
        assertEquals(listOf("Easy", "Hard"), HrZones.all().map { it.name })
        assertEquals(0, HrZones.zoneOf(140, 190))
        val beats = (0..10).map { HeartRatePoint(it * 1000L, if (it < 4) 100 else 180) }
        assertEquals(listOf(4.0, 6.0), HrZones.timeInZones(beats, 190))
    }

    @Test fun `deleting the file goes back to the ones that come with the app`() {
        ContentLibrary.delete("training-rules-standard")
        assertEquals(5, HrZones.all().size)
        assertEquals(1.0, MovementRules.of("run").splitUnits, 0.0)
    }

    @Test fun `workout sources can be turned off and added to`() {
        val standard = WorkoutSource.section.items.size
        install("workoutSources", """{"id":"club","name":"Our club","owner":"club","repository":"rides"}""")
        assertEquals(standard + 1, WorkoutSource.section.items.size)
        ContentLibrary.delete("workout-sources-standard")
        assertEquals(listOf("Our club"), WorkoutSource.section.items.map { it.name })
    }

    private class Memory : PluginSettings {
        val map = HashMap<String, String>()
        override fun getString(key: String) = map[key]
        override fun putString(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
    }

    @Test fun `each sport searches its own collections, and they can be changed`() {
        val rides = WorkoutSources(WorkoutSport.BIKE, Memory(), "test")
        val runs = WorkoutSources(WorkoutSport.RUN, Memory(), "test")
        // The collections without a license start off.
        assertEquals(listOf("domestique", "macgrrl"), rides.inUse.map { it.id })
        assertEquals(listOf("macgrrl"), runs.inUse.map { it.id })
        assertFalse(rides.isOn("bdcheung"))
        rides.switch("bdcheung", true)
        runs.switch("zwift-running", true)
        assertTrue(rides.isOn("bdcheung"))
        assertEquals(listOf("macgrrl", "zwift-running"), runs.inUse.map { it.id })
        runs.switch("zwift-running", false)
        assertEquals(listOf("macgrrl"), runs.inUse.map { it.id })

        // Off for rides only.
        rides.switch("macgrrl", false)
        assertEquals(listOf("domestique", "bdcheung"), rides.inUse.map { it.id })
        assertEquals(3, rides.all.size)
        assertEquals(1, runs.inUse.size)

        val id = rides.save(SearchSource("", "Our club", "GITHUB", rides.address("GITHUB", "https://github.com/club/rides.git")!!), null, 1)
        assertEquals("github.com/club/rides", rides.inUse.last().address)
        assertEquals(2, runs.all.size)

        // One that came with the app: the person's version takes its place, for both sports as before.
        rides.save(rides.all.first { it.id == "macgrrl" }.copy(name = "Mine", address = "github.com/me/zwo"), null)
        assertEquals("Mine", runs.all.first { it.id == "macgrrl" }.name)
        assertEquals(4, rides.all.size)
        assertTrue(rides.isMine("macgrrl") && rides.hasOriginal("macgrrl") && !rides.hasOriginal(id))
        rides.delete("macgrrl")
        assertEquals("github.com/macgrrl/zwift-workouts", rides.all.first { it.id == "macgrrl" }.address)
        assertTrue(rides.isOn("macgrrl"))
        rides.delete(id)
        assertEquals(3, rides.all.size)
    }

    @Test fun `addresses are taken as people paste them`() {
        val s = WorkoutSources(WorkoutSport.RUN, Memory(), "test")
        assertEquals("github.com/a/b", s.address("GITHUB", " github.com/a/b/tree/main/runs?x=1 "))
        assertNull(s.address("GITHUB", "github.com/"))
        assertNull(s.address("GITHUB", "https://example.org/a/b"))
        assertEquals("https://wger.de", WebSource.clean("http://wger.de/"))
        assertEquals("https://raw.githubusercontent.com/a/b/main/x.fittrack", WebSource.clean("github.com/a/b/blob/main/x.fittrack"))
        assertNull(WebSource.clean("https://"))
        assertNull(WebSource.clean("file:///etc/hosts"))
        assertNull(WebSource.clean("not an address"))
        assertNull(WebSource.clean("https://user:pw@example.org"))
    }
}
