// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.xiaomi

import app.fittrack.watches.Phone
import app.fittrack.watches.xiaomi.FakeXiaomi.Companion.file
import app.fittrack.watches.xiaomi.FakeXiaomi.Companion.id
import app.fittrack.watches.xiaomi.FakeXiaomi.Companion.le16
import app.fittrack.watches.xiaomi.FakeXiaomi.Companion.le32
import java.io.ByteArrayOutputStream

/** Files as a Xiaomi watch keeps them, laid out as Gadgetbridge's parsers read them. */
object Samples {
    /** 1 January 2026, 00:00 UTC: the phone's time in the tests. */
    val T0 = Phone.T0 / 1000
    val DAY = T0 - 86_400
    val NIGHT = T0 - 30 * 3600
    val OLD_NIGHT = T0 - 54 * 3600
    val WORKOUT = T0 - 5 * 3600
    const val LAT = 4.6
    const val LON = -74.1

    private fun float(x: Float) = le32(java.lang.Float.floatToIntBits(x).toLong() and 0xFFFFFFFFL)

    /** Daily details, version 3: steps, distance, heart rate, blood oxygen and stress in each minute. */
    val MINUTES_ID = id(DAY, 0, 0, 0, 3)
    fun minutes(): ByteArray {
        val out = ByteArrayOutputStream()
        // Groups: steps (third part), -, -, distance, heart rate, -, -, blood oxygen, stress, -.
        out.write(byteArrayOf(0x90.toByte(), 0x0C, 0xC0.toByte(), 0x0C, 0xC0.toByte()))
        listOf(intArrayOf(30, 20, 72, 97, 25), intArrayOf(0, 0, 255, 0, 255), intArrayOf(100, 70, 95, 255, 40)).forEach { m ->
            out.write(le16(m[0])); out.write(le16(m[1])); out.write(byteArrayOf(m[2].toByte(), m[3].toByte(), m[4].toByte()))
        }
        return file(MINUTES_ID, out.toByteArray())
    }

    /** Daily summary, version 5: only the resting heart rate is valid. */
    val DAY_ID = id(DAY, 0, 0, 1, 5)
    fun day() = file(DAY_ID, byteArrayOf(0x10, 0, 0, 0) + le32(8000) + le16(300) + byteArrayOf(0, 55) + ByteArray(30))

    /** Sleep stages, version 2: light, deep, REM. */
    val STAGES_ID = id(NIGHT, 0, 3, 0, 2)
    fun stages(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(-1, -1, 10, 0, 0, 3, 0))
        out.write(le16(90)); out.write(le32(NIGHT)); out.write(le32(NIGHT + 5400))
        out.write(ByteArray(3)); out.write(le16(30)); out.write(le16(30)); out.write(le16(30)); out.write(le16(0))
        out.write(byteArrayOf(0))
        listOf(0L to 3, 1800L to 2, 3600L to 4).forEach { (t, s) -> out.write(le32(NIGHT + t)); out.write(s) }
        return file(STAGES_ID, out.toByteArray())
    }

    /** Sleep details, version 2: no series, then a packet of stages. */
    val SLEEP_ID = id(OLD_NIGHT, 0, 8, 0, 2)
    fun sleep(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x60, 0)) // header: times valid; not awake
        out.write(le32(OLD_NIGHT)); out.write(le32(OLD_NIGHT + 110 * 60))
        val stages = byteArrayOf(0x10, 30, 0x20, 60, 0x30, 20)
        out.write(byteArrayOf(0xFB.toByte(), 0xFA.toByte(), 0xFC.toByte(), 0xFF.toByte(), 17))
        out.write(le32(OLD_NIGHT) + le32(0)); out.write(byteArrayOf(1, 17, 0, stages.size.toByte())); out.write(stages)
        return file(SLEEP_ID, out.toByteArray())
    }

    /** A free workout (version 8) that the watch calls soccer, with its route (version 1) and details. */
    val SUMMARY_ID = id(WORKOUT, 1, 8, 1, 8)
    val ROUTE_ID = id(WORKOUT, 1, 8, 2, 1)
    val DETAILS_ID = id(WORKOUT, 1, 8, 0, 5)
    fun summary(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(ByteArray(6) { -1 })
        out.write(le32(WORKOUT)); out.write(le32(WORKOUT + 1800)); out.write(le32(1700)); out.write(le16(320))
        out.write(byteArrayOf(140.toByte(), 175.toByte(), 90.toByte()))
        out.write(ByteArray(6)); out.write(float(2.5f)); out.write(ByteArray(2)); out.write(le16(12)); out.write(ByteArray(20))
        out.write(le16(400)); out.write(ByteArray(4)); out.write(float(1.0f)); out.write(ByteArray(1))
        out.write(le16(600))
        out.write(ByteArray(11 + 16))
        return file(SUMMARY_ID, out.toByteArray())
    }

    fun route(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(1))
        for (i in 0 until 3) { out.write(le32(WORKOUT + 60L * i)); out.write(float((LON + i * 0.001).toFloat())); out.write(float(LAT.toFloat())) }
        return file(ROUTE_ID, out.toByteArray())
    }

    fun details() = file(DETAILS_ID, ByteArray(40) { it.toByte() })

    /** A watch with a day, two nights and a soccer match. */
    fun full(v2: Boolean = true, piece: Int = 300) = FakeXiaomi(v2 = v2, piece = piece).apply {
        today[MINUTES_ID.hex()] = minutes()
        today[DAY_ID.hex()] = day()
        past[STAGES_ID.hex()] = stages()
        past[SLEEP_ID.hex()] = sleep()
        past[SUMMARY_ID.hex()] = summary()
        past[ROUTE_ID.hex()] = route()
        past[DETAILS_ID.hex()] = details()
    }
}
