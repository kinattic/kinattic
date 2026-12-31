package app.fittrack.scale

import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Frames below are captures published with the MIT-licensed renpho-escs20m library. */
class ScaleProtocolTest {
    private val male43 = ScaleUser(male = true, birthYear = 1983, heightCm = 170.0)

    private fun writes(events: List<ScaleEvent>) = events.filterIsInstance<ScaleEvent.Write>()
    private fun finals(events: List<ScaleEvent>) = events.filterIsInstance<ScaleEvent.Final>().map { it.reading }

    // ---- QN ---------------------------------------------------------------

    @Test fun qnCommandsCarryChecksums() {
        assertEquals("1309ff01100000002c", Qn.unitCommand(WeightUnit.KG).hex())
        assertEquals("1f05ff1033", Qn.endCommand().hex())
        val init = Qn.initCommand(Qn.EPOCH_OFFSET_S + 0x01020304)
        assertEquals("2008ff04030201", init.copyOf(7).hex())
        assertEquals(sum8(init, 0, 7), init.u8(7))
    }

    @Test fun qnGuestProfile() {
        val cmd = Qn.profileCommand(male43, year = 2026)
        // a0 0d 02 fe ff ee <male> <43> <1700 mm> <algo 4> 02 <sum>
        assertEquals("a00d02feffee002b06a40402", cmd.copyOf(12).hex())
        assertEquals(sum8(cmd, 0, 12), cmd.u8(12))
        // No profile: algorithm 0 so the scale still weighs but skips body fat.
        assertEquals(0, Qn.profileCommand(null, 2026).u8(10))
    }

    @Test fun qnExtendedSessionAnswersRequestsOnceAndReportsBodyFat() {
        val s = QnSession(male43, nowEpochS = { Qn.EPOCH_OFFSET_S + 100 }, year = { 2026 })
        val unit = s.onNotification(hexBytes("1205ff0115"))
        assertEquals(listOf("1309ff01100000002c"), writes(unit).map { it.bytes.hex() })
        assertTrue(s.onNotification(hexBytes("1205ff0115")).isEmpty())

        val init = writes(s.onNotification(hexBytes("1405ff0117")))
        assertEquals(1, init.size)
        assertTrue("init goes to FFE4 on FFE0 scales", init[0].alt)

        val profile = writes(s.onNotification(hexBytes("2105ff0126")))
        assertEquals(0xA0, profile.single().bytes.u8(0))

        val live = s.onNotification(hexBytes("100efffe001d4700000000000020"))
        assertEquals(listOf(ScaleEvent.Live(74.95)), live)

        val done = s.onNotification(hexBytes("100eff01021db501fe01fc00d8c6"))
        assertEquals(listOf("1f05ff1033"), writes(done).map { it.bytes.hex() })
        assertEquals(Reading(76.05, 510, 21.6), finals(done).single())

        assertTrue("duplicate final ignored", s.onNotification(hexBytes("100eff01021db501fe01fc00d8c6")).isEmpty())
    }

    @Test fun qnBasicSessionStreamsWithoutProfileAndEchoesVendorByte() {
        val s = QnSession(user = null)
        assertTrue("basic pre-measurement needs no reply", s.onNotification(hexBytes("2104153a")).isEmpty())
        assertEquals(listOf(ScaleEvent.Live(72.6)), s.onNotification(hexBytes("100b151c5c0000000000a8")))
        s.onNotification(hexBytes("100b151c6b0000000000b7"))
        val done = s.onNotification(hexBytes("100b151c660101fa01ee9d"))
        assertEquals("1f051510", writes(done).single().bytes.copyOf(4).hex())
        assertEquals(Reading(72.7, 506, null), finals(done).single())
    }

    @Test fun qnBasicSessionEstimatesBodyFatWhenProfileKnown() {
        val s = QnSession(male43, year = { 2026 })
        val r = finals(s.onNotification(hexBytes("100b151c660101fa01ee9d"))).single()
        assertEquals(BodyFat.estimate(72.7, 506, male43, 2026), r.bodyFatPct)
    }

    // ---- body fat -----------------------------------------------------------

    @Test fun bodyFatMatchesScaleBroadcasts() {
        // (sex, age, height, weight, impedance) -> what the scale itself reported (algorithm 0x04)
        val m = ScaleUser(true, 2026 - 43, 170.0)
        assertEquals(21.0, BodyFat.estimate(74.95, 505, m, 2026)!!, 0.1)
        assertEquals(24.3, BodyFat.estimate(81.30, 505, m, 2026)!!, 0.1)
        val f38 = ScaleUser(false, 2026 - 38, 155.0)
        assertEquals(42.5, BodyFat.estimate(81.65, 510, f38, 2026)!!, 0.1)
        val f28 = ScaleUser(false, 2026 - 28, 185.0)
        assertEquals(23.0, BodyFat.estimate(75.25, 509, f28, 2026)!!, 0.1)
        assertNull(BodyFat.estimate(75.0, 0, m, 2026))
        assertNull(BodyFat.estimate(75.0, 500, null, 2026))
    }

    // ---- 55 AA ----------------------------------------------------------------

    @Test fun x55aaBasicSession() {
        val s = X55aaSession(extended = false, user = null, lastWeightKg = null)
        assertEquals(listOf("55aa9000040100000094"), s.onConnected().map { (it as ScaleEvent.Write).bytes.hex() })
        assertEquals(listOf(ScaleEvent.Live(70.65)), s.onNotification(hexBytes("55aa1400070000001b990000ce")))
        assertEquals(Reading(70.25, 586, null), finals(s.onNotification(hexBytes("55aa1400070100001b71024af3"))).single())
        assertTrue("one final per session", finals(s.onNotification(hexBytes("55aa14000701000023b903110b"))).isEmpty())
    }

    @Test fun x55aaSplitNotificationsReassemble() {
        val s = X55aaSession(extended = false, user = null, lastWeightKg = null)
        val frame = hexBytes("55aa14000701000023b903110b")
        assertTrue(s.onNotification(frame.copyOfRange(0, 6)).isEmpty())
        assertEquals(91.45, finals(s.onNotification(frame.copyOfRange(6, frame.size))).single().weightKg, 0.001)
    }

    @Test fun x55aaExtendedWaitsFor0x18() {
        val s = X55aaSession(extended = true, user = male43, lastWeightKg = 80.0, nowEpochS = { 1_766_000_000 }, utcOffsetS = { 3600 })
        val connect = s.onConnected().map { (it as ScaleEvent.Write).bytes }
        assertEquals(listOf(0x97, 0x96, 0x90), connect.map { it.u8(2) })
        assertTrue("0x14 final on extended is progress only", finals(s.onNotification(hexBytes("55aa1400070100001b71024af3"))).isEmpty())
        val r = finals(s.onNotification(hexBytes("55aa18000d010102000028aa0000013e000039"))).single()
        assertEquals(104.1, r.weightKg, 0.001)
    }

    @Test fun x55aaGuestProfileMatchesOfficialAppCapture() {
        val user = ScaleUser(male = true, birthYear = 1990, heightCm = 170.0)
        assertEquals("55aa96000e1907c6010106a400002288a9ff058c", X55aa.guestProfileCommand(user, 88.40, method = 1).hex())
    }

    @Test fun x55aaSetTimeMatchesCapture() {
        assertEquals("55aa9700090100006a8084dd0002ed", X55aa.setTimeCommand(0x6a8084dd, 7200).hex())
    }

    // ---- advertisements ---------------------------------------------------------

    @Test fun detectsProtocols() {
        assertEquals(Advertisement.Detected(ScaleProtocol.X55AA, extended = false),
            Advertisement.detect(null, null, mapOf(0x1A10 to hexBytes("00040003cfe6092102f40201"))))
        assertEquals(Advertisement.Detected(ScaleProtocol.X55AA, extended = true),
            Advertisement.detect(null, null, mapOf(0x1A10 to hexBytes("00040031cfe6092102f40201"))))
        assertEquals(Advertisement.Detected(ScaleProtocol.AABB),
            Advertisement.detect(null, null, mapOf(0xFFFF to hexBytes("aabbed6739c5aa0a6d3e236a948b1f0200a7214c0903ef3e"))))
        assertEquals(Advertisement.Detected(ScaleProtocol.QN), Advertisement.detect("QN-Scale", null, emptyMap()))
        // QN payload echoing the MAC little-endian at [5..10]
        assertEquals(Advertisement.Detected(ScaleProtocol.QN),
            Advertisement.detect(null, "FF:04:00:01:AA:13", mapOf(0xFFFF to hexBytes("095b01000013aa010004ff6008030001"))))
        assertNull(Advertisement.detect("Galaxy Buds", "11:22:33:44:55:66", mapOf(0xFFFF to hexBytes("095b01000013aa010004ff6008030001"))))
    }

    @Test fun parsesBroadcastWeight() {
        val settling = Advertisement.parseBroadcast(hexBytes("aabbed6739c5aa0a6d3e236a948b1f0200a7214c0903ef3e"))!!
        assertEquals(86.15, settling.weightKg, 0.001)
        assertFalse(settling.final)
        val done = Advertisement.parseBroadcast(hexBytes("aabbed6739c5aa0a6d3e236a948b1f23008e214c0903f33e"))!!
        assertEquals(85.9, done.weightKg, 0.001)
        assertTrue(done.final)
        assertNull(Advertisement.parseBroadcast(hexBytes("aabbed6739c5aa0a5b3e236a948b1f030000004c0903ec3e")))
    }

    // ---- records -------------------------------------------------------------------

    @Test fun recordsAndHistory() {
        val prov = Provenance("app.fittrack.source.scale", "0.1.0", device = "QN-Scale", deviceKind = "smart_scale")
        val recs = ScaleRecords.records(Reading(80.0, 500, 22.5), 1_000, prov, id = "scale-weight-1")
        assertEquals(listOf(Metric.BODY_WEIGHT, Metric.BODY_FAT, Metric.IMPEDANCE), recs.map { it.metric })
        assertEquals("scale-weight-1-fat", recs[1].id)
        val h = ScaleRecords.history(recs, prov.pluginId).single()
        assertEquals(22.5, h.bodyFatPct!!, 0.0)
        assertTrue(ScaleRecords.isDuplicate(listOf(h), 80.1, 30_000))
        assertFalse(ScaleRecords.isDuplicate(listOf(h), 80.1, 200_000))
        val profile = ProfileRecord(prov, 5, ProfileRecord.Sex.FEMALE, 1990, 165.0)
        assertEquals(ScaleUser(false, 1990, 165.0), ScaleRecords.user(listOf(profile)))
    }
}
