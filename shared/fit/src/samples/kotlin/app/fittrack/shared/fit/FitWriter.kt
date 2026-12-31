// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.shared.fit

import app.fittrack.shared.Crc16
import java.io.ByteArrayOutputStream

/** Puts values one after the other, least significant byte first. */
internal class ByteWriter {
    private val out = ByteArrayOutputStream()

    private fun put(v: Long, bytes: Int) = apply { repeat(bytes) { out.write((v shr (8 * it)).toInt()) } }
    fun u8(v: Int) = put(v.toLong(), 1)
    fun u16(v: Int) = put(v.toLong(), 2)
    fun u32(v: Long) = put(v, 4)
    fun bytes(b: ByteArray) = apply { out.write(b) }
    fun toBytes(): ByteArray = out.toByteArray()
}

/** Writes FIT files such as a watch would, for the tests. */
internal class FitWriter(type: Int, createdS: Long) {
    /** Bytes and FIT's number of each kind of value used here. */
    enum class Kind(val size: Int, val code: Int) { ENUM(1, 0x00), S8(1, 0x01), U8(1, 0x02), S16(2, 0x83), U16(2, 0x84), S32(4, 0x85), U32(4, 0x86), BYTE(1, 0x0D) }
    data class Value(val field: Int, val kind: Kind, val value: Long)

    private val body = ByteWriter()

    init { message(0, enum(0, type), u32(4, createdS - GARMIN_EPOCH_S)) }

    /** Always with its own definition, as local message 0. */
    fun message(number: Int, vararg values: Value) = apply {
        define(0, number, *values)
        body.u8(0)
        values.forEach { put(it, false) }
    }

    fun define(local: Int, number: Int, vararg values: Value, bigEndian: Boolean = false, developer: Int? = null) = apply {
        body.u8(0x40 or local or if (developer != null) 0x20 else 0).u8(0).u8(if (bigEndian) 1 else 0)
        if (bigEndian) body.u8(number shr 8).u8(number) else body.u16(number)
        body.u8(values.size)
        values.forEach { body.u8(it.field).u8(it.kind.size).u8(it.kind.code) }
        if (developer != null) body.u8(1).u8(0).u8(developer).u8(0)
    }

    fun data(header: Int, vararg values: Value, bigEndian: Boolean = false, extra: ByteArray = ByteArray(0)) = apply {
        body.u8(header)
        values.forEach { put(it, bigEndian) }
        body.bytes(extra)
    }

    private fun put(v: Value, big: Boolean) = repeat(v.kind.size) { i -> body.u8((v.value shr (8 * if (big) v.kind.size - 1 - i else i)).toInt()) }

    fun toBytes(): ByteArray {
        val data = body.toBytes()
        val head = ByteWriter().u8(14).u8(0x20).u16(2100).u32(data.size.toLong()).bytes(".FIT".toByteArray()).toBytes()
        val all = head + ByteWriter().u16(Crc16.arc(head)).toBytes() + data
        return all + ByteWriter().u16(Crc16.arc(all)).toBytes()
    }

    companion object {
        fun enum(f: Int, v: Int) = Value(f, Kind.ENUM, v.toLong())
        fun u8(f: Int, v: Int) = Value(f, Kind.U8, v.toLong())
        fun byte(f: Int, v: Int) = Value(f, Kind.BYTE, v.toLong())
        fun s8(f: Int, v: Int) = Value(f, Kind.S8, v.toLong())
        fun u16(f: Int, v: Int) = Value(f, Kind.U16, v.toLong())
        fun s16(f: Int, v: Int) = Value(f, Kind.S16, v.toLong())
        fun u32(f: Int, v: Long) = Value(f, Kind.U32, v)
        fun s32(f: Int, v: Long) = Value(f, Kind.S32, v)
        fun at(s: Long) = u32(253, s - GARMIN_EPOCH_S)
        fun time(f: Int, s: Long) = u32(f, s - GARMIN_EPOCH_S)
        fun degrees(f: Int, v: Double) = s32(f, Math.round(v * 2147483648.0 / 180))
    }
}

/** For tests outside of this module. */
internal const val GARMIN_EPOCH_S = 631_065_600L

/** Files of a made-up day. [T] is 08:00 on December 25, 2025, in UTC. */
internal object Samples {
    const val T = 1_766_649_600L
    const val MIDNIGHT = T - 8 * 3600

    /** Twenty minutes north at 3 m/s, a point every second, two of the minutes paused. */
    fun run(start: Long = T, seconds: Int = 1200): ByteArray = FitWriter(FileType.ACTIVITY, start).apply {
        for (i in 0..seconds) message(
            20, FitWriter.at(start + i), FitWriter.degrees(0, 4.6 + i * 3 / 111_195.0), FitWriter.degrees(1, -74.08),
            FitWriter.u32(78, Math.round((2600 + i / 40.0 + 500) * 5)), FitWriter.u32(73, 3000), FitWriter.u8(3, 120 + i % 40), FitWriter.u8(4, 85),
        )
        message(
            18, FitWriter.at(start + seconds), FitWriter.time(2, start), FitWriter.enum(5, 1), FitWriter.enum(6, 0), FitWriter.u32(7, seconds * 1000L), FitWriter.u32(8, (seconds - 120) * 1000L),
            FitWriter.u32(9, 360_000), FitWriter.u32(10, 1600), FitWriter.u16(11, 290), FitWriter.u16(196, 30), FitWriter.u8(16, 139), FitWriter.u8(17, 159), FitWriter.u16(22, 30), FitWriter.u16(20, 0xffff),
        )
        message(229, FitWriter.time(0, start + seconds), FitWriter.u16(2, 483))
    }.toBytes()

    fun ride(): ByteArray = FitWriter(FileType.ACTIVITY, T).apply {
        for (i in 0..600) message(20, FitWriter.at(T + i), FitWriter.u16(7, 200 + i % 11), FitWriter.u8(3, 130), FitWriter.s32(0, 0x7fffffff), FitWriter.s32(1, 0x7fffffff))
        message(
            18, FitWriter.at(T + 600), FitWriter.time(2, T), FitWriter.enum(5, 2), FitWriter.enum(6, 6), FitWriter.u32(7, 600_000), FitWriter.u32(8, 600_000),
            FitWriter.u16(11, 120), FitWriter.u16(20, 205), FitWriter.u16(21, 210), FitWriter.u8(18, 88),
        )
    }.toBytes()

    /** A whole day: beats every 50 minutes, two walks' worth of steps, a short run, a ride, and the first hour after midnight. */
    fun day(): ByteArray = FitWriter(FileType.MONITOR, MIDNIGHT).apply {
        val m = MIDNIGHT
        message(55, FitWriter.at(m + 3600), FitWriter.u8(27, 52))
        // Only the last 16 bits of the time, which run over once in 18 hours.
        for (i in 0 until 25) message(55, FitWriter.u16(26, ((m + 3720 + i * 3000 - GARMIN_EPOCH_S) and 0xffff).toInt()), FitWriter.u8(27, 55 + i))
        fun total(t: Long, kind: Int, count: Long, distanceM: Long) = message(55, FitWriter.at(t), FitWriter.enum(5, kind), FitWriter.u32(3, count), FitWriter.u32(2, distanceM * 100))
        total(m + 7 * 3600, 6, 500, 380)
        total(m + 8 * 3600, 6, 1500, 1140)
        total(m + 8 * 3600 + 600, 1, 900, 1000)
        total(m + 9 * 3600, 2, 4000, 9000)
        total(m + 86_400, 6, 6000, 4500)
        total(m + 86_400, 1, 900, 1000)
        total(m + 90_000, 6, 40, 30)
        message(211, FitWriter.at(m + 8 * 3600), FitWriter.u8(0, 50), FitWriter.u8(1, 48))
        message(269, FitWriter.at(m + 3600), FitWriter.u8(0, 96), FitWriter.u8(1, 3))
        message(297, FitWriter.at(m + 3600), FitWriter.s16(0, 1450))
        message(227, FitWriter.time(1, m + 3600), FitWriter.s16(0, 22), FitWriter.s8(3, 64))
        message(227, FitWriter.time(1, m + 3780), FitWriter.s16(0, -1), FitWriter.s8(3, 60))
    }.toBytes()

    /** Asleep at 23:00: an hour light, half an hour deep, ten minutes awake, twenty in REM; and a nap. */
    fun night(): ByteArray = FitWriter(FileType.SLEEP, T).apply {
        val s = MIDNIGHT - 3600
        message(21, FitWriter.at(s), FitWriter.enum(0, 74), FitWriter.enum(1, 0))
        for ((at, stage) in listOf(1800 to 2, 3600 to 2, 5400 to 3, 6000 to 1, 7200 to 4)) message(275, FitWriter.at(s + at), FitWriter.enum(0, stage))
        message(21, FitWriter.at(s + 7200), FitWriter.enum(0, 74), FitWriter.enum(1, 1))
        message(412, FitWriter.time(0, T + 6 * 3600), FitWriter.time(2, T + 6 * 3600 + 1500), FitWriter.enum(5, 0), FitWriter.enum(6, 1))
        message(412, FitWriter.time(0, T + 9 * 3600), FitWriter.time(2, T + 9 * 3600 + 1500), FitWriter.enum(5, 1))
    }.toBytes()

    fun hrv(): ByteArray = FitWriter(FileType.HRV, T).message(370, FitWriter.at(T), FitWriter.u16(0, 45 * 128), FitWriter.u16(1, 52 * 128 + 64)).toBytes()
}
