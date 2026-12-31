package app.fittrack.smarttrainer.ble

import app.fittrack.shared.ble.ByteReader
import app.fittrack.shared.ble.bit

/*
 * Fitness Machine Service (FTMS) v1.0 encoders and decoders, written from the
 * Bluetooth SIG specification. Covers what Bullwatt uses (Indoor Bike Data,
 * ERG target power, start/stop) plus resistance and simulation modes.
 */

/** Indoor Bike Data (0x2AD2). Absent fields are null. */
data class IndoorBikeData(
    val speedKmh: Double? = null,
    val avgSpeedKmh: Double? = null,
    val cadenceRpm: Double? = null,
    val avgCadenceRpm: Double? = null,
    val totalDistanceM: Int? = null,
    val resistanceLevel: Int? = null,
    val powerW: Int? = null,
    val avgPowerW: Int? = null,
    val totalEnergyKcal: Int? = null,
    val energyPerHourKcal: Int? = null,
    val energyPerMinuteKcal: Int? = null,
    val heartRateBpm: Int? = null,
    val metabolicEquivalent: Double? = null,
    val elapsedTimeS: Int? = null,
    val remainingTimeS: Int? = null,
) {
    companion object {
        fun decode(bytes: ByteArray): IndoorBikeData {
            val r = ByteReader(bytes)
            val flags = r.u16()
            // Bit 0 is "More Data": when it is 0, Instantaneous Speed IS present.
            val speed = if (!flags.bit(0)) r.u16() / 100.0 else null
            val avgSpeed = if (flags.bit(1)) r.u16() / 100.0 else null
            val cadence = if (flags.bit(2)) r.u16() / 2.0 else null
            val avgCadence = if (flags.bit(3)) r.u16() / 2.0 else null
            val distance = if (flags.bit(4)) r.u24() else null
            val resistance = if (flags.bit(5)) r.s16() else null
            val power = if (flags.bit(6)) r.s16() else null
            val avgPower = if (flags.bit(7)) r.s16() else null
            var energy: Int? = null; var perHour: Int? = null; var perMin: Int? = null
            if (flags.bit(8)) {
                energy = r.u16().takeIf { it != 0xFFFF }
                perHour = r.u16().takeIf { it != 0xFFFF }
                perMin = r.u8().takeIf { it != 0xFF }
            }
            val hr = if (flags.bit(9)) r.u8() else null
            val met = if (flags.bit(10)) r.u8() / 10.0 else null
            val elapsed = if (flags.bit(11)) r.u16() else null
            val remaining = if (flags.bit(12)) r.u16() else null
            return IndoorBikeData(
                speed, avgSpeed, cadence, avgCadence, distance, resistance, power, avgPower,
                energy, perHour, perMin, hr, met, elapsed, remaining,
            )
        }
    }
}

/** Fitness Machine Feature (0x2ACC): what the trainer measures and what targets it accepts. */
data class FtmsFeatures(val machine: Long, val targets: Long) {
    val supportsCadence get() = machine.bit(1)
    val supportsPowerMeasurement get() = machine.bit(14)
    val supportsHeartRate get() = machine.bit(10)

    val supportsTargetResistance get() = targets.bit(2)
    val supportsTargetPower get() = targets.bit(3)
    val supportsSimulation get() = targets.bit(13)

    companion object {
        fun decode(bytes: ByteArray): FtmsFeatures {
            val r = ByteReader(bytes)
            return FtmsFeatures(r.u32(), r.u32())
        }
    }
}

/** Supported Power Range (0x2AD8). */
data class PowerRange(val minW: Int, val maxW: Int, val stepW: Int) {
    fun clamp(watts: Int): Int {
        if (maxW <= minW || maxW <= 0) return watts // Some trainers leave the range empty.
        val clamped = watts.coerceIn(minW, maxW)
        if (stepW <= 1) return clamped
        return (minW + ((clamped - minW) / stepW) * stepW)
    }

    companion object {
        fun decode(bytes: ByteArray): PowerRange {
            val r = ByteReader(bytes)
            return PowerRange(r.s16(), r.s16(), r.u16().coerceAtLeast(1))
        }
    }
}

/** Requests written to the Fitness Machine Control Point (0x2AD9). */
sealed class FtmsCommand(val opCode: Int) {
    abstract fun encode(): ByteArray

    data object RequestControl : FtmsCommand(0x00) { override fun encode() = byteArrayOf(0x00) }
    data object Reset : FtmsCommand(0x01) { override fun encode() = byteArrayOf(0x01) }
    data object StartOrResume : FtmsCommand(0x07) { override fun encode() = byteArrayOf(0x07) }
    data object Stop : FtmsCommand(0x08) { override fun encode() = byteArrayOf(0x08, 0x01) }
    data object Pause : FtmsCommand(0x08) { override fun encode() = byteArrayOf(0x08, 0x02) }

    /** ERG mode: hold [watts] regardless of cadence. */
    data class SetTargetPower(val watts: Int) : FtmsCommand(0x05) {
        override fun encode() = byteArrayOf(0x05) + le16(watts)
    }

    /** Resistance level, unitless, resolution 0.1. Sent as UINT8 per FTMS v1.0. */
    data class SetTargetResistance(val level: Double) : FtmsCommand(0x04) {
        override fun encode() = byteArrayOf(0x04, (level * 10).toInt().coerceIn(0, 255).toByte())
    }

    /** SIM mode: the trainer computes resistance from virtual road conditions. */
    data class SetSimulation(
        val gradePercent: Double,
        val windSpeedMps: Double = 0.0,
        val rollingResistance: Double = 0.004,
        val windResistanceKgPerM: Double = 0.51,
    ) : FtmsCommand(0x11) {
        override fun encode() = byteArrayOf(0x11) +
            le16((windSpeedMps * 1000).toInt()) +
            le16((gradePercent * 100).toInt()) +
            byteArrayOf((rollingResistance * 10000).toInt().coerceIn(0, 255).toByte()) +
            byteArrayOf((windResistanceKgPerM * 100).toInt().coerceIn(0, 255).toByte())
    }

    companion object {
        internal fun le16(v: Int) = byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte())
    }
}

/** Indication sent back by the trainer after each control point write. */
data class FtmsResponse(val requestOpCode: Int, val result: Result) {
    enum class Result(val code: Int) {
        SUCCESS(1), NOT_SUPPORTED(2), INVALID_PARAMETER(3), FAILED(4), CONTROL_NOT_PERMITTED(5), UNKNOWN(-1);
        companion object { fun of(code: Int) = entries.firstOrNull { it.code == code } ?: UNKNOWN }
    }

    companion object {
        const val RESPONSE_CODE = 0x80

        /** Returns null for packets that are not control point responses. */
        fun decode(bytes: ByteArray): FtmsResponse? {
            if (bytes.size < 3 || (bytes[0].toInt() and 0xFF) != RESPONSE_CODE) return null
            return FtmsResponse(bytes[1].toInt() and 0xFF, Result.of(bytes[2].toInt() and 0xFF))
        }
    }
}

/** Fitness Machine Status (0x2ADA), only the events the plugin reacts to. */
sealed class FtmsStatus {
    data object Reset : FtmsStatus()
    data object StoppedOrPaused : FtmsStatus()
    data object Started : FtmsStatus()
    data class TargetPowerChanged(val watts: Int) : FtmsStatus()
    data object ControlLost : FtmsStatus()
    data class Other(val opCode: Int) : FtmsStatus()

    companion object {
        fun decode(bytes: ByteArray): FtmsStatus? {
            if (bytes.isEmpty()) return null
            val r = ByteReader(bytes)
            return when (val op = r.u8()) {
                0x01 -> Reset
                0x02 -> StoppedOrPaused
                0x04 -> Started
                0x08 -> if (r.remaining >= 2) TargetPowerChanged(r.s16()) else Other(op)
                0xFF -> ControlLost
                else -> Other(op)
            }
        }
    }
}
