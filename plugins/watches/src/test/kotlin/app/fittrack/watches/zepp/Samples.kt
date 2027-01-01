// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.zepp

import app.fittrack.watches.Phone
import app.fittrack.watches.zepp.FakeZepp.Companion.le16
import app.fittrack.watches.zepp.FakeZepp.Companion.le32
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What a pretend watch has saved, in the formats Gadgetbridge reads. */
object Samples {
    /** 1 January 2026, 00:00 UTC: the phone's time in the tests. */
    val T0 = Phone.T0 / 1000
    val ACTIVITY_START = T0 - 3600
    val WORKOUT_START = T0 - 7200
    const val LAT = 48.1
    const val LON = 11.5

    /** A watch with a night's end, a walk, stress, blood oxygen, a resting heart rate and a soccer match. */
    fun full() = FakeZepp().apply {
        stored[0x01] = mutableListOf(ACTIVITY_START to activity())
        stored[0x13] = mutableListOf(ACTIVITY_START to byteArrayOf(20, 35, -1, 101.toByte(), 50))
        stored[0x25] = mutableListOf(ACTIVITY_START to byteArrayOf(2) + le32(ACTIVITY_START + 125) + byteArrayOf((97 + 128).toByte()) + ByteArray(60))
        stored[0x3A] = mutableListOf(ACTIVITY_START to le32(T0 - 6 * 3600) + byteArrayOf(4, 52))
        stored[0x05] = mutableListOf(WORKOUT_START to summary())
        stored[0x06] = mutableListOf(WORKOUT_START to details())
    }

    /**
     * 30 minutes of eight bytes: kind, intensity, steps, heart rate, ?, sleep, deep sleep, REM sleep. Light sleep, deep
     * sleep and REM sleep, then a walk with a minute without heart rate, and a minute off the wrist.
     */
    fun activity(): ByteArray {
        val out = ByteArrayOutputStream()
        for (m in 0 until 30) {
            val row = when {
                m < 5 -> intArrayOf(120, 0, 0, 52, 0, 30, 10, 0)
                m < 9 -> intArrayOf(120, 0, 0, 50, 0, 30, 60, 0)
                m < 11 -> intArrayOf(120, 0, 0, 58, 0, 30, 10, 70)
                m == 20 -> intArrayOf(1, 40, 80, 255, 0, 0, 0, 0)
                m == 25 -> intArrayOf(115, 0, 0, 0, 0, 0, 0, 0)
                else -> intArrayOf(1, 40, 80, 90, 0, 0, 0, 0)
            }
            row.forEach { out.write(it) }
        }
        return out.toByteArray()
    }

    private fun varint(v: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var x = v
        while (true) { val b = (x and 127).toInt(); x = x ushr 7; if (x == 0L) { out.write(b); break }; out.write(b or 128) }
        return out.toByteArray()
    }
    private fun number(field: Int, v: Long) = varint((field shl 3).toLong()) + varint(v)
    private fun float(field: Int, v: Float) = varint((field shl 3 or 5).toLong()) + ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(v).array()
    private fun message(field: Int, vararg parts: ByteArray) = parts.fold(ByteArray(0)) { a, b -> a + b }.let { varint((field shl 3 or 2).toLong()) + varint(it.size.toLong()) + it }

    /** A soccer match of 30 minutes, 28 of them played, as Zepp OS sums it up: a version, then protocol buffers. */
    fun summary(): ByteArray = byteArrayOf(0, 0x80.toByte()) +
        message(1, "1.0".toByteArray()) +
        message(2, number(1, WORKOUT_START), number(6, -144_300_000L)) +
        message(3, number(1, 0xBF)) +
        message(4, float(1, 2500f)) +
        message(7, number(1, 1800), number(2, 1680)) +
        message(11, float(1, 2f), float(2, 3f), number(4, 2500)) +
        message(13, number(5, 1200)) +
        message(16, number(1, 600)) +
        message(19, number(1, 150), number(2, 182), number(3, 80))

    private fun entry(type: Int, vararg values: ByteArray) = values.fold(ByteArray(0)) { a, b -> a + b }.let { byteArrayOf(type.toByte(), it.size.toByte()) + it }
    private fun int64(v: Long) = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array()
    private fun short(v: Int) = le16(v)

    /** Its details: a time, a position, its altitude, heart rate, two steps of GPS, an entry of an unknown type, the end. */
    fun details(): ByteArray =
        entry(1, ByteArray(4), int64(WORKOUT_START * 1000)) +
        entry(2, ByteArray(6), le32((LON * 3_000_000).toLong()), le32((LAT * 3_000_000).toLong()), ByteArray(6)) +
        entry(7, short(0), le32(52_000)) +
        entry(8, short(1000), byteArrayOf(140.toByte())) +
        entry(3, short(2000), short(30), short(30), short(2)) +
        entry(0x63, byteArrayOf(1, 2)) +
        entry(8, short(3000), byteArrayOf(150.toByte())) +
        entry(5, short(3000), short(120), short(100), short(300)) +
        entry(3, short(4000), short(30), short(-30), short(2)) +
        entry(4, short(5000), short(6))

    /** A trainer workout as the phone shows it. */
    val workout = app.fittrack.pluginkit.WorkoutShown(
        "app.fittrack.smarttrainer", "Trainer ride", false, 754,
        listOf(app.fittrack.pluginkit.WorkoutShown.Value("Power", "212", "W", "210"), app.fittrack.pluginkit.WorkoutShown.Value("Heart rate", "141", "bpm")),
        app.fittrack.pluginkit.WorkoutShown.Step("Threshold: 210 W", 95, 0.4, "Next: 120 W"),
        listOf("pause" to "Pause", "next_step" to "Next interval"),
    )
}
