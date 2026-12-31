package app.fittrack.app

import androidx.test.core.app.ApplicationProvider
import app.fittrack.plugin.BandAddress
import app.fittrack.plugin.DeviceRegistration
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.SensorPrecision
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.latest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Devices nobody told the app about: whatever registers with the hub is asked, heard and shown like any other. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeviceRegistrationTest {
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val hub get() = app.sensors.hub
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val hr = setOf(Metric.HEART_RATE)

    @After fun end() { scope.cancel(); hub.release("ride"); hub.release("run") }

    private fun waitFor(what: String, done: () -> Boolean) {
        val limit = System.currentTimeMillis() + 5_000
        while (!done()) { check(System.currentTimeMillis() < limit) { "no $what" }; Thread.sleep(5) }
    }

    private fun DeviceRegistration.asked(metrics: Set<Metric>) = waitFor("request for $metrics, still ${wanted.value}") { wanted.value == metrics }
    private fun device(id: String, precision: SensorPrecision, freshMs: Long? = null) =
        SensorDevice(id, "Made-up $id", setOf(SensorKind.HEART_RATE), connected = true, precision = precision, freshMs = freshMs)

    @Test fun `each device is asked for its part of what the workouts want`() {
        val band = hub.register("band").apply { offers(setOf(Metric.HEART_RATE, Metric.STEPS), SensorPrecision.WRIST) }
        val pedals = hub.register("pedals").apply { offers(setOf(Metric.POWER, Metric.CADENCE)) }
        assertEquals(emptySet<Metric>(), band.wanted.value)
        hub.acquire("ride", SensorHub.FOR_WORKOUTS)
        band.asked(hr); pedals.asked(setOf(Metric.POWER, Metric.CADENCE))
        hub.acquire("run", setOf(Metric.STEPS))
        band.asked(setOf(Metric.HEART_RATE, Metric.STEPS))
        hub.release("ride")
        band.asked(setOf(Metric.STEPS)); pedals.asked(emptySet())
        hub.acquire("run", emptySet())
        band.asked(emptySet())
        assertTrue("it still is a workout", hub.needed.value)
        hub.release("run")
        waitFor("end") { !hub.needed.value }
    }

    @Test fun `late values are only asked for when nobody has live ones`() {
        val late = hub.register("late").apply { offers(hr, SensorPrecision.LATE) }
        val strap = hub.register("strap").apply { offers(hr) }
        hub.acquire("run", hr)
        // The strap may be in a drawer, so both are asked.
        late.asked(hr); strap.asked(hr)
        val band = hub.register("band").apply { offers(hr, SensorPrecision.WRIST) }
        band.asked(hr); late.asked(emptySet())
        band.offers(emptySet())
        late.asked(hr)
    }

    @Test fun `two unknown bands and a strap give one heart rate`() {
        val heard = CopyOnWriteArrayList<SensorReading>()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { hub.readings.collect { heard += it } }
        val a = hub.register("a").apply { show(listOf(device("1", SensorPrecision.WRIST, freshMs = 60_000))) }
        val b = hub.register("b").apply { show(listOf(device("1", SensorPrecision.WRIST, freshMs = 60_000), device("x", SensorPrecision.LATE))) }
        a.give("1", Metric.HEART_RATE, 120.0)
        waitFor("beat") { heard.size == 1 }
        assertEquals(60_000L, heard.last().freshMs)
        assertTrue(BandAddress.isDirect(heard.last().address))
        assertEquals("1", BandAddress.deviceOf(heard.last().address))
        b.give("x", Metric.HEART_RATE, 80.0)
        waitFor("late value") { heard.size == 2 }
        assertEquals("live before late", 120.0, heard.last().fused, 0.0)
        val c = hub.register("c").apply { show(listOf(device("s", SensorPrecision.EXACT))) }
        c.give("s", Metric.HEART_RATE, 150.0)
        waitFor("strap") { heard.size == 3 }
        assertEquals("the strap before any band", 150.0, heard.last().fused, 0.0)
        assertEquals(150.0, hub.devices.value.latest(Metric.HEART_RATE)!!, 0.0)
        b.give("1", Metric.STEPS, 4_000.0)
        waitFor("steps") { heard.size == 4 }
        assertTrue(hub.devices.value.none { Metric.STEPS in it.latest })
        listOf(a, b, c).forEach { it.show(emptyList()) }
        waitFor("empty list") { hub.devices.value.isEmpty() }
    }
}
