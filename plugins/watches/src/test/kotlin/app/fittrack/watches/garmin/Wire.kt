// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.garmin

import java.io.ByteArrayOutputStream

/** Something the watch did, or did not do. [refused]: asking again without the person's help is no use. */
class WatchException(message: String, val refused: Boolean = false) : Exception(message)


/** Puts values one after the other, least significant byte first as the watch wants them. */
internal class ByteWriter {
    private val out = ByteArrayOutputStream()

    private fun put(v: Long, bytes: Int) = apply { repeat(bytes) { out.write((v shr (8 * it)).toInt()) } }
    fun u8(v: Int) = put(v.toLong(), 1)
    fun u16(v: Int) = put(v.toLong(), 2)
    fun u32(v: Long) = put(v, 4)
    fun u64(v: Long) = put(v, 8)
    fun bytes(b: ByteArray) = apply { out.write(b) }

    /** A text with its length before it; what doesn't fit is cut off. */
    fun text(s: String): ByteWriter {
        val b = s.toByteArray()
        return bytes(byteArrayOf(minOf(b.size, 255).toByte())).bytes(b.copyOf(minOf(b.size, 255)))
    }

    fun toBytes(): ByteArray = out.toByteArray()
}

internal class ByteReader(private val data: ByteArray, var at: Int = 0, var bigEndian: Boolean = false) {
    val left: Int get() = data.size - at

    fun number(bytes: Int): Long {
        if (left < bytes) throw WatchException("message too short")
        var v = 0L
        for (i in 0 until bytes) v = v or ((data[at + i].toLong() and 0xff) shl (8 * if (bigEndian) bytes - 1 - i else i))
        at += bytes
        return v
    }

    fun u8() = number(1).toInt()
    fun u16() = number(2).toInt()
    fun u32() = number(4)
    fun u64() = number(8)

    fun bytes(n: Int): ByteArray {
        if (n < 0 || left < n) throw WatchException("message too short")
        return data.copyOfRange(at, at + n).also { at += n }
    }

    fun text(): String = String(bytes(u8()))
}

/** The checksum of messages and of FIT files. */
internal object Crc {
    private val TABLE = intArrayOf(
        0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401,
        0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400,
    )

    fun of(data: ByteArray, from: Int = 0, to: Int = data.size, start: Int = 0): Int {
        var crc = start
        for (i in from until to) {
            val b = data[i].toInt() and 0xff
            crc = ((crc shr 4) and 0x0FFF) xor TABLE[crc and 0xF] xor TABLE[b and 0xF]
            crc = ((crc shr 4) and 0x0FFF) xor TABLE[crc and 0xF] xor TABLE[b shr 4]
        }
        return crc
    }
}

/** Messages without a zero inside, so that a zero can mark where each begins and ends (COBS). */
internal object Cobs {
    fun encode(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size + 8)
        out.write(0)
        var from = 0
        while (true) {
            var to = from
            while (to < data.size && data[to] != 0.toByte() && to - from < 254) to++
            out.write(to - from + 1)
            out.write(data, from, to - from)
            if (to == data.size && to - from < 254) break
            // A full block stands for no zero after it.
            from = if (to - from < 254) to + 1 else to
        }
        out.write(0)
        return out.toByteArray()
    }

    fun decode(block: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(block.size)
        var at = 0
        while (at < block.size) {
            val code = block[at++].toInt() and 0xff
            val n = minOf(code - 1, block.size - at)
            out.write(block, at, n)
            at += n
            if (code != 0xff && at < block.size) out.write(0)
        }
        return out.toByteArray()
    }

    /** Puts messages together from the pieces they arrive in. */
    class Reader(private val longest: Int = 1 shl 17) {
        private val held = ByteArrayOutputStream()

        fun add(piece: ByteArray): List<ByteArray> {
            val done = ArrayList<ByteArray>()
            for (b in piece) {
                if (b != 0.toByte()) { if (held.size() < longest) held.write(b.toInt()); continue }
                if (held.size() > 0) done += decode(held.toByteArray())
                held.reset()
            }
            return done
        }
    }
}

/** The little of protocol buffers that is needed: fields by number. A number is a Long, anything else its bytes. */
internal class Proto(private val fields: List<Pair<Int, Any>>) {
    operator fun contains(n: Int) = fields.any { it.first == n }
    val numbers: Set<Int> get() = fields.map { it.first }.toSet()
    fun number(n: Int): Long? = fields.lastOrNull { it.first == n }?.second as? Long
    fun bytes(n: Int): ByteArray? = fields.lastOrNull { it.first == n }?.second as? ByteArray
    fun all(n: Int): List<ByteArray> = fields.filter { it.first == n }.mapNotNull { it.second as? ByteArray }
    fun message(n: Int): Proto? = bytes(n)?.let(::parse)
    fun text(n: Int): String? = bytes(n)?.let { String(it) }

    companion object {
        fun parse(data: ByteArray): Proto {
            val r = ByteReader(data)
            val out = ArrayList<Pair<Int, Any>>()
            while (r.left > 0) {
                val key = varint(r)
                val n = (key shr 3).toInt()
                when ((key and 7).toInt()) {
                    0 -> out += n to varint(r)
                    1 -> out += n to r.u64()
                    2 -> out += n to r.bytes(varint(r).coerceIn(-1, Int.MAX_VALUE.toLong()).toInt())
                    5 -> out += n to r.u32()
                    else -> throw WatchException("unknown field in a protobuf message")
                }
            }
            return Proto(out)
        }

        private fun varint(r: ByteReader): Long {
            var v = 0L
            var shift = 0
            while (shift < 64) {
                val b = r.u8()
                v = v or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) return v
                shift += 7
            }
            throw WatchException("number too long in a protobuf message")
        }
    }

    class Writer {
        private val out = ByteWriter()

        private fun varint(v: Long) {
            var rest = v
            while (rest and 0x7fL.inv() != 0L) { out.u8((rest and 0x7f).toInt() or 0x80); rest = rest ushr 7 }
            out.u8(rest.toInt())
        }

        fun number(n: Int, v: Long) = apply { varint(n.toLong() shl 3); varint(v) }
        fun fixed64(n: Int, v: Long) = apply { varint((n.toLong() shl 3) or 1); out.u64(v) }
        fun bytes(n: Int, b: ByteArray) = apply { varint((n.toLong() shl 3) or 2); varint(b.size.toLong()); out.bytes(b) }
        fun message(n: Int, fill: Writer.() -> Unit = {}) = bytes(n, Writer().apply(fill).toBytes())
        fun toBytes() = out.toBytes()
    }
}
