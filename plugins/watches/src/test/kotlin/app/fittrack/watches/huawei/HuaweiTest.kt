// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.huawei

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.pluginkit.ConnectedDevice
import app.fittrack.pluginkit.PhoneNotification
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.shared.health.HealthImport
import app.fittrack.shared.health.SleepStage
import app.fittrack.shared.health.WatchMinute
import app.fittrack.shared.health.WatchStore
import app.fittrack.watches.Files
import app.fittrack.watches.Phone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.time.LocalDate
import java.time.ZoneOffset

/** The Huawei plugin as it is in its file, on a pretend band. */
class HuaweiTest {
    @get:Rule val folder = TemporaryFolder()
    private val plugin = Files.plugin("huawei-band")
    private val store by lazy { WatchStore(folder.newFolder(), zone = { ZoneOffset.UTC }) }
    private val t0 = Bands.T0
    private val day = LocalDate.of(2026, 12, 22)

    private fun meet(band: FakeBand, memory: MutableMap<String, String> = HashMap(), settings: Map<String, String> = emptyMap(), forMs: Long = 10_000) =
        Phone(plugin, band, store, (t0 + 7200) * 1000, memory, settings).apply { connect(); run(forMs) }

    @Test fun `logs in the classic way and is known next time`() {
        for (version in 1..3) {
            val band = FakeBand(version = version)
            val memory = HashMap<String, String>()
            val phone = meet(band, memory)
            assertEquals(phone.log.toString(), "TIA-B09", phone.ready!!.model)
            assertEquals("1.0.0.76", phone.ready!!.software)
            assertEquals(77, phone.ready!!.battery)
            assertEquals(1, band.bondings)
            // The same band, a new connection: the key it kept still fits.
            val again = FakeBand(version = version).also { it.bonds.putAll(band.bonds) }
            assertNotNull(meet(again, memory).ready)
            assertEquals(0, again.bondings)
        }
    }

    @Test fun `shows the phone's notifications`() {
        val band = FakeBand()
        val phone = meet(band)
        assertTrue(band.notesOn)
        phone.notification(PhoneNotification(3, "com.whatsapp", "WhatsApp", "Ana", "Hola", "message", t0))
        val n = band.notes.single()
        assertEquals(1, n.int(1))
        assertEquals(0x7F, n.int(2))
        assertEquals("com.whatsapp", n.text(0x11))
        val texts = n.list(0x84)!!.list(0x8C)!!.lists(0x8D)
        assertEquals(listOf(3, 2, 1), texts.map { it.int(0x0E) })
        assertEquals(listOf("Ana", null, "Hola"), texts.map { it.text(0x10) })
        assertEquals(listOf(2, 2, 2), texts.map { it.int(0x0F) })
        // Only a call is taken away again: the band keeps the others until they are read.
        phone.notificationGone(3)
        assertEquals(1, band.notes.size)
    }

    @Test fun `long texts are cut to what the band shows`() {
        val band = FakeBand().also { it.noteLength = 100 }
        val phone = meet(band)
        phone.notification(PhoneNotification(1, "com.google.android.gm", "Gmail", "", "y".repeat(300), "email", t0))
        val n = band.notes.single()
        assertEquals(0x0F, n.int(2))
        val texts = n.list(0x84)!!.list(0x8C)!!.lists(0x8D)
        assertEquals("Gmail", texts[0].text(0x10))
        assertEquals("y".repeat(87) + "...", texts[2].text(0x10))
    }

    @Test fun `a call rings until it is answered`() {
        val band = FakeBand()
        val phone = meet(band)
        phone.notification(PhoneNotification(5, "com.android.dialer", "Phone", "Ana", "Incoming call", "call", t0))
        assertEquals(1, band.notes[0].int(2))
        assertNull(band.notes[0].text(0x11))
        assertEquals("Ana", band.notes[0].list(0x84)!!.list(0x8C)!!.lists(0x8D).single().text(0x10))
        phone.notificationGone(5)
        assertEquals(0x0C, band.notes[1].int(2))
    }

    @Test fun `an alarm rings as a call until it is stopped`() {
        val band = FakeBand()
        val phone = meet(band)
        phone.notification(PhoneNotification(6, "com.sec.android.app.clockpackage", "Clock", "Alarm", "07:00", "alarm", t0))
        assertEquals(1, band.notes[0].int(2))
        assertEquals("Alarm", band.notes[0].list(0x84)!!.list(0x8C)!!.lists(0x8D).single().text(0x10))
        phone.notificationGone(6)
        assertEquals(0x0C, band.notes[1].int(2))
    }

    /** The key as the band plugin that was part of the app saved it. */
    @Test fun `a band paired before knows us again`() {
        val band = FakeBand().also { it.bonds["A1B2C3"] = "00112233445566778899aabbccddeeff".unhex() }
        val memory = hashMapOf("known" to "1", "keys" to """{"secret":"00112233445566778899aabbccddeeff","phoneAddress":"FF:FF:FF:A1:B2:C3","phoneId":"00"}""")
        assertNotNull(meet(band, memory).ready)
        assertEquals(0, band.bondings)
    }

    @Test fun `logs in to lite bands`() {
        for (algo in 0..1) assertNotNull(meet(FakeBand(version = 3, support = 2, algo = algo)).ready)
    }

    @Test fun `says so when the band wants the newest pairing`() {
        assertTrue(meet(FakeBand(version = 3, support = 4, loginType = 6)).failed!!.contains("newer pairing"))
    }

    @Test fun `a band that does not accept the key is asked three times`() {
        val memory = hashMapOf("known" to "1")
        fun mute() = FakeBand().apply { silent += 1 to 0x07 }
        repeat(2) { assertNotNull(meet(mute(), memory).run { lost.takeIf { failed == null } }) }
        assertNotNull(meet(mute(), memory).failed)
        // One that never knew us is not.
        assertNotNull(meet(mute()).failed)
    }

    private fun report(vararg bpm: Int) = Tlv().list(0x81, Tlv().also { box -> bpm.forEach { box.list(0x82, Tlv().byte(3, it).int(4, t0.toInt()).byte(5, 3)) } })

    @Test fun `live heart rate`() {
        val band = FakeBand()
        val phone = meet(band)
        phone.wanted(Metric.HEART_RATE)
        assertTrue(band.live)
        band.push(0x19, 0x03, report(140, 142))
        // 255 is "no reading": the band is not on the wrist.
        band.push(0x19, 0x03, report(255))
        band.push(0x07, 0x1C, Tlv().byte(1, 88))
        band.push(0x07, 0x1C, Tlv().int(0x7F, 100000))
        band.push(0x01, 0x27, Tlv().byte(1, 60))
        phone.run(100)
        assertEquals(listOf(142.0, 88.0), phone.sensors.map { it.second })
        val asked = band.asked.count { it == "19/01" }
        phone.run(140_000)
        assertEquals("asked again after a silence", asked + 2, band.asked.count { it == "19/01" })
        phone.wanted()
        assertFalse(band.live)
        phone.run(100_000)
        assertEquals(asked + 3, band.asked.count { it == "19/01" })
        // Afterwards the band goes back to what it did before.
        for ((id, intervals, always) in listOf(Triple("off", false, false), Triple("intervals", true, false), Triple("always", true, true))) {
            phone.settings(mapOf("dayHeartRate" to id))
            phone.wanted(Metric.HEART_RATE)
            assertTrue(band.live)
            phone.wanted()
            assertEquals(intervals, band.intervals)
            assertEquals(always, band.always)
        }
    }

    @Test fun `copies everything the band saved`() {
        val band = Bands.full()
        val phone = meet(band).sync(t0 - 86_400)
        assertEquals(phone.log.toString(), 1, phone.synced)
        val minutes = store.minutes(day)
        assertEquals(WatchMinute(t0, steps = 100, distanceM = 80.0, heartRate = 72), minutes[0])
        assertEquals(WatchMinute(t0 + 60, steps = 10, heartRate = 90, oxygen = 97, restingHeartRate = 54), minutes[1])
        assertNull(minutes[2].heartRate)
        assertEquals(97.0, store.readings(t0 * 1000, (t0 + 120) * 1000).getValue(Metric.OXYGEN_SATURATION).single().value, 0.0)

        val w = store.workouts().single()
        assertEquals(ActivityType.RUNNING, w.sport)
        assertTrue(w.hasRoute && w.hasHeartRate)
        assertEquals(130.0, w.heartRateAvg!!, 0.01)
        assertEquals(1190L, w.activeS)
        val track = store.tracks.load(w.id)!!
        assertEquals(290.0, track.distanceM(), 2.0)
        assertEquals(48.0, track.points.first().lat, 1e-9)
        assertEquals(11.0, track.points.first().lon, 1e-9)
        assertEquals(500.0, track.points.first().alt!!, 0.0)
        assertEquals((t0 + 15) * 1000, track.heartRate.last().t)
        // During the workout its own readings, outside the all-day ones.
        assertEquals(listOf(120, 130, 140), store.heartRate(t0 * 1000, (t0 + 1200) * 1000).map { it.second })

        val import = HealthImport("app.fittrack.source.huaweiband", "1", "hb-", "Huawei Band 4 Pro")
        val snapshot = store.snapshot(day.minusDays(1), (t0 + 7200) * 1000, "Huawei Band 4 Pro")
        val plan = import.plan(snapshot, emptyList(), 1000)
        val run = plan.emit.filterIsInstance<SessionRecord>().single { it.activity == ActivityType.RUNNING }
        assertEquals(w.id, HealthImport.exerciseId(run.id))
        assertEquals(3500.0, run.summary[Metric.DISTANCE]!!, 0.0)
        assertEquals(25.0, run.summary[Metric.ELEVATION_GAINED]!!, 0.0)
        val night = plan.emit.filterIsInstance<SessionRecord>().single { it.activity == ActivityType.SLEEP }
        assertEquals(150.0, night.summary[Metric.SLEEP_DURATION]!!, 0.0)
        assertEquals(90.0, night.summary[Metric.SLEEP_DEEP]!!, 0.0)
        assertEquals(110.0, plan.emit.filterIsInstance<SampleRecord>().single { it.metric == Metric.STEPS }.value, 0.0)
        assertTrue(import.plan(snapshot, plan.emit, 2000).isEmpty)

        // Workouts that are here already are not fetched again.
        phone.sync(t0 - 86_400)
        assertEquals(1, band.asked.count { it == "17/0a" })
        assertEquals(3, store.minutes(day).size)
        assertEquals(listOf(SleepStage.LIGHT, SleepStage.DEEP), store.sleep().map { it.kind })
    }

    /** A value measured by hand can come as a report of its own for a minute that has one already. */
    @Test fun `a minute reported in parts keeps all of them`() {
        val band = FakeBand().apply {
            minutes = listOf(
                Tlv().short(2, 0).int(3, t0.toInt())
                    .list(0x84, Bands.minute(0, "8001" + "62")).list(0x84, Bands.minute(0, "42" + "000a" + "48"))
                    .list(0x84, Bands.minute(1, "8001" + "00")).list(0x84, Bands.minute(2, "8004" + "07")),
            )
        }
        val phone = meet(band).sync(t0).sync(t0)
        assertEquals(WatchMinute(t0, steps = 10, heartRate = 72, oxygen = 98), store.minutes(day).first())
        assertTrue(phone.log.toString(), phone.log.any { "blood oxygen: 1, not understood: 800407" in it })
    }

    /** Jan 1: the Band 4 Pro refuses 07/24, so there is no switch; bands that list it measure all day. */
    @Test fun `blood oxygen is measured all day only by bands that list it`() {
        val band = FakeBand()
        meet(band)
        assertEquals("{01:01}", band.told["07/24"])
        val other = FakeBand().apply { unlisted += 0x24 }
        val phone = meet(other)
        assertFalse(other.asked.contains("07/24"))
        assertTrue(phone.log.toString(), phone.log.any { "blood oxygen: only measured on the band" in it })
    }

    @Test fun `a question for satellite data is answered`() {
        val band = FakeBand()
        val phone = meet(band)
        phone.position = ConnectedDevice.Position(48.1374, 11.5755, null, 4.0, (t0 + 7200) * 1000)
        // On connecting (02: 1) there is none to give, as from a phone without a network (the band wants Huawei's file).
        band.push(0x1F, 0x01, Tlv().list(0x81, Tlv().byte(2, 1).int(3, 1_798_570_000)))
        phone.run(11_000)
        assertFalse(band.told.containsKey("1f/02"))
        assertEquals("{7f:000186a7}", band.told["1f/01"])
        assertFalse(phone.log.toString(), band.asked.contains("18/07"))
        // Looking for its position (02: 2, the user's band, Dec 29): the phone's position goes to it.
        band.push(0x1F, 0x01, Tlv().list(0x81, Tlv().byte(2, 2).int(3, 1_798_570_000)))
        phone.run(150_000)
        assertEquals("{7f:000186a7}", band.told["1f/01"])
        assertEquals(0, band.asked.count { it == "18/07" })
        assertTrue(band.asked.count { it == "18/03" } in 115..121)
    }

    /** Dec 30, the user's band in an indoor workout: it asked every 5 s with 02: 1 and never said 02: 2. */
    @Test fun `a band that keeps asking for satellite data gets the phone's position, once in 10 minutes`() {
        val band = FakeBand()
        val phone = meet(band)
        phone.position = ConnectedDevice.Position(48.1374, 11.5755, null, 4.0, (t0 + 7200) * 1000)
        repeat(3) { band.push(0x1F, 0x01, Tlv().list(0x81, Tlv().byte(2, 1).int(3, 1_798_570_000))); phone.run(5_000) }
        phone.run(150_000)
        val sent = band.asked.count { it == "18/03" }
        assertTrue("$sent", sent in 110..121)
        repeat(3) { band.push(0x1F, 0x01, Tlv().list(0x81, Tlv().byte(2, 2).int(3, 1_798_570_000))); phone.run(5_000) }
        phone.run(150_000)
        assertEquals(sent, band.asked.count { it == "18/03" })
        phone.run(400_000)
        band.push(0x1F, 0x01, Tlv().list(0x81, Tlv().byte(2, 2).int(3, 1_798_570_000)))
        phone.run(150_000)
        assertTrue(band.asked.count { it == "18/03" } > sent + 100)
    }

    /** User, Dec 29: the band gets the phone's position when it starts its GPS, for two minutes only. */
    @Test fun `the band gets the phone's position for two minutes when it starts its GPS`() {
        val band = FakeBand()
        val phone = meet(band)
        // Asked on connecting, so the band knows the phone gives positions (Dec 30: the band said nothing otherwise).
        assertEquals(1, band.asked.count { it == "18/01" })
        phone.position = ConnectedDevice.Position(48.1374, 11.5755, 180.0, 4.0, (t0 + 7200) * 1000)
        band.push(0x18, 0x02, Tlv().byte(1, 1))
        phone.run(200_000)
        assertEquals("{7f:000186a0}", band.told["18/02"])
        assertEquals(0, band.asked.count { it == "18/07" })
        val sent = band.asked.count { it == "18/03" }
        assertTrue("$sent", sent in 115..121)
        assertTrue(phone.gpsAsked.all { it in 1..120_000 })
        // Latitude and longitude as 8 bytes, most significant first, as the band said it takes them.
        val lat = java.nio.ByteBuffer.allocate(8).putDouble(48.1374).array().joinToString("") { "%02x".format(it) }
        assertTrue(band.told["18/03"]!!, lat in band.told["18/03"]!!)
        assertTrue(phone.log.toString(), phone.log.any { it.startsWith("the phone's position went to the band") })
    }

    @Test fun `the phone's position stops when the band has its own or says no more`() {
        val band = FakeBand()
        val phone = meet(band)
        phone.position = ConnectedDevice.Position(48.1374, 11.5755, null, 4.0, (t0 + 7200) * 1000)
        band.push(0x18, 0x02, Tlv().byte(1, 1))
        phone.run(10_000)
        band.push(0x18, 0x02, Tlv().byte(1, 0))
        phone.run(5_000)
        val sent = band.asked.count { it == "18/03" }
        phone.run(60_000)
        assertEquals(sent, band.asked.count { it == "18/03" })
        band.push(0x18, 0x02, Tlv().byte(1, 1))
        band.gpsAnswer = 100001
        phone.run(60_000)
        assertEquals(sent + 1, band.asked.count { it == "18/03" })
        // Without a position (no permission, location off) nothing goes to the band.
        val none = FakeBand()
        val alone = meet(none)
        none.push(0x18, 0x02, Tlv().byte(1, 1))
        alone.run(130_000)
        assertFalse(none.asked.contains("18/03"))
        assertEquals(0, alone.gpsAsked.count { it > 120_000 })
    }

    @Test fun `steps of the day`() {
        val band = FakeBand()
        val phone = meet(band)
        phone.wanted(Metric.STEPS)
        phone.run(100_000)
        assertTrue(phone.sensors.isEmpty())
        assertEquals("not asked forever", 5, band.asked.count { it == "07/03" })
        phone.wanted()
        band.today = 4_000 to 1_500
        phone.wanted(Metric.STEPS)
        phone.run(25_000)
        assertEquals(List(3) { Metric.STEPS to 5_500.0 }, phone.sensors)
        phone.wanted()
        phone.run(60_000)
        assertEquals(3, phone.sensors.size)
    }

    /** Dec 29, a Huawei Band 4 Pro: a route file that reads as starting in 1970 at 0° 0° is left out, and asked for again. */
    @Test fun `a route that can't be the workout's is left out`() {
        val wrong = Bands.gpsFile(30).also { java.nio.ByteBuffer.wrap(it).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(0x21, -8192).putDouble(0x25, 0.0).putDouble(0x2D, 0.0) }
        meet(Bands.full().apply { gps = wrong }).sync(t0 - 86_400)
        assertFalse(store.workouts().single().hasRoute)
        assertTrue("asked for again", "workout/$t0" !in store.copied())
    }

    /** Dec 29, a Band 4 Pro with firmware 1.5.0.66: the start of the route sits 15 bytes later than Gadgetbridge reads it. */
    @Test fun `a route whose start sits further in is read`() {
        val points = 300
        val file = java.nio.ByteBuffer.allocate(77 + 15 * points).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            // What the band sent before the start, as in its connection log.
            put(byteArrayOf(0, 0, 0, 0, 0, 0, 50, 10, 0, 1, 0, 7, 0, 2, 1, 0)); position(0x20); put(1); position(0x2E); put(1)
            position(0x2F); put(0); putInt((Bands.T0 + 600).toInt()); putDouble(11.5755); putDouble(48.1374); position(77)
            repeat(points) { i -> putShort(if (i == 0) 0 else 1); putShort(0); putFloat(0f); putFloat(if (i == 0) 0f else 2f); put(0); put(0); put(0) }
        }.array()
        meet(Bands.full().apply { gps = file }).sync(t0 - 86_400)
        val track = store.tracks.load(t0.toString())!!
        assertEquals(points, track.points.size)
        assertEquals((Bands.T0 + 600) * 1000, track.points.first().t)
        assertEquals(48.1374, track.points.first().lat, 1e-6)
        assertEquals(11.5755, track.points.first().lon, 1e-6)
        assertEquals(598.0, track.distanceM(), 5.0)
        assertTrue("workout/$t0" in store.copied())
    }

    /** A match is longer than the route that is saved, but its speeds are not thinned. */
    @Test fun `speeds of a workout keep every second`() {
        val t = Bands.T0
        meet(Bands.full().apply {
            gps = Bands.gpsFile(5400)
            // As long as its route: points from after a workout are left out.
            totals = mapOf(7 to Tlv().short(2, 7).byte(3, 1).int(4, t.toInt()).int(5, (t + 5400).toInt()).int(6, 210).int(7, 3500).int(8, 3900).int(0x0B, 250).int(0x12, 5390).byte(0x14, 1))
        }).sync(t0 - 86_400)
        val track = store.tracks.load(t0.toString())!!
        assertEquals(2000, track.points.size)
        assertEquals(5400, track.speeds.size)
        assertEquals(10.0, track.speeds[100].v, 0.05)
    }

    @Test fun `without a route the band's own speed counts`() {
        meet(Bands.full().apply { gps = null }).sync(t0 - 86_400)
        assertTrue(store.workouts().single().let { !it.hasRoute && it.hasHeartRate })
        val speeds = store.tracks.load(t0.toString())!!.speeds
        assertEquals("readings every 5 s, filled in", 16, speeds.size)
        assertTrue(speeds.all { it.v == 2.5 })
        assertTrue("workout/$t0" in store.copied())
    }
}

/** What pretend bands have saved. */
object Bands {
    /** 2026-12-22 10:00 UTC. */
    const val T0 = 1_797_933_600L

    fun minute(offset: Int, hex: String) = Tlv().byte(5, offset).put(6, hex.unhex())

    /** Header of a workout's readings: every 5 s, heart rate and speed. */
    private fun samples(number: Int, bpm: List<Int>) = Tlv().short(2, number).short(3, 0)
        .put(4, ByteBuffer.allocate(14).putShort(number.toShort()).putShort(0).putInt(T0.toInt()).put(5).putShort(bpm.size.toShort()).put(3).putShort(3).array())
        .put(5, bpm.flatMap { listOf(it.toByte(), 0, 25) }.toByteArray())

    fun gpsFile(points: Int): ByteArray = ByteBuffer.allocate(70 + 19 * points + 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
        position(0x20); put(3); putInt(T0.toInt()); putDouble(11.0); putDouble(48.0); putDouble(500.0); position(70)
        repeat(points) { i -> putShort(1); putShort(0); putFloat(0f); putFloat(if (i == 0) 0f else 10f); put(1); put(2); put(0); putShort((500 + i).toShort()); putShort(0) }
    }.array()

    fun full() = FakeBand().apply {
        minutes = listOf(
            Tlv().short(2, 0).int(3, T0.toInt()).list(0x84, minute(0, "4a0064" + "0050" + "48")).list(0x84, minute(1, "c2" + "03" + "000a" + "5a" + "61" + "36")),
            Tlv().short(2, 1).int(3, (T0 + 3600).toInt()).list(0x84, minute(0, "40ff")),
        )
        sleep = listOf(
            Tlv().short(2, 0)
                .list(0x83, Tlv().byte(4, 6).put(5, ByteBuffer.allocate(6).putInt((T0 - 36_000).toInt()).putShort(60).array()))
                .list(0x83, Tlv().byte(4, 7).put(5, ByteBuffer.allocate(6).putInt((T0 - 36_000 + 3_600).toInt()).putShort(90).array())),
        )
        workouts = listOf(Tlv().short(6, 7).short(7, 1).short(8, 0))
        totals = mapOf(7 to Tlv().short(2, 7).byte(3, 1).int(4, T0.toInt()).int(5, (T0 + 1200).toInt()).int(6, 210).int(7, 3500).int(8, 3900).int(0x0B, 250).int(0x12, 1190).byte(0x14, 1))
        samples = mapOf((7 to 0) to samples(7, listOf(120, 130, 255, 140)))
        gps = gpsFile(30)
    }
}
