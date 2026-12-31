package app.fittrack.shared.ble

/*
 * Heart Rate, Cycling Power and Cycling Speed and Cadence decoders, written from
 * the Bluetooth SIG specifications. These cover the "other BLE measuring devices"
 * Bullwatt pairs alongside the trainer (it ships heart rate; power meters and
 * cadence sensors use the same pattern).
 */

/** Heart Rate Measurement (0x2A37). */
data class HeartRateMeasurement(
    val bpm: Int,
    /** null if the strap does not report skin contact. */
    val sensorContact: Boolean?,
    val energyExpendedKj: Int?,
    /** Beat-to-beat intervals in milliseconds. */
    val rrIntervalsMs: List<Double>,
) {
    companion object {
        fun decode(bytes: ByteArray): HeartRateMeasurement {
            val r = ByteReader(bytes)
            val flags = r.u8()
            val bpm = if (flags.bit(0)) r.u16() else r.u8()
            val contact = if (flags.bit(2)) flags.bit(1) else null
            val energy = if (flags.bit(3)) r.u16() else null
            val rr = mutableListOf<Double>()
            if (flags.bit(4)) while (r.remaining >= 2) rr += r.u16() * 1000.0 / 1024.0
            return HeartRateMeasurement(bpm, contact, energy, rr)
        }
    }
}

/** Cumulative crank revolutions with the time of the last crank event. */
data class CrankData(val revolutions: Int, val lastEventTime1024: Int)

/** Cumulative wheel revolutions with the time of the last wheel event. */
data class WheelData(val revolutions: Long, val lastEventTime: Int, val timeUnitsPerSecond: Int)

/** Cycling Power Measurement (0x2A63). */
data class CyclingPowerMeasurement(
    val powerW: Int,
    /** Percent contributed by the reference pedal, usually left. */
    val pedalBalancePercent: Double?,
    val wheel: WheelData?,
    val crank: CrankData?,
    val accumulatedEnergyKj: Int?,
) {
    companion object {
        fun decode(bytes: ByteArray): CyclingPowerMeasurement {
            val r = ByteReader(bytes)
            val flags = r.u16()
            val power = r.s16()
            val balance = if (flags.bit(0)) r.u8() / 2.0 else null
            if (flags.bit(2)) r.skip(2) // accumulated torque
            val wheel = if (flags.bit(4)) WheelData(r.u32(), r.u16(), 2048) else null
            val crank = if (flags.bit(5)) CrankData(r.u16(), r.u16()) else null
            if (flags.bit(6)) r.skip(4) // extreme force magnitudes
            if (flags.bit(7)) r.skip(4) // extreme torque magnitudes
            if (flags.bit(8)) r.skip(3) // extreme angles
            if (flags.bit(9)) r.skip(2) // top dead spot
            if (flags.bit(10)) r.skip(2) // bottom dead spot
            val energy = if (flags.bit(11)) r.u16() else null
            return CyclingPowerMeasurement(power, balance, wheel, crank, energy)
        }
    }
}

/** CSC Measurement (0x2A5B). */
data class CscMeasurement(val wheel: WheelData?, val crank: CrankData?) {
    companion object {
        fun decode(bytes: ByteArray): CscMeasurement {
            val r = ByteReader(bytes)
            val flags = r.u8()
            val wheel = if (flags.bit(0)) WheelData(r.u32(), r.u16(), 1024) else null
            val crank = if (flags.bit(1)) CrankData(r.u16(), r.u16()) else null
            return CscMeasurement(wheel, crank)
        }
    }
}

/**
 * Turns successive cumulative crank readings into cadence. Sensors resend the
 * same reading when no new revolution happened, so cadence is held until
 * [staleAfterMs] passes without a new crank event, then drops to zero.
 */
class CadenceCalculator(private val staleAfterMs: Long = 3000) {
    private var last: CrankData? = null
    private var lastChangeAtMs = 0L
    private var cadence = 0.0

    fun update(crank: CrankData, nowMs: Long): Double {
        val prev = last
        last = crank
        if (prev == null) { lastChangeAtMs = nowMs; return 0.0 }
        val revs = (crank.revolutions - prev.revolutions) and 0xFFFF
        val ticks = (crank.lastEventTime1024 - prev.lastEventTime1024) and 0xFFFF
        if (revs > 0 && ticks > 0) {
            val rpm = revs * 60.0 * 1024.0 / ticks
            // Ignore sensor glitches (e.g. after a long coast the time wraps).
            if (rpm in 0.0..250.0) cadence = rpm
            lastChangeAtMs = nowMs
        } else if (nowMs - lastChangeAtMs > staleAfterMs) {
            cadence = 0.0
        }
        return cadence
    }

    fun reset() { last = null; cadence = 0.0 }
}
