// SPDX-License-Identifier: AGPL-3.0-or-later
// Ported to Kotlin from Gadgetbridge (Copyright (C) 2022-2026 Damien Gaignon, Martin.JM, Me7c7 and others). See plugins/watches/NOTICE.md.
package app.fittrack.watches.huawei

import java.io.ByteArrayOutputStream

class MalformedTlv(message: String) : Exception(message)

/**
 * The tag, length, value lists every Huawei message is made of. A value can be a list again (its
 * tag then has the high bit set). Lengths take 7 bits per byte, the high bit meaning "more follows".
 */
class Tlv(private val items: MutableList<Pair<Int, ByteArray>> = ArrayList()) {
    val tags: List<Int> get() = items.map { it.first }
    val isEmpty: Boolean get() = items.isEmpty()

    fun put(tag: Int, value: ByteArray = ByteArray(0)) = apply { items += (tag and 0xFF) to value }
    fun byte(tag: Int, value: Int) = put(tag, byteArrayOf(value.toByte()))
    fun flag(tag: Int, on: Boolean) = byte(tag, if (on) 1 else 0)
    fun short(tag: Int, value: Int) = put(tag, byteArrayOf((value shr 8).toByte(), value.toByte()))
    fun int(tag: Int, value: Int) = put(tag, ByteArray(4) { (value shr (24 - 8 * it)).toByte() })
    fun text(tag: Int, value: String) = put(tag, value.toByteArray())
    fun list(tag: Int, value: Tlv) = put(tag, value.encode())

    operator fun contains(tag: Int) = items.any { it.first == tag }
    fun bytes(tag: Int): ByteArray? = items.firstOrNull { it.first == tag }?.second

    /** An unsigned number of 1 to 4 bytes, or null when the tag is missing or empty. */
    fun number(tag: Int): Long? = bytes(tag)?.takeIf { it.size in 1..4 }?.fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }
    fun int(tag: Int): Int? = number(tag)?.toInt()
    fun text(tag: Int): String? = bytes(tag)?.let { String(it, Charsets.UTF_8).trim { c -> c <= ' ' } }?.takeIf { it.isNotEmpty() }
    fun list(tag: Int): Tlv? = bytes(tag)?.let(::parse)
    fun lists(tag: Int): List<Tlv> = items.filter { it.first == tag }.map { parse(it.second) }

    fun encode(): ByteArray = ByteArrayOutputStream().also { out ->
        for ((tag, value) in items) { out.write(tag); out.write(length(value.size)); out.write(value) }
    }.toByteArray()

    override fun toString() = items.joinToString(" ", "{", "}") { (t, v) -> "%02x:%s".format(t, v.hex()) }

    companion object {
        fun parse(data: ByteArray): Tlv {
            val out = Tlv()
            var i = 0
            while (i < data.size) {
                val tag = data[i++].toInt() and 0xFF
                // Some bands pad a message with one zero byte.
                if (tag == 0 && i == data.size) break
                var length = 0
                var bytes = 0
                do {
                    if (i >= data.size || bytes++ == 4) throw MalformedTlv("bad length of tag %02x".format(tag))
                    val b = data[i++].toInt() and 0xFF
                    length = (length shl 7) or (b and 0x7F)
                } while (b and 0x80 != 0)
                if (length > data.size - i) throw MalformedTlv("tag %02x is cut off".format(tag))
                out.put(tag, data.copyOfRange(i, i + length))
                i += length
            }
            return out
        }

        private fun length(n: Int): ByteArray {
            var rest = n
            val out = ArrayDeque<Byte>()
            out.addFirst((rest and 0x7F).toByte())
            rest = rest ushr 7
            while (rest != 0) { out.addFirst(((rest and 0x7F) or 0x80).toByte()); rest = rest ushr 7 }
            return out.toByteArray()
        }
    }
}

internal fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
internal fun String.unhex(): ByteArray = filterNot { it.isWhitespace() }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
