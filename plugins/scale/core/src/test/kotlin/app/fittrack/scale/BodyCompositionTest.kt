package app.fittrack.scale

import app.fittrack.plugin.BodyComposition
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Golden values: real ES-CS20M captures and the numbers the Renpho app showed for them,
 * published with the MIT-licensed renpho-escs20m library (tests/test_body_metrics.py).
 */
class BodyCompositionTest {
    private data class G(
        val label: String, val male: Boolean, val heightCm: Double, val age: Int, val weight: Double, val fat: Double,
        val bmi: Double, val ffm: Double, val water: Double, val skeletal: Double, val bone: Double, val muscle: Double,
        val protein: Double, val bmr: Double,
    )

    private val golden = listOf(
        G("M43-1", true, 170.0, 43, 76.3, 21.7, 26.4, 59.74, 56.5, 50.5, 2.97, 56.77, 17.9, 1652.0),
        G("M43-2", true, 170.0, 43, 76.05, 21.6, 26.3, 59.62, 56.6, 50.6, 2.96, 56.66, 17.9, 1648.0),
        G("M43-3", true, 170.0, 43, 77.35, 22.2, 26.8, 60.18, 56.2, 50.2, 3.02, 57.16, 17.7, 1674.0),
        G("F25-1", false, 165.0, 25, 76.3, 32.0, 28.0, 51.88, 46.7, 39.6, 3.12, 48.76, 15.7, 1493.0),
        G("F25-3", false, 165.0, 25, 77.35, 32.6, 28.4, 52.13, 46.2, 39.3, 3.09, 49.04, 15.5, 1482.0),
        G("M55-1", true, 177.0, 55, 76.05, 19.7, 24.3, 61.07, 58.0, 51.8, 3.04, 58.03, 18.3, 1683.0),
        G("M55-3", true, 177.0, 55, 77.35, 20.3, 24.7, 61.65, 57.5, 51.4, 3.1, 58.55, 18.2, 1708.0),
        G("M36-1", true, 185.0, 36, 76.35, 13.3, 22.3, 66.2, 62.6, 56.0, 3.29, 62.91, 19.8, 1790.0),
        G("M36-3", true, 185.0, 36, 77.35, 13.6, 22.6, 66.83, 62.4, 55.8, 3.33, 63.5, 19.7, 1808.0),
        G("F30-1", false, 180.0, 30, 76.35, 19.5, 23.6, 61.46, 55.2, 47.0, 3.66, 57.8, 19.4, 1687.0),
        G("F30-2", false, 180.0, 30, 76.0, 19.4, 23.5, 61.26, 55.3, 47.0, 3.65, 57.61, 19.5, 1683.0),
        G("F42-1", false, 145.0, 42, 76.1, 43.6, 36.2, 42.92, 38.7, 32.8, 2.59, 40.33, 12.2, 1302.0),
        G("F42-2", false, 145.0, 42, 83.05, 45.1, 39.5, 45.59, 37.7, 31.9, 2.74, 42.85, 11.7, 1356.0),
        G("M21", true, 199.0, 20, 75.35, 9.8, 19.0, 67.97, 65.1, 58.3, 3.4, 64.57, 20.6, 1838.0),
    )

    @Test fun matchesRenphoApp() {
        for (g in golden) {
            val m = BodyComposition.derive(g.weight, g.fat, g.heightCm, g.age, g.male)
            fun check(metric: Metric, expected: Double) = assertEquals("${g.label} $metric", expected, m.getValue(metric), 0.011)
            check(Metric.BMI, g.bmi)
            check(Metric.FAT_FREE_MASS, g.ffm)
            check(Metric.BODY_WATER, g.water)
            check(Metric.SKELETAL_MUSCLE, g.skeletal)
            check(Metric.BONE_MASS, g.bone)
            check(Metric.MUSCLE_MASS, g.muscle)
            check(Metric.BODY_PROTEIN, g.protein)
            check(Metric.BASAL_METABOLIC_RATE, g.bmr)
            assertEquals(BodyComposition.DERIVED.toSet(), m.keys)
        }
    }

    @Test fun estimatesStayPlausible() {
        // A sample reading as the Renpho app shows it: 73.7 kg, 15.4 % fat, BMI 24.9 (172 cm),
        // subcutaneous 13.2 %, visceral 7, metabolic age 37.
        val m = BodyComposition.derive(73.7, 15.4, 172.0, 37, male = true)
        assertEquals(24.9, m.getValue(Metric.BMI), 0.01)
        assertEquals(13.2, m.getValue(Metric.SUBCUTANEOUS_FAT), 0.3)
        assertEquals(7.0, m.getValue(Metric.VISCERAL_FAT), 1.0)
        assertEquals(37.0, m.getValue(Metric.METABOLIC_AGE), 3.0)
        assertEquals(1716.0, m.getValue(Metric.BASAL_METABOLIC_RATE), 25.0)
    }

    @Test fun weightOnlyGivesBmi() {
        assertEquals(mapOf(Metric.BMI to 27.7), BodyComposition.derive(80.0, null, 170.0, 40, true))
        assertTrue(BodyComposition.derive(80.0, 20.0, 0.0, 40, true).isEmpty())
    }

    @Test fun weighInStoresEverything() {
        val prov = Provenance("app.fittrack.source.scale", "0.1.0")
        val user = ScaleUser(male = true, birthYear = 1983, heightCm = 170.0)
        val recs = ScaleRecords.records(Reading(76.3, 480, 21.7), 1_000, prov, id = "scale-weight-9", user = user, year = 2026)
        val metrics = recs.map { it.metric }.toSet()
        assertEquals(setOf(Metric.BODY_WEIGHT, Metric.BODY_FAT, Metric.IMPEDANCE) + BodyComposition.DERIVED, metrics)
        assertTrue(recs.all { it.timeEpochMs == 1_000L && it.id!!.startsWith("scale-weight-9") })
        assertEquals(recs.size, recs.map { it.id }.toSet().size)
        assertEquals(recs.map { it.id }.toSet(), ScaleRecords.idsOf(recs, "scale-weight-9").toSet())
        // Another weigh-in whose id merely starts the same way is not swept up.
        val other = ScaleRecords.records(Reading(70.0), 2_000, prov, id = "scale-weight-90")
        assertEquals(recs.size, ScaleRecords.idsOf(recs + other, "scale-weight-9").size)
    }
}
