package app.fittrack.scale

import java.util.UUID

/**
 * QN-series protocol (Renpho ES-CS20M HVIN ESCS20MA2 / ESCS20MN, ES-26M, ES-30M, ES-32MD,
 * R-MSB01, and some non-Renpho "QN-Scale" units).
 *
 * Frame layout and handshake follow the MIT-licensed renpho-escs20m library
 * (github.com/ronnnnnnnnnnnnn/renpho-escs20m), which documents them from captures.
 * Every frame is `opcode, length, vendor byte, ..., checksum` where the checksum is the
 * low byte of the sum of the preceding bytes. The scale drives the conversation: it asks
 * for the display unit (0x12), for the clock (0x14) and, on the "extended" flavor, for a
 * user profile (0x21 05); we answer each request once.
 */
object Qn {
    private fun uuid16(short: Int): UUID = UUID.fromString(String.format("%08x-0000-1000-8000-00805f9b34fb", short))

    val SERVICE_FFF0: UUID = uuid16(0xFFF0)
    val NOTIFY_FFF1: UUID = uuid16(0xFFF1)
    val COMMAND_FFF2: UUID = uuid16(0xFFF2)

    val SERVICE_FFE0: UUID = uuid16(0xFFE0)
    val NOTIFY_FFE1: UUID = uuid16(0xFFE1)
    val INDICATE_FFE2: UUID = uuid16(0xFFE2)
    val COMMAND_FFE3: UUID = uuid16(0xFFE3)
    val COMMAND_FFE4: UUID = uuid16(0xFFE4)

    /** The scale's clock counts from this Unix time. */
    const val EPOCH_OFFSET_S = 946_656_000L

    const val OP_MEASUREMENT = 0x10
    const val OP_UNIT_REQUEST = 0x12
    const val OP_INIT_REQUEST = 0x14
    const val OP_PRE_MEASUREMENT = 0x21
    const val OP_PROFILE_ACK = 0xA1

    /** Renpho's own units put 0xFF at offset 2; other QN vendors use their own byte, which we echo. */
    const val RENPHO_VENDOR = 0xFF

    // Extended frame (10 0e): status at [4]
    const val STATUS_UNSTABLE = 0
    const val STATUS_STABLE = 1
    const val STATUS_FINAL = 2

    // Basic frame (10 0b): status at [5]
    const val BASIC_SETTLING = 0x00
    const val BASIC_BIA_RUNNING = 0x11
    const val BASIC_FINAL = 0x01

    /** Opcodes that go to FFE4 rather than FFE3 on FFE0 scales. */
    val ALT_OPCODES = setOf(0x20, 0x22)

    private fun withChecksum(vararg body: Int): ByteArray {
        val b = bytesOf(*body)
        return b + sum8(b).toByte()
    }

    fun unitCommand(unit: WeightUnit, vendor: Int = RENPHO_VENDOR): ByteArray =
        withChecksum(0x13, 0x09, vendor, if (unit == WeightUnit.LB) 0x02 else 0x01, 0x10, 0, 0, 0)

    fun initCommand(nowEpochS: Long, vendor: Int = RENPHO_VENDOR): ByteArray {
        val ts = nowEpochS - EPOCH_OFFSET_S
        return withChecksum(
            0x20, 0x08, vendor,
            (ts and 0xFF).toInt(), ((ts shr 8) and 0xFF).toInt(), ((ts shr 16) and 0xFF).toInt(), ((ts shr 24) and 0xFF).toInt(),
        )
    }

    fun endCommand(vendor: Int = RENPHO_VENDOR): ByteArray = withChecksum(0x1F, 0x05, vendor, 0x10)

    /**
     * Guest-mode profile (user id 0xFE): the scale computes body fat for it without storing a
     * user, so it coexists with the official Renpho app. [user] null sends algorithm 0, which
     * still lets the weigh-in run but skips body fat.
     */
    fun profileCommand(user: ScaleUser?, year: Int): ByteArray {
        val heightMm = user?.let { Math.round(it.heightCm * 10).toInt().coerceIn(0, 0xFFFF) } ?: 0
        return withChecksum(
            0xA0, 0x0D, 0x02, 0xFE, 0xFF, 0xEE,
            if (user == null || user.male) 0 else 1,
            user?.ageAt(year) ?: 0,
            heightMm shr 8, heightMm and 0xFF,
            if (user == null) 0x00 else BodyFat.ALGORITHM,
            0x02,
        )
    }

    data class ExtendedFrame(val status: Int, val weightKg: Double, val impedance: Int?, val bodyFatPct: Double?)

    /** `10 0e ff <user> <status> <weight BE 0.01 kg> <r1> <r2> <body fat BE 0.1 %> <sum>` (R-MSB01 adds one byte). */
    fun parseExtended(f: ByteArray): ExtendedFrame {
        val status = f.u8(4)
        val weight = f.u16be(5) / 100.0
        if (status != STATUS_FINAL || f.size < 13) return ExtendedFrame(status, weight, null, null)
        val r1 = f.u16be(7)
        val bf = f.u16be(11)
        return ExtendedFrame(status, weight, r1.takeIf { it > 0 }, if (bf > 0) bf / 10.0 else null)
    }

    data class BasicFrame(val status: Int, val weightKg: Double, val impedance: Int?)

    /** `10 0b <vendor> <weight BE 0.01 kg> <status> <r1> <r2> <sum>`. */
    fun parseBasic(f: ByteArray): BasicFrame =
        BasicFrame(f.u8(5), f.u16be(3) / 100.0, f.u16be(6).takeIf { it > 0 })
}

/**
 * One connection to a QN scale. Feed it every notification; it answers the scale's requests
 * and reports live and final weights. Pure, so it's unit tested against captured frames.
 */
class QnSession(
    private val user: ScaleUser?,
    private val unit: WeightUnit = WeightUnit.KG,
    private val nowEpochS: () -> Long = { System.currentTimeMillis() / 1000 },
    private val year: () -> Int = { java.time.Year.now().value },
) {
    private var vendor = Qn.RENPHO_VENDOR
    private var unitSent = false
    private var initSent = false
    private var profileSent = false
    private var finished = false

    fun onNotification(frame: ByteArray): List<ScaleEvent> {
        if (frame.size < 3) return emptyList()
        val op = frame.u8(0)
        val len = frame.u8(1)
        if (op in setOf(Qn.OP_MEASUREMENT, Qn.OP_UNIT_REQUEST, Qn.OP_INIT_REQUEST, Qn.OP_PRE_MEASUREMENT, 0x23)) {
            vendor = frame.u8(2)
        }
        return when {
            op == Qn.OP_UNIT_REQUEST -> if (unitSent) emptyList() else {
                unitSent = true
                listOf(write(Qn.unitCommand(unit, vendor)))
            }
            op == Qn.OP_INIT_REQUEST -> if (initSent) emptyList() else {
                initSent = true
                listOf(write(Qn.initCommand(nowEpochS(), vendor)))
            }
            // Only Renpho's extended flavor (21 05+, vendor 0xFF) wants a profile before it measures.
            op == Qn.OP_PRE_MEASUREMENT && len >= 5 && vendor == Qn.RENPHO_VENDOR -> if (profileSent) emptyList() else {
                profileSent = true
                listOf(write(Qn.profileCommand(user, year())))
            }
            op == Qn.OP_MEASUREMENT && (len == 0x0E || len == 0x0F) && frame.size >= 14 -> extended(frame)
            op == Qn.OP_MEASUREMENT && len == 0x0B && frame.size >= 10 -> basic(frame)
            else -> emptyList()
        }
    }

    private fun write(bytes: ByteArray) = ScaleEvent.Write(bytes, alt = bytes.u8(0) in Qn.ALT_OPCODES)

    private fun extended(frame: ByteArray): List<ScaleEvent> {
        val f = Qn.parseExtended(frame)
        if (f.status != Qn.STATUS_FINAL) return listOf(ScaleEvent.Live(f.weightKg.round2()))
        if (finished) return emptyList()
        finished = true
        val bodyFat = f.bodyFatPct ?: BodyFat.estimate(f.weightKg, f.impedance, user, year())
        return listOf(
            write(Qn.endCommand(vendor)),
            ScaleEvent.Final(Reading(f.weightKg.round2(), f.impedance, bodyFat)),
        )
    }

    private fun basic(frame: ByteArray): List<ScaleEvent> {
        val f = Qn.parseBasic(frame)
        if (f.status != Qn.BASIC_FINAL) return listOf(ScaleEvent.Live(f.weightKg.round2()))
        if (finished) return emptyList()
        finished = true
        return listOf(
            write(Qn.endCommand(vendor)),
            ScaleEvent.Final(Reading(f.weightKg.round2(), f.impedance, BodyFat.estimate(f.weightKg, f.impedance, user, year()))),
        )
    }
}
