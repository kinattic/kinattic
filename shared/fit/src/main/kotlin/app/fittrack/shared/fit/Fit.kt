// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.shared.fit

/** A file that is no FIT file, or a damaged one. */
class FitException(message: String) : Exception(message)

/** FIT counts seconds from the last day of 1989. */
internal const val GARMIN_EPOCH = 631_065_600L

private class ByteReader(private val data: ByteArray, var at: Int = 0, var bigEndian: Boolean = false) {
    val left: Int get() = data.size - at

    fun number(bytes: Int): Long {
        if (left < bytes) throw FitException("FIT file is cut off")
        var v = 0L
        for (i in 0 until bytes) v = v or ((data[at + i].toLong() and 0xff) shl (8 * if (bigEndian) bytes - 1 - i else i))
        at += bytes
        return v
    }

    fun u8() = number(1).toInt()
    fun u16() = number(2).toInt()
    fun u32() = number(4)

    fun skip(n: Int) { if (left < n) throw FitException("FIT file is cut off"); at += n }
}

/** One message of a FIT file: numbers by field, without those the watch marked as not measured. */
internal class FitMessage(val number: Int, private val fields: Map<Int, Any>, private val time: Long?) {
    /** The first value of a field as it is stored; [scaled] is what it means. */
    fun whole(field: Int): Long? = when (val v = fields[field]) { is Long -> v; is Double -> v.toLong(); else -> null }
    fun int(field: Int): Int? = whole(field)?.toInt()
    fun scaled(field: Int, scale: Double, offset: Double = 0.0): Double? =
        when (val v = fields[field]) { is Long -> v / scale - offset; is Double -> v / scale - offset; else -> null }

    /** When it was measured, in seconds since 1970. */
    val timeS: Long? get() = time?.plus(GARMIN_EPOCH)
    fun time(field: Int): Long? = whole(field)?.plus(GARMIN_EPOCH)
}

/** Reads FIT, the format of Garmin's files. */
internal object Fit {
    const val TIMESTAMP = 253

    /** The messages with these numbers, in the order of the file. One file can hold several after each other. */
    fun parse(data: ByteArray, wanted: Set<Int>): List<FitMessage> {
        val out = ArrayList<FitMessage>()
        var from = 0
        do from = part(data, from, wanted, out) while (data.size - from >= 14 && isFit(data, from))
        return out
    }

    fun isFit(data: ByteArray, from: Int = 0) = data.size - from >= 12 && String(data, from + 8, 4, Charsets.ISO_8859_1) == ".FIT"

    private class Field(val number: Int, val size: Int, val base: Int)
    private class Definition(val number: Int, val bigEndian: Boolean, val fields: List<Field>, val extra: Int)

    private fun part(data: ByteArray, from: Int, wanted: Set<Int>, out: MutableList<FitMessage>): Int {
        if (!isFit(data, from)) throw FitException("not a FIT file")
        val head = data[from].toInt() and 0xff
        val end = from + head + ByteReader(data, from + 4).u32()
        if (head < 12 || end + 2 > data.size) throw FitException("FIT file is cut off")
        if (ByteReader(data, end.toInt()).u16() != app.fittrack.shared.Crc16.arc(data, from, end.toInt())) throw FitException("FIT file is damaged")
        val r = ByteReader(data, from + head)
        val definitions = HashMap<Int, Definition>()
        var clock: Long? = null
        while (r.at < end) {
            val h = r.u8()
            if (h and 0x80 != 0) {
                // Only the last five bits of the time.
                val now = clock ?: throw FitException("FIT file without a first time")
                val time = now + ((h and 0x1f) - (now and 0x1f) and 0x1f)
                clock = time
                message(r, definitions[(h shr 5) and 3], time, wanted, out)
            } else if (h and 0x40 != 0) definitions[h and 0x0f] = definition(r, h and 0x20 != 0)
            else message(r, definitions[h and 0x0f], null, wanted, out)?.let { clock = it }
        }
        return end.toInt() + 2
    }

    private fun definition(r: ByteReader, developer: Boolean): Definition {
        r.u8()
        val big = r.u8() == 1
        r.bigEndian = big
        val number = r.u16()
        r.bigEndian = false
        val fields = List(r.u8()) { Field(r.u8(), r.u8(), r.u8()) }
        // Fields that apps from the store add; their size is all that matters here.
        val extra = if (developer) (0 until r.u8()).sumOf { r.u8(); val size = r.u8(); r.u8(); size } else 0
        return Definition(number, big, fields, extra)
    }

    /** Answers the time in the message, if it has one. */
    private fun message(r: ByteReader, d: Definition?, given: Long?, wanted: Set<Int>, out: MutableList<FitMessage>): Long? {
        if (d == null) throw FitException("FIT file with an unknown message")
        val keep = d.number in wanted
        val values = HashMap<Int, Any>()
        for (f in d.fields) {
            val at = r.at
            if (keep || f.number == TIMESTAMP) value(r, f, d.bigEndian)?.let { values[f.number] = it }
            r.at = at
            r.skip(f.size)
        }
        r.skip(d.extra)
        val time = values[TIMESTAMP] as? Long
        if (keep) out += FitMessage(d.number, values, time ?: given)
        return time
    }

    private fun value(r: ByteReader, f: Field, big: Boolean): Any? {
        val type = f.base and 0x1f
        val size = SIZES.getOrNull(type) ?: return null
        if (f.size < size) return null
        r.bigEndian = big
        val raw = try { r.number(size) } finally { r.bigEndian = false }
        val all = if (size == 8) -1L else (1L shl (8 * size)) - 1
        return when (type) {
            1, 3, 5, 14 -> { val shift = 64 - 8 * size; if (raw == all ushr 1) null else (raw shl shift) shr shift }
            10, 11, 12, 16 -> raw.takeIf { it != 0L }
            8 -> Float.fromBits(raw.toInt()).toDouble().takeIf { it.isFinite() && raw != all }
            9 -> Double.fromBits(raw).takeIf { it.isFinite() && raw != all }
            else -> raw.takeIf { it != all }
        }
    }

    /** Bytes of each base type, by its number. Texts (7) are not read. */
    private val SIZES = listOf(1, 1, 1, 2, 2, 4, 4, null, 4, 8, 1, 2, 4, 1, 8, 8, 8)
}
