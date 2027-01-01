// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.zepp

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.pluginkit.PhoneNotification
import app.fittrack.shared.health.SleepStage
import app.fittrack.shared.health.WatchStore
import app.fittrack.watches.Files
import app.fittrack.watches.Phone
import app.fittrack.watches.zepp.Samples.ACTIVITY_START
import app.fittrack.watches.zepp.Samples.T0
import app.fittrack.watches.zepp.Samples.WORKOUT_START
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.ZoneOffset

/** The Amazfit plugin as it is in its file, on a pretend Zepp OS watch. */
class ZeppTest {
    @get:Rule val folder = TemporaryFolder()
    private val plugin = Files.plugin("amazfit-watch")
    private val store by lazy { WatchStore(folder.newFolder(), zone = { ZoneOffset.UTC }) }

    private fun phone(watch: FakeZepp, memory: MutableMap<String, String> = HashMap(), vararg answers: String) =
        Phone(plugin, watch, store, T0 * 1000, memory, answers = ArrayDeque(answers.toList()))

    /** Pairs with [key] as the person types it, and lets the login run. */
    private fun pair(watch: FakeZepp, key: String = "0x0123 4567 89AB CDEF 0123456789abcdef", memory: MutableMap<String, String> = HashMap()) =
        phone(watch, memory, key).apply { connect(); run(30_000) }

    @Test fun `pairs with the auth key and logs in again next time`() {
        val watch = FakeZepp()
        val memory = HashMap<String, String>()
        val phone = pair(watch, memory = memory)
        assertEquals(1, phone.asked.size)
        assertTrue(phone.log.toString(), watch.loggedIn)
        assertEquals("Amazfit Active Max", phone.ready!!.model)
        assertEquals("3.18.5.1", phone.ready!!.software)
        assertEquals(64, phone.ready!!.battery)
        assertEquals(FakeZepp.AUTH_KEY, memory["authKey"])
        assertEquals(96, memory["public"]!!.length)
        assertEquals(emptyList<String>(), watch.rejected)
        assertNotNull(watch.time)
        // The chunks the watch wanted an ack for got one.
        assertTrue(watch.chunkAcks.isNotEmpty())

        val again = FakeZepp()
        val next = phone(again, memory).apply { connect(paired = true); run(30_000) }
        assertTrue(again.loggedIn)
        assertEquals(0, next.asked.size)
        assertNotNull(next.ready)
    }

    @Test fun `shows the phone's notifications and takes them away`() {
        val watch = FakeZepp()
        val phone = pair(watch)
        assertTrue(phone.log.toString(), phone.log.any { it.contains("notifications: version 5, pictures, keys") })
        phone.notification(PhoneNotification(7, "com.whatsapp", "WhatsApp", "Ana", "Hola, ¿vienes?", "message", T0))
        val shown = watch.notifications.single()
        val texts = "com.whatsapp\u0000Ana\u0000Hola, ¿vienes?\u0000WhatsApp\u0000".toByteArray()
        assertEquals(
            (byteArrayOf(3, 7, 0, 0, 0, 0xFA.toByte(), 0) + texts + byteArrayOf(0, 0, 0) + "7\u0000".toByteArray()).toList(),
            shown.toList(),
        )
        phone.notificationGone(7)
        assertEquals(listOf<Byte>(3, 7, 0, 0, 0, 0xFA.toByte(), 2, 0, 0, 0, 0, 0), watch.notifications[1].toList())
        // All of it went encrypted, in order.
        assertEquals(emptyList<String>(), watch.rejected)
    }

    @Test fun `a call rings on the wrist until it is answered`() {
        val watch = FakeZepp()
        val phone = pair(watch)
        phone.notification(PhoneNotification(9, "com.android.dialer", "Phone", "Ana", "Incoming call", "call", T0))
        assertEquals((byteArrayOf(3, 0, 0, 0, 0, 3, 0, 0) + "Ana\u0000".toByteArray() + byteArrayOf(0, 0, 0, 0)).toList(), watch.notifications[0].toList())
        phone.notificationGone(9)
        assertEquals(listOf<Byte>(3, 0, 0, 0, 0, 3, 2, 0, 0, 0, 0, 0, 0), watch.notifications[1].toList())
    }

    @Test fun `long texts are cut and an older watch gets fewer fields`() {
        val watch = FakeZepp(notifyCapabilities = byteArrayOf(2, 4, 0x64, 0, 1, 1, 2, 0, 1, 2))
        val phone = pair(watch)
        phone.notification(PhoneNotification(1, "com.google.android.gm", "Gmail", "", "x".repeat(900), "email", T0))
        val b = watch.notifications.single()
        // No title: the app's name takes its place. The text ends in "…" after 511 letters. Then no silent, picture or key field.
        val expected = byteArrayOf(3, 1, 0, 0, 0, 0xFA.toByte(), 0) + "com.google.android.gm\u0000Gmail\u0000".toByteArray() + ("x".repeat(511) + "…\u0000").toByteArray() + "Gmail\u0000".toByteArray() + byteArrayOf(0)
        assertEquals(expected.toList(), b.toList())
    }

    @Test fun `installs its own app, then shows the workout and takes taps`() {
        val watch = FakeZepp(hasApp = false, appChunk = 2048)
        val memory = HashMap<String, String>()
        val phone = pair(watch, memory = memory)
        assertEquals(phone.log.toString(), plugin.spec.code!!.app!!.bytes().toList(), watch.installed?.toList())
        assertEquals(1, phone.appActions.last().installed)
        assertEquals("1", memory["appVersion"])
        assertTrue(phone.appActions.any { it.part != null && it.part!! > 0.4 && it.part!! < 1 })

        // The app opens before a workout runs, then the workout starts.
        watch.openApp()
        phone.run(100)
        assertEquals("""{"m":"workout","w":null}""", watch.appHeard.single())
        phone.workout(Samples.workout)
        val w = watch.appHeard.last()
        assertTrue(w, w.contains(""""t":"Trainer ride"""") && w.contains(""""v":[["Power","212","W","210"],["Heart rate","141","bpm",null]]""") && w.contains(""""a":[["pause","Pause"],["next_step","Next interval"]]"""))
        assertTrue(w, w.contains(""""st":{"l":"Threshold: 210 W","r":95,"f":0.4,"n":"Next: 120 W"}"""))
        watch.tap("next_step")
        phone.run(100)
        assertEquals(listOf("next_step"), phone.acts)
        // Once it is over, a tap does nothing.
        phone.workout(null)
        watch.tap("pause")
        phone.run(100)
        assertEquals(listOf("next_step"), phone.acts)
        assertEquals(emptyList<String>(), watch.rejected)

        // Next time the watch has it, and nothing is sent again.
        val again = FakeZepp()
        val next = phone(again, memory).apply { connect(paired = true); run(30_000) }
        assertNull(again.installed)
        assertEquals(listOf(1), next.appActions.map { it.installed })
    }

    @Test fun `says when the watch has no room for its app`() {
        val phone = pair(FakeZepp(hasApp = false, installError = 0x47))
        assertTrue(phone.appActions.toString(), phone.appActions.last().failed!!.contains("no room"))
        phone.installApp()
        assertTrue(phone.appActions.last().failed!!.contains("no room"))
    }

    @Test fun `a key the watch does not know is refused`() {
        val watch = FakeZepp(authKey = "ffeeddccbbaa99887766554433221100".unhex())
        val phone = pair(watch)
        assertEquals(1, watch.refused)
        assertTrue(phone.failed!!, phone.failed!!.contains("refused the auth key"))
        assertNull(phone.ready)
    }

    @Test fun `what is not a key is not taken`() {
        val phone = pair(FakeZepp(), key = "my password")
        assertTrue(phone.failed!!.contains("isn't an auth key"))
    }

    @Test fun `a watch that does not answer is tried again later`() {
        val phone = pair(FakeZepp(silent = true))
        assertNotNull(phone.lost)
        assertNull(phone.failed)
    }

    @Test fun `copies everything the watch saved`() {
        val watch = Samples.full()
        val phone = pair(watch).sync(0, forMs = 120_000)
        assertEquals(phone.log.toString(), 1, phone.synced)
        assertEquals(emptyList<String>(), watch.rejected)
        // Everything was asked for from a week ago on, and marked as copied.
        assertEquals(T0 - 7 * 86_400, watch.fetches.first().second)
        // What was copied may go, an empty answer stays.
        assertEquals(watch.acks.toString(), setOf(1, 5, 6, 0x13, 0x25, 0x3A), watch.acks.filter { it.second == 1 }.map { it.first }.toSet())

        val day = LocalDate.of(2025, 12, 31)
        val minutes = store.minutes(day).associateBy { it.time }
        assertEquals(52, minutes.getValue(ACTIVITY_START).heartRate)
        assertEquals(80, minutes.getValue(ACTIVITY_START + 11 * 60).steps)
        assertEquals(90, minutes.getValue(ACTIVITY_START + 11 * 60).heartRate)
        assertNull("255 is no reading", minutes.getValue(ACTIVITY_START + 20 * 60).heartRate)
        assertNull("off the wrist", minutes[ACTIVITY_START + 25 * 60])
        assertEquals(listOf(20, 35, 50), listOf(0, 1, 4).map { minutes.getValue(ACTIVITY_START + it * 60).stress })
        assertEquals(97, minutes.getValue(ACTIVITY_START + 120).oxygen)
        assertEquals(52, store.days().single().restingHeartRate)

        val nights = store.sleep().sortedBy { it.start }.map { Triple(it.start - ACTIVITY_START, it.end - ACTIVITY_START, it.kind) }
        assertEquals(listOf(Triple(0L, 300L, SleepStage.LIGHT), Triple(300L, 540L, SleepStage.DEEP), Triple(540L, 660L, SleepStage.REM)), nights)

        val w = store.workouts().single()
        assertEquals(WORKOUT_START, w.start)
        assertEquals(WORKOUT_START + 1800, w.end)
        assertEquals(ActivityType.OTHER, w.sport)
        assertEquals("Soccer", w.name)
        assertEquals(1680L, w.activeS)
        assertEquals(2500.0, w.distanceM!!, 0.01)
        assertEquals(2500L, w.steps)
        assertEquals(150.0, w.heartRateAvg!!, 0.0)
        assertEquals(182.0, w.heartRateMax!!, 0.0)
        assertEquals(600.0, w.kcal!!, 0.0)
        assertEquals(12.0, w.climbM!!, 0.0)
        assertEquals(120.0, w.cadenceAvg!!, 0.0)
        assertTrue(w.hasRoute && w.hasHeartRate)
        val track = store.tracks.load(w.id)!!
        assertEquals(listOf(0L, 2L, 4L), track.points.map { it.t / 1000 - WORKOUT_START })
        assertEquals(Samples.LAT, track.points.first().lat, 1e-6)
        assertEquals(Samples.LON + 30 / 3_000_000.0, track.points[1].lon, 1e-9)
        assertEquals(520.0, track.points.first().alt!!, 0.0)
        assertEquals(listOf(140, 150), store.heartRate(WORKOUT_START * 1000, (WORKOUT_START + 60) * 1000).map { it.second })
        assertTrue(phone.steps.any { it.expect == "copied" && it.text == "workout/$WORKOUT_START" })

        // Nothing new: nothing more is handed over, and the watch is asked from where the last sync got to.
        val saved = phone.saved.size
        phone.sync(T0, forMs = 60_000)
        assertEquals(2, phone.synced)
        assertEquals(saved, phone.saved.size)
    }

    @Test fun `live heart rate`() {
        val watch = FakeZepp()
        val phone = pair(watch)
        phone.wanted(Metric.HEART_RATE)
        assertEquals(listOf(1), watch.heartModes)
        watch.beat(141)
        watch.beat(255)
        phone.run(100)
        assertEquals(listOf(141.0), phone.sensors.map { it.second })
        phone.run(25_000)
        assertEquals("told to go on", listOf(1, 2, 2), watch.heartModes)
        phone.wanted()
        assertEquals(0, watch.heartModes.last())
        phone.run(30_000)
        assertEquals(0, watch.heartModes.last())
        assertEquals(emptyList<String>(), watch.rejected)
    }
}
