package app.fittrack.app.docs

import app.fittrack.bikeride.BikeEnergy
import app.fittrack.homegym.energy.EnergyEstimator
import app.fittrack.homegym.energy.EnergyEstimator.LoggedSet
import app.fittrack.insights.ManualActivity
import app.fittrack.insights.ManualActivity.Intensity
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.ProfileRecord
import app.fittrack.shared.DistSample
import app.fittrack.run.RunEnergy
import app.fittrack.smarttrainer.export.RideEnergy
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.ride.TrackPoint
import app.fittrack.shared.docs.Block
import app.fittrack.shared.docs.Markdown
import java.io.File
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keeps docs/calories.md and its translations true: the METs it lists must match the content packs and
 * the code (exercises added later need not be listed), and every worked example must come out of the app's own formulas. When this fails after a
 * change to the calorie maths, update the page in all three languages.
 */
class CaloriesDocTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    /** Language tag to document; null is English. */
    private val docs = mapOf(null to "docs/calories.md", "es-419" to "docs/es-419/calories.md", "de" to "docs/de/calories.md")
        .mapValues { root.resolve(it.value).readText() }

    private val kg = 80.0
    private val body = HeartRateEnergy.Body(ProfileRecord.Sex.MALE, ageYears = 35, weightKg = kg, heightCm = 180.0, restingBpm = 60.0)

    /** Packs may live inside the app (content/packs) or next to it (external-packs/<folder>). */
    private fun packFile(id: String) = listOf("content/packs", "external-packs").map(root::resolve)
        .firstNotNullOf { dir -> dir.walkTopDown().firstOrNull { it.name == "$id.json" } }

    private fun pack(id: String) = Json.parseToJsonElement(packFile(id).readText()).jsonObject
    private fun JsonObject.names(tag: String?): (String) -> String {
        val t = tag?.let { getValue("translations").jsonObject.getValue(it).jsonObject }
        return { name -> t?.get(name)?.jsonPrimitive?.content ?: name }
    }
    private fun tables(md: String) = Markdown.parse(md).filterIsInstance<Block.Table>()
    private fun String.number() = replace(',', '.').toDouble()

    @Test fun listedGymExercisesHaveTheRightMet() {
        val pack = pack("exercises-standard")
        val items = pack.getValue("content").jsonObject.getValue("exercises").jsonArray.map { it.jsonObject }
        for ((tag, md) in docs) {
            val name = pack.names(tag)
            val expected = items.associate { name(it.getValue("name").jsonPrimitive.content) to it.getValue("met").jsonPrimitive.content.toDouble() }
            // "- **MET 3.5** (3.3 kcal/min): Dumbbell Fly, Cable Crossover. *Where the value comes from.*",
            // with semicolons between the names when one of them has a comma of its own.
            val row = Regex("""^\*\*MET ([0-9.,]+)\*\* \(([0-9.,]+) kcal/min\): (.+?)\. \*""")
            val rows = Markdown.parse(md).filterIsInstance<Block.Item>().mapNotNull { row.find(it.text)?.destructured }
            assertTrue("$tag: METs listed", rows.size >= 10)
            val listed = rows.flatMap { (met, _, names) -> names.split(if ("; " in names) Regex("; ") else Regex(", (?![^(]*\\))")).map { it to met.number() } }
            for ((exercise, met) in listed) assertEquals("$tag $exercise", expected[exercise], met)
            assertEquals("$tag: listed twice", listed.size, listed.toMap().size)
            for ((met, perMinute) in rows) assertEquals("$tag $met", (met.number() - 1) * kg / 60, perMinute.number(), 0.051)
        }
    }

    @Test fun listedHandLoggedActivitiesHaveTheRightMet() {
        val pack = pack("activities-standard")
        val items = pack.getValue("content").jsonObject.getValue("activities").jsonArray.map { it.jsonObject }
        for ((tag, md) in docs) {
            val name = pack.names(tag)
            val expected = items.associate { name(it.getValue("name").jsonPrimitive.content) to it.getValue("met").jsonPrimitive.content.toDouble() }
            val table = tables(md).single { it.header.size == 3 && it.header[1] == "MET" }
            for (r in table.rows) assertEquals("$tag ${r[0]}", expected[r[0]], r[1].number())
        }
    }

    @Test fun rideSpeedBandsMatch() {
        for ((tag, md) in docs) {
            val rows = tables(md).single { it.header.size == 2 && it.header[1] == "MET" }.rows.map { r -> Regex("[0-9]+([.,][0-9]+)?").findAll(r[0]).map { it.value.number() }.toList() to r[1].number() }
            assertEquals("$tag", BikeEnergy.met(rows.first().first.single() - 0.1), rows.first().second, 0.0)
            for ((speeds, met) in rows.drop(1)) for (v in speeds) assertEquals("$tag $v km/h", met, BikeEnergy.met(v), 0.0)
        }
    }

    @Test fun heartRateTableMatches() {
        val resting = HeartRateEnergy.restingKcalPerMin(body)
        assertEquals(1755.0, resting * 1440, 0.5)
        assertEquals(97.0, HeartRateEnergy.exerciseThresholdBpm(body), 0.5)
        for ((tag, md) in docs) for (r in tables(md).single { it.rows.first()[0] == "60" }.rows) {
            val gross = HeartRateEnergy.grossKcalPerMin(r[0].toDouble(), body)
            assertEquals("$tag ${r[0]}", gross, r[1].number(), 0.051)
            assertEquals("$tag ${r[0]}", gross - resting, r[2].number(), 0.051)
            assertEquals("$tag ${r[0]}", (gross - resting) * 60, r[3].number(), 0.51)
        }
    }

    @Test fun workedExamplesComeOutOfTheApp() {
        val sets = List(3) { LoggedSet(6.0) } + List(6) { LoggedSet(5.0) } + List(6) { LoggedSet(3.5) }
        fun gym(min: Int) = EnergyEstimator.estimate(min * 60L, kg, sets).activeKcal
        val hour = List(3600) { TrackPoint(it * 1000L, 150, 90, 30.0, 0.0) }
        val ride = Activity("a", "Ride", null, startEpochMs = 0, endEpochMs = 3_600_000, activeSeconds = 3600, distanceM = 0.0, ftpW = 200, points = hour)
        fun steady(metres: Double) = (0..3600).map { DistSample(it * 1000L, metres * it / 3600, it.toDouble()) }
        fun soccer(i: Intensity) = ManualActivity.estimateKcal(7.0, i, kg, 60)
        val examples = listOf(
            222 to gym(60), 216 to gym(45), 177 to gym(35), 146 to gym(20),
            467 to RideEnergy.estimate(ride, body)!!.activeKcal,
            824 to BikeEnergy.fromSpeed(steady(20_000.0), kg, 300.0),
            836 to RunEnergy.fromSpeed(steady(10_000.0), kg, 100.0),
            340 to soccer(Intensity.LIGHT), 480 to soccer(Intensity.MODERATE), 620 to soccer(Intensity.HARD),
            550 to HeartRateEnergy.activeFromAverage(140.0, 45 * 60, body),
        )
        for ((shown, computed) in examples) {
            assertEquals(shown, computed.roundToInt())
            for ((tag, md) in docs) assertTrue("$tag: $shown kcal", "**$shown kcal**" in md)
        }
    }
}
