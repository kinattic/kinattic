package app.fittrack.scale

import java.util.UUID

/**
 * The `55 AA` protocol (LeFu hardware: ES-CS20M HVIN ESCS20MB1/B2, Elis 1, R-A012, R-A016,
 * ES-26BB-B). Readings arrive as notifications on 2A10 in vendor service 1A10, framed as
 * `55 AA cmd len(BE16) payload sum`. Layout per the MIT-licensed renpho-escs20m library.
 *
 * The basic flavor (advertised model 0x0003) streams on its own. The extended flavor
 * (0x0030/0x0031) only releases its final frame once a guest profile is on it, so we set
 * its clock and send one at connect.
 */
object X55aa {
    private fun uuid16(short: Int): UUID = UUID.fromString(String.format("%08x-0000-1000-8000-00805f9b34fb", short))

    val SERVICE: UUID = uuid16(0x1A10)
    val NOTIFY: UUID = uuid16(0x2A10)
    val COMMAND: UUID = uuid16(0x2A11)

    const val COMPANY_ID = 0x1A10
    val EXTENDED_MODELS = setOf(0x0030, 0x0031)

    const val CMD_MEASUREMENT = 0x14
    const val CMD_EXTENDED_MEASUREMENT = 0x18
    private const val CMD_DISPLAY_UNIT = 0x90
    private const val CMD_PROFILE = 0x96
    private const val CMD_SETTINGS = 0x97
    private const val GUEST_SLOT = 9
    private const val MAX_PAYLOAD = 64

    class Frame(val cmd: Int, val payload: ByteArray)

    fun frame(cmd: Int, payload: ByteArray): ByteArray {
        val body = bytesOf(0x55, 0xAA, cmd, payload.size shr 8, payload.size and 0xFF) + payload
        return body + sum8(body).toByte()
    }

    fun unitCommand(unit: WeightUnit): ByteArray = frame(CMD_DISPLAY_UNIT, bytesOf(if (unit == WeightUnit.LB) 2 else 1, 0, 0, 0))

    fun setTimeCommand(unixSeconds: Long, utcOffsetSeconds: Int): ByteArray {
        val p = ByteArray(9)
        p[0] = 1
        for (i in 0 until 6) p[1 + i] = (unixSeconds shr (8 * (5 - i))).toByte()
        p[7] = if (utcOffsetSeconds >= 0) 0 else 1
        p[8] = (kotlin.math.abs(utcOffsetSeconds) / 3600).coerceAtMost(14).toByte()
        return frame(CMD_SETTINGS, p)
    }

    /**
     * Guest profile (slot 9, never stored on the scale). Without a [user] we send a neutral
     * placeholder with the impedance pass switched off, which still yields the weight.
     */
    fun guestProfileCommand(user: ScaleUser?, lastWeightKg: Double, method: Int = 2): ByteArray {
        val u = user ?: ScaleUser(male = true, birthYear = 1985, heightCm = 170.0)
        val height = Math.round(u.heightCm * 10).toInt().coerceIn(1, 0xFFFF)
        val weight = Math.round(lastWeightKg * 100)
        val p = bytesOf(
            ((if (u.male) 1 else 2) shl 4) or GUEST_SLOT,
            u.birthYear shr 8, u.birthYear and 0xFF, 1, 1,
            height shr 8, height and 0xFF,
            (weight shr 24).toInt() and 0xFF, (weight shr 16).toInt() and 0xFF, (weight shr 8).toInt() and 0xFF, weight.toInt() and 0xFF,
            0xA8 or method, 0xFF, if (user == null) 0x06 else 0x05,
        )
        return frame(CMD_PROFILE, p)
    }

    /** Drops the 3-byte header the extended flavor puts on fragments of long frames. */
    fun stripFragmentHeader(n: ByteArray): ByteArray =
        if (n.size >= 3 && n.u8(0) in 0xAD..0xAF) n.copyOfRange(3, n.size) else n

    /** Pulls every complete, checksum-valid frame out of [buffer], keeping a partial tail. */
    fun drain(buffer: MutableList<Byte>): List<Frame> {
        val out = ArrayList<Frame>()
        while (true) {
            var start = -1
            for (i in 0 until buffer.size - 1) {
                if (buffer[i] == 0x55.toByte() && buffer[i + 1] == 0xAA.toByte()) { start = i; break }
            }
            if (start < 0) {
                if (buffer.size > 1) buffer.subList(0, buffer.size - 1).clear()
                return out
            }
            if (start > 0) buffer.subList(0, start).clear()
            if (buffer.size < 5) return out
            val len = ((buffer[3].toInt() and 0xFF) shl 8) or (buffer[4].toInt() and 0xFF)
            if (len > MAX_PAYLOAD) { buffer.subList(0, 2).clear(); continue }
            val total = 5 + len + 1
            if (buffer.size < total) return out
            val raw = buffer.subList(0, total).toByteArray()
            if (sum8(raw, 0, total - 1) != raw.u8(total - 1)) { buffer.subList(0, 2).clear(); continue }
            buffer.subList(0, total).clear()
            out += Frame(raw.u8(2), raw.copyOfRange(5, total - 1))
        }
    }
}

/** One connection to a `55 AA` scale. */
class X55aaSession(
    private val extended: Boolean,
    private val user: ScaleUser?,
    private val lastWeightKg: Double?,
    private val unit: WeightUnit = WeightUnit.KG,
    private val nowEpochS: () -> Long = { System.currentTimeMillis() / 1000 },
    private val utcOffsetS: () -> Int = { java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000 },
    private val year: () -> Int = { java.time.Year.now().value },
) {
    private val buffer = ArrayList<Byte>()
    private var finished = false

    /** Writes to send right after subscribing, in the order the official app uses. */
    fun onConnected(): List<ScaleEvent> = buildList {
        if (extended) {
            add(ScaleEvent.Write(X55aa.setTimeCommand(nowEpochS(), utcOffsetS())))
            add(ScaleEvent.Write(X55aa.guestProfileCommand(user, lastWeightKg ?: 70.0)))
        }
        add(ScaleEvent.Write(X55aa.unitCommand(unit)))
    }

    fun onNotification(raw: ByteArray): List<ScaleEvent> {
        (if (extended) X55aa.stripFragmentHeader(raw) else raw).forEach { buffer.add(it) }
        return X55aa.drain(buffer).flatMap { handle(it) }
    }

    private fun handle(f: X55aa.Frame): List<ScaleEvent> {
        val p = f.payload
        return when (f.cmd) {
            X55aa.CMD_MEASUREMENT -> {
                if (p.size < 7) return emptyList()
                val weight = (p.u32be(1) / 100.0).round2()
                val phase = p.u8(0) and 0x0F
                // The extended flavor's 0x14 frames are progress only; its final is 0x18.
                if (phase == 1 && !extended) final(weight, p.u16be(5)) else listOf(ScaleEvent.Live(weight))
            }
            X55aa.CMD_EXTENDED_MEASUREMENT -> {
                if (p.size < 13 || (p.u8(0) and 0x0F) != 1) return emptyList()
                final((p.u32be(3) / 100.0).round2(), p.u16be(7))
            }
            else -> emptyList()
        }
    }

    private fun final(weightKg: Double, impedance: Int): List<ScaleEvent> {
        if (finished || weightKg <= 0) return emptyList()
        finished = true
        val r = impedance.takeIf { it > 0 }
        return listOf(ScaleEvent.Final(Reading(weightKg, r, BodyFat.estimate(weightKg, r, user, year()))))
    }
}
