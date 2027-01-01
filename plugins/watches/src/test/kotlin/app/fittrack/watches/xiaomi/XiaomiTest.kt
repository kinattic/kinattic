// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.xiaomi

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.pluginkit.PhoneNotification
import app.fittrack.shared.health.SleepStage
import app.fittrack.shared.health.WatchStore
import app.fittrack.watches.Files
import app.fittrack.watches.Phone
import app.fittrack.watches.xiaomi.FakeXiaomi.Companion.int
import app.fittrack.watches.xiaomi.FakeXiaomi.Companion.text
import app.fittrack.watches.xiaomi.Samples.DAY
import app.fittrack.watches.xiaomi.Samples.NIGHT
import app.fittrack.watches.xiaomi.Samples.OLD_NIGHT
import app.fittrack.watches.xiaomi.Samples.T0
import app.fittrack.watches.xiaomi.Samples.WORKOUT
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.ZoneOffset

/** The Xiaomi plugin as it is in its file, on a pretend Xiaomi watch. */
class XiaomiTest {
    @get:Rule val folder = TemporaryFolder()
    private val plugin = Files.plugin("xiaomi-watch")
    private val store by lazy { WatchStore(folder.newFolder(), zone = { ZoneOffset.UTC }) }

    private fun phone(watch: FakeXiaomi, memory: MutableMap<String, String> = HashMap(), vararg answers: String) =
        Phone(plugin, watch, store, T0 * 1000, memory, packet = 512, answers = ArrayDeque(answers.toList()))

    private fun pair(watch: FakeXiaomi, key: String = "0x0123 4567 89AB CDEF 0123456789abcdef", memory: MutableMap<String, String> = HashMap()) =
        phone(watch, memory, key).apply { connect(); run(30_000) }

    @Test fun `the pretend watch encrypts as the standard says`() {
        // RFC 3610, packet vector 1.
        val key = "C0C1C2C3C4C5C6C7C8C9CACBCCCDCECF".unhex()
        val nonce = "00000003020100A0A1A2A3A4A5".unhex()
        val aad = "0001020304050607".unhex()
        val plain = "08090A0B0C0D0E0F101112131415161718191A1B1C1D1E".unhex()
        val sealed = FakeXiaomi.ccmEncrypt(key, nonce, plain, 8, aad)
        assertEquals("588c979a61c663d2f066d0c2c0f989806d5f6b61dac38417e8d12cfdf926e0", sealed.hex())
        assertArrayEquals(plain, FakeXiaomi.ccmDecrypt(key, nonce, sealed, 8, aad))
        assertEquals(0xBB3D, FakeXiaomi.crc16("123456789".toByteArray()))
    }

    @Test fun `shows the phone's notifications and takes them away`() {
        val watch = FakeXiaomi()
        val phone = pair(watch)
        phone.notification(PhoneNotification(7, "com.whatsapp", "WhatsApp", "Ana", "Hola", "message", T0))
        phone.run(2_000)
        val n = watch.notes.single()
        assertEquals(listOf("com.whatsapp", "WhatsApp", "Ana", "", "Hola"), (1..5).map { n.text(it) })
        assertEquals(7, n.int(7))
        assertEquals(15, n.text(6)!!.length)
        phone.notificationGone(7)
        phone.notificationGone(8) // never shown
        phone.run(2_000)
        assertEquals(listOf("com.whatsapp" to 7), watch.dismissed)
        assertEquals(phone.log.toString(), emptyList<String>(), watch.rejected)
    }

    @Test fun `a call rings on the watch until it is answered`() {
        val watch = FakeXiaomi()
        val phone = pair(watch)
        phone.notification(PhoneNotification(9, "com.android.dialer", "Phone", "Ana", "Incoming call", "call", T0))
        phone.run(2_000)
        val n = watch.notes.single()
        assertEquals("phone", n.text(1))
        assertEquals("Ana", n.text(3))
        assertEquals(1, n.int(8))
        assertEquals(0, n.int(7))
        phone.notificationGone(9)
        phone.run(2_000)
        assertEquals(listOf("phone" to 0), watch.dismissed)
    }

    @Test fun `pairs with the auth key and logs in again next time`() {
        val watch = FakeXiaomi()
        val memory = HashMap<String, String>()
        val phone = pair(watch, memory = memory)
        assertEquals(1, phone.asked.size)
        assertEquals(phone.log.toString(), emptyList<String>(), watch.rejected)
        assertTrue(phone.log.toString(), watch.loggedIn)
        assertTrue(watch.sessionStarted)
        assertEquals("Xiaomi Watch S5 46mm", phone.ready!!.model)
        assertEquals("2.1.0.58", phone.ready!!.software)
        assertEquals(71, phone.ready!!.battery)
        assertEquals(FakeXiaomi.AUTH_KEY, memory["authKey"])
        assertEquals("Model", watch.companion!!.text(3))
        assertEquals(224, watch.companion!!.int(4))
        assertNotNull(watch.clock)
        assertEquals(175, watch.user!!.int(1))
        assertEquals(19860101, watch.user!!.int(3))
        assertEquals(1, watch.user!!.int(4))
        // Every frame of the watch got its ack.
        assertEquals(emptySet<Int>(), watch.unacked)

        val again = FakeXiaomi()
        val next = phone(again, memory).apply { connect(paired = true); run(30_000) }
        assertTrue(again.loggedIn)
        assertEquals(0, next.asked.size)
        assertNotNull(next.ready)
    }

    @Test fun `older watches with the older frames`() {
        val watch = Samples.full(v2 = false)
        val phone = pair(watch).sync(0, forMs = 120_000)
        assertEquals(phone.log.toString(), emptyList<String>(), watch.rejected)
        assertTrue(watch.loggedIn)
        assertEquals(1, phone.synced)
        assertEquals(1, store.workouts().size)
        assertEquals(55, store.days().single().restingHeartRate)
    }

    @Test fun `a key the watch does not know is refused`() {
        val watch = FakeXiaomi(authKey = "ffeeddccbbaa99887766554433221100".unhex())
        val phone = pair(watch)
        assertTrue(phone.failed!!, phone.failed!!.contains("refused the auth key"))
        assertNull(phone.ready)
        assertTrue(!watch.loggedIn)
    }

    @Test fun `what is not a key is not taken`() {
        val phone = pair(FakeXiaomi(), key = "my password")
        assertTrue(phone.failed!!.contains("isn't an auth key"))
    }

    @Test fun `a watch that does not answer is tried again later`() {
        val phone = pair(FakeXiaomi(silent = true))
        assertNotNull(phone.lost)
        assertNull(phone.failed)
    }

    @Test fun `a frame that got lost is sent again`() {
        val watch = FakeXiaomi(lose = 1)
        val phone = pair(watch)
        assertTrue(phone.log.toString(), watch.loggedIn)
        assertNotNull(phone.ready)
        assertEquals("sent twice", 2, watch.frames.count { it == 1 })
    }

    @Test fun `copies everything the watch saved`() {
        val watch = Samples.full(piece = 20)
        val phone = pair(watch).sync(0, forMs = 120_000)
        assertEquals(phone.log.toString(), 1, phone.synced)
        assertEquals(phone.log.toString(), emptyList<String>(), watch.rejected)
        assertEquals(7, watch.requested.size)
        // Everything copied was taken off the watch.
        assertEquals(7, watch.acked.size)
        assertTrue(watch.today.isEmpty() && watch.past.isEmpty())

        val minutes = store.minutes(LocalDate.of(2025, 12, 31)).associateBy { it.time }
        assertEquals(phone.log.joinToString("\n") + minutes, 72, minutes[DAY]?.heartRate)
        assertEquals(30, minutes.getValue(DAY).steps)
        assertEquals(20.0, minutes.getValue(DAY).distanceM, 0.0)
        assertNull("255 is no reading", minutes[DAY + 60])
        assertEquals(100, minutes.getValue(DAY + 120).steps)
        assertEquals(95, minutes.getValue(DAY + 120).heartRate)
        assertEquals(55, store.days().single().restingHeartRate)

        val nights = store.sleep().sortedBy { it.start }.map { Triple(it.start, it.end, it.kind) }
        assertEquals(listOf(
            Triple(OLD_NIGHT, OLD_NIGHT + 1800, SleepStage.LIGHT), Triple(OLD_NIGHT + 1800, OLD_NIGHT + 5400, SleepStage.DEEP),
            Triple(OLD_NIGHT + 5400, OLD_NIGHT + 6600, SleepStage.REM),
            Triple(NIGHT, NIGHT + 1800, SleepStage.LIGHT), Triple(NIGHT + 1800, NIGHT + 3600, SleepStage.DEEP),
            Triple(NIGHT + 3600, NIGHT + 5400, SleepStage.REM),
        ), nights)

        val w = store.workouts().single()
        assertEquals(WORKOUT, w.start)
        assertEquals(WORKOUT + 1800, w.end)
        assertEquals(ActivityType.OTHER, w.sport)
        assertEquals("Soccer", w.name)
        assertEquals(1700L, w.activeS)
        assertEquals(320.0, w.kcal!!, 0.0)
        assertEquals(140.0, w.heartRateAvg!!, 0.0)
        assertEquals(175.0, w.heartRateMax!!, 0.0)
        assertTrue(w.hasRoute)
        val track = store.tracks.load(w.id)!!
        assertEquals(listOf(0L, 60L, 120L), track.points.map { it.t / 1000 - WORKOUT })
        assertEquals(Samples.LAT, track.points.first().lat, 1e-5)
        assertEquals(Samples.LON + 0.001, track.points[1].lon, 1e-5)

        // Nothing new: nothing more is handed over.
        val saved = phone.saved.size
        phone.sync(T0, forMs = 60_000)
        assertEquals(2, phone.synced)
        assertEquals(saved, phone.saved.size)
    }

    @Test fun `the data can stay on the watch`() {
        val watch = Samples.full()
        val phone = pair(watch)
        phone.settings(mapOf("keepOnWatch" to "on"))
        phone.sync(0, forMs = 120_000)
        assertEquals(1, phone.synced)
        assertEquals(emptyList<String>(), watch.acked)
        assertEquals(1, store.workouts().size)
        // Files older than two days count as copied; newer ones may still grow and are read again next time.
        phone.sync(T0, forMs = 120_000)
        val all = (watch.today.keys + watch.past.keys).toSet()
        assertEquals(all - Samples.SLEEP_ID.hex(), watch.requested.drop(7).toSet())
        assertEquals(1, store.workouts().size)
    }

    @Test fun `live heart rate`() {
        val watch = FakeXiaomi()
        val phone = pair(watch)
        phone.wanted(Metric.HEART_RATE)
        assertEquals(listOf(1), watch.heartModes)
        watch.beat(141)
        watch.beat(0)
        phone.run(100)
        assertEquals(listOf(141.0), phone.sensors.map { it.second })
        phone.wanted()
        assertEquals(listOf(1, 0), watch.heartModes)
        assertEquals(emptyList<String>(), watch.rejected)
    }
}
