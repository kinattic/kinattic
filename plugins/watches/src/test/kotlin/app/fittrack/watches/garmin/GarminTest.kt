// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.garmin

import app.fittrack.plugin.Metric
import app.fittrack.pluginkit.PhoneNotification
import app.fittrack.shared.fit.FileType
import app.fittrack.shared.fit.GARMIN_EPOCH_S
import app.fittrack.shared.fit.Samples
import app.fittrack.shared.health.WatchStore
import app.fittrack.watches.Files
import app.fittrack.watches.Phone
import app.fittrack.watches.PretendDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneId
import java.time.ZoneOffset

/** The Garmin plugin as it is in its file, on a pretend watch. */
class GarminTest {
    @get:Rule val folder = TemporaryFolder()
    private val plugin = Files.plugin("garmin-watch")
    private val store by lazy { WatchStore(folder.newFolder(), zone = { ZoneOffset.UTC }) }

    private fun meet(watch: FakeWatch, memory: MutableMap<String, String> = HashMap(), zone: ZoneId = ZoneOffset.UTC, settings: Map<String, String> = emptyMap(), multiLink: Boolean = true) =
        Phone(plugin, watch, store, Samples.T * 1000, memory, settings, has = { multiLink != it.startsWith("plain") }, timeZone = zone).apply { connect(paired = memory.isNotEmpty()) }

    private val files get() = mutableListOf(FileType.MONITOR to Samples.day(), FileType.ACTIVITY to Samples.run(), FileType.SLEEP to Samples.night())

    @Test fun `the two get to know each other`() {
        val watch = FakeWatch()
        val memory = HashMap<String, String>()
        val phone = meet(watch, memory)
        assertEquals("Forerunner 165", phone.ready!!.model)
        assertEquals("19.05", phone.ready!!.software)
        assertEquals(77, phone.battery)
        assertEquals(1, phone.bonds)
        assertTrue(watch.events.toString(), watch.events.containsAll(listOf(TIME_UPDATED, SYNC_READY, PAIR_COMPLETE, SETUP_WIZARD_COMPLETE)))
        // It is set up only once.
        val later = FakeWatch()
        assertEquals(0, meet(later, memory).bonds)
        assertFalse(SETUP_WIZARD_COMPLETE in later.events)
    }

    private fun attr(code: Int, value: String) = byteArrayOf(code.toByte()) + value.toByteArray().let { v -> byteArrayOf(v.size.toByte(), (v.size shr 8).toByte()) + v }

    @Test fun `shows the phone's notifications once the watch wants them`() {
        val watch = FakeWatch()
        val phone = meet(watch)
        // Not before it asked for them.
        phone.notification(PhoneNotification(7, "com.whatsapp", "WhatsApp", "Ana", "Hola", "message", 1_767_225_600))
        assertEquals(emptyList<List<Long>>(), watch.noteUpdates)
        watch.subscribe()
        phone.run(1_000)
        assertEquals(listOf(0, 0, 1), watch.subscription) // OK, subscribed, on

        phone.notification(PhoneNotification(7, "com.whatsapp", "WhatsApp", "Ana", "Hola", "message", 1_767_225_600))
        assertEquals(listOf(listOf(0L, 12L, 1L, 7L)), watch.noteUpdates)
        val expected = byteArrayOf(0, 7, 0, 0, 0) + attr(0, "com.whatsapp") + attr(1, "Ana") + attr(3, "Hola") + attr(5, "20260101T000000") + attr(4, "4")
        assertEquals(expected.toList(), watch.noteData.single().toList())

        // Changed, then gone.
        phone.notification(PhoneNotification(7, "com.whatsapp", "WhatsApp", "Ana", "Hola otra vez", "message", 1_767_225_600))
        phone.notificationGone(7)
        assertEquals(listOf(listOf(1L, 12L, 1L, 7L), listOf(2L, 12L, 0L, 7L)), watch.noteUpdates.drop(1))
    }

    @Test fun `long messages come in pieces, cut to what the watch shows`() {
        val watch = FakeWatch().also { it.messageLength = 500 }
        val phone = meet(watch)
        watch.subscribe()
        phone.run(1_000)
        phone.notification(PhoneNotification(3, "com.google.android.gm", "Gmail", "", "z".repeat(800), "email", 1_767_225_600))
        assertEquals(6L, watch.noteUpdates.single()[1])
        val data = watch.noteData.single()
        assertTrue(data.size > 500)
        val latin = String(data, Charsets.ISO_8859_1)
        assertTrue(latin.contains("Gmail\u0003\u00F4\u0001" + "z".repeat(500) + "\u0005"))
        assertTrue(latin.endsWith("\u0004\u0003\u0000800")) // the whole length
        watch.askAppName("com.google.android.gm")
        phone.run(1_000)
        assertEquals((byteArrayOf(1) + "com.google.android.gm".toByteArray() + byteArrayOf(0) + attr(0, "Gmail")).toList(), watch.noteData[1].toList())
    }

    @Test fun `a call rings on the watch until it is answered`() {
        val watch = FakeWatch()
        val phone = meet(watch)
        watch.subscribe()
        phone.run(1_000)
        phone.notification(PhoneNotification(9, "com.android.dialer", "Phone", "Ana", "Incoming call", "call", 1_767_225_600))
        phone.notificationGone(9)
        assertEquals(listOf(listOf(0L, 1L, 1L, 9L), listOf(2L, 1L, 0L, 9L)), watch.noteUpdates)
    }

    @Test fun `it tells the time with the next changes of the clock`() {
        val watch = FakeWatch()
        val phone = meet(watch, zone = ZoneId.of("Europe/Berlin"))
        watch.askTime()
        phone.run(1_000)
        // The clocks change on March 29 and October 25, 2026, at 01:00 UTC.
        assertEquals(listOf(77L, 3600L, 1_792_890_000 - GARMIN_EPOCH_S, 1_774_746_000 - GARMIN_EPOCH_S), watch.times.filterIndexed { i, _ -> i != 1 })
        assertTrue(watch.times[1] - (Samples.T - GARMIN_EPOCH_S) in 0..5)
    }

    @Test fun `copies files the usual way, and only new ones the next time`() {
        val watch = FakeWatch(files = files)
        val phone = meet(watch).sync()
        assertEquals(1, phone.synced)
        assertEquals(1.0, phone.progress, 1e-6)
        assertEquals("the workout first", listOf(0, 2), watch.downloads.take(2))
        assertEquals(4, watch.downloads.size)
        assertTrue(store.tracks.load(store.workouts().single().id)!!.hasRoute)
        assertTrue(store.sleep().isNotEmpty())
        assertTrue(SYNC_COMPLETE in watch.events)

        watch.downloads.clear()
        phone.sync()
        assertEquals(listOf(0), watch.downloads)
        // The file of today has grown.
        watch.files[0] = FileType.MONITOR to Samples.day() + Samples.day()
        phone.sync()
        assertEquals(4, phone.fits.size)
        assertEquals(3, phone.synced)
    }

    @Test fun `older watches have no streams`() {
        val phone = meet(FakeWatch(multiLink = false, files = files), multiLink = false)
        assertNotNull(phone.ready)
        assertEquals(3, phone.sync().fits.size)
        phone.wanted(Metric.HEART_RATE)
    }

    @Test fun `the newest watches are asked their way when the usual one brings nothing`() {
        val watch = FakeWatch(files = files, newest = true)
        watch.lose += listOf(3, 40, 41, 90)
        val memory = HashMap<String, String>()
        val phone = meet(watch, memory).sync(forMs = 120_000)
        assertEquals(phone.log.toString(), 3, phone.fits.size)
        assertEquals(1, store.workouts().size)
        assertEquals("where the next list begins", "3", memory["nextPage"])
        watch.files += FileType.ACTIVITY to Samples.run(Samples.T + 7200)
        val again = meet(FakeWatch(files = watch.files, newest = true), memory, settings = mapOf("newer" to "on")).sync(forMs = 60_000)
        assertEquals(1, again.fits.size)
        assertEquals(2, store.workouts().size)
    }

    @Test fun `a damaged file is asked for again next time`() {
        val watch = FakeWatch(files = files)
        val phone = meet(watch)
        watch.damage = true
        phone.sync(forMs = 60_000)
        assertEquals(0, phone.synced)
        assertTrue(phone.syncFailed!!.startsWith("The sync didn't finish"))
        watch.damage = false
        assertEquals(3, phone.sync().fits.size)
        assertEquals(1, phone.synced)
    }

    @Test fun `a watch that goes silent ends the wait`() {
        val watch = FakeWatch(files = files)
        val phone = meet(watch)
        watch.paused = true
        phone.sync(forMs = 200_000)
        assertNotNull(phone.syncFailed)
        val deaf = Phone(plugin, object : PretendDevice { override val outbox = ArrayDeque<ByteArray>(); override fun receive(p: ByteArray) = Unit }, store, has = { !it.startsWith("plain") })
        deaf.connect()
        deaf.run(40_000)
        assertNull(deaf.ready)
        assertTrue(deaf.lost!!.startsWith("The watch doesn't answer"))
    }

    @Test fun `live values come while they are wanted`() {
        val watch = FakeWatch()
        val phone = meet(watch)
        phone.wanted(Metric.HEART_RATE, Metric.STEPS)
        watch.live(HEART_RATE, 3, 0, 48, 255, 255)
        watch.live(HEART_RATE, 3, 141, 48, 255, 255)
        watch.live(STEPS, 0x10, 0x27, 0, 0, 0, 0x30, 0, 0)
        phone.run(100)
        assertEquals(listOf(Metric.HEART_RATE to 141.0, Metric.STEPS to 10_000.0), phone.sensors)
        phone.wanted()
        assertFalse(watch.isLive(HEART_RATE))
        phone.wanted(Metric.HEART_RATE)
        assertTrue(watch.isLive(HEART_RATE))
    }

    @Test fun `it says when there is something new`() {
        val watch = FakeWatch()
        val phone = meet(watch)
        watch.finishedWorkout()
        phone.run(1_000)
        assertEquals(1, phone.news)
    }

    @Test fun `another device is refused`() {
        val phone = Phone(plugin, FakeWatch(), store, has = { false })
        phone.connect()
        assertTrue(phone.failed!!.contains("Garmin protocol"))
    }
}
