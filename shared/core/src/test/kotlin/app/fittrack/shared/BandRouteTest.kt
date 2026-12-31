package app.fittrack.shared

import app.fittrack.plugin.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BandRouteTest {
    private val t0 = 1_700_000_000_000L
    private val perDegree = 111_195.0
    private val seconds = 1200

    /** Straight north at [mps] for the seconds in [during]. */
    private fun route(mps: Double, during: IntRange = 0..seconds, alt: Double? = null) =
        during.map { TrackPoint(t0 + it * 1000L, 48.0 + it * mps / perDegree, 11.0, alt) }

    private fun samples(mps: Double) = (0..seconds).map { DistSample(t0 + it * 1000L, it * mps, it.toDouble()) }

    private fun pick(phoneMps: Double, phone: List<TrackPoint>, band: List<TrackPoint>) = BandRoute.better(samples(phoneMps), phone, band, 12.0)

    @Test fun `the band goes before the phone when both are good`() {
        val r = pick(3.0, route(3.0, alt = 500.0), route(3.1))!!
        assertEquals(3720.0, r.distanceM, 8.0)
        assertEquals("height from the phone where the band has none", 500.0, r.track[600].alt!!, 0.0)
        assertEquals(1860.0, r.distanceAt(600.0), 8.0)
    }

    @Test fun `a band without a route or with half of one leaves the phone's`() {
        assertNull(pick(3.0, route(3.0), emptyList()))
        assertNull(pick(3.0, route(3.0), route(3.0, 600..seconds)))
        assertNull("a hole of five minutes", pick(3.0, route(3.0), route(3.0, 0..400) + route(3.0, 700..seconds)))
    }

    @Test fun `a band that starts a little late is filled from the phone, not cut`() {
        val r = pick(3.0, route(3.0), route(3.1, 40..seconds))!!
        assertEquals(40 * 3.0 + 1160 * 3.1, r.distanceM, 12.0)
        assertTrue(r.track.first().t < t0 + 10_000)
    }

    @Test fun `a phone that lost its signal gives way`() {
        val phone = route(3.0, 0..300) + route(3.0, 900..seconds)
        assertNotNull(pick(2.0, phone, route(3.0)))
        assertNotNull("no GPS on the phone at all", pick(0.0, emptyList(), route(3.0)))
    }

    @Test fun `routes that disagree or jump leave the phone's`() {
        assertNull(pick(3.0, route(3.0), route(4.0)))
        val jumpy = route(3.0).mapIndexed { i, p -> if (i % 10 == 5) p.copy(lon = 11.01) else p }
        assertNull(pick(3.0, route(3.0), jumpy))
    }

    @Test fun `the way during a pause does not count`() {
        // Ten minutes, a break of five in which the band went on recording a stroll, ten more minutes.
        val run = (0..600).map { DistSample(t0 + it * 1000L, it * 3.0, it.toDouble()) } +
            (900..1500).map { DistSample(t0 + it * 1000L, 1800 + (it - 900) * 3.0, 600.0 + it - 900) }
        val phone = route(3.0, 0..600) + route(3.0, 900..1500)
        val r = BandRoute.better(run, phone, route(3.0, 0..1500), 12.0)!!
        assertEquals(3600.0, r.distanceM, 12.0)
        assertTrue(r.track.none { it.t in t0 + 610_000..t0 + 890_000 })
    }
}
