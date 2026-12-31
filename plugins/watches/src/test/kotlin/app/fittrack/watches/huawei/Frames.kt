// SPDX-License-Identifier: AGPL-3.0-or-later
// Ported to Kotlin from Gadgetbridge (Copyright (C) 2022-2026 Damien Gaignon, Martin.JM, Me7c7 and others). See plugins/watches/NOTICE.md.
package app.fittrack.watches.huawei

import java.io.ByteArrayOutputStream

/** One whole message: what it is about ([service], [command]) and its still encoded list of values. */
class Message(val service: Int, val command: Int, val body: ByteArray)

/** Packs messages into the band's frames: 5A, length, slice, service, command, body, checksum. */
object Frames {
    private const val MAGIC = 0x5A
    /** Longest frame until the band names its own limit. */
    const val DEFAULT_SLICE = 0xF4
    private const val HEADER = 5
    private const val FOOTER = 2

    /** The frames of [m], each at most [sliceSize] bytes. [slice] off keeps it in one piece whatever its size. */
    fun encode(m: Message, sliceSize: Int = DEFAULT_SLICE, slice: Boolean = true): List<ByteArray> {
        val content = byteArrayOf(m.service.toByte(), m.command.toByte()) + m.body
        val room = sliceSize - HEADER - FOOTER
        if (!slice || content.size <= room) return listOf(frame(byteArrayOf(0) + content))
        val parts = content.asList().chunked(room)
        return parts.mapIndexed { i, part ->
            val kind = when (i) { 0 -> 1; parts.lastIndex -> 3; else -> 2 }
            frame(byteArrayOf(kind.toByte(), i.toByte()) + part.toByteArray())
        }
    }

    private fun frame(content: ByteArray): ByteArray {
        val head = byteArrayOf(MAGIC.toByte(), (content.size shr 8).toByte(), content.size.toByte()) + content
        val crc = crc16(head)
        return head + byteArrayOf((crc shr 8).toByte(), crc.toByte())
    }

    /** CRC-16/XMODEM. */
    fun crc16(data: ByteArray, length: Int = data.size): Int {
        var crc = 0
        for (i in 0 until length) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
            crc = crc and 0xFFFF
        }
        return crc
    }

    /**
     * Puts notifications back together: a frame can span several of them, a message several frames.
     * Not thread safe.
     */
    class Reader(private val log: (String) -> Unit = {}) {
        private var pending = ByteArray(0)
        private val sliced = ByteArrayOutputStream()

        fun add(bytes: ByteArray): List<Message> {
            pending += bytes
            val out = ArrayList<Message>()
            while (true) {
                val start = pending.indexOfFirst { it == MAGIC.toByte() }
                if (start < 0) { pending = ByteArray(0); break }
                if (start > 0) pending = pending.copyOfRange(start, pending.size)
                if (pending.size < 3) break
                val length = ((pending[1].toInt() and 0xFF) shl 8) or (pending[2].toInt() and 0xFF)
                val total = 3 + length + FOOTER
                if (length < 3) { pending = pending.copyOfRange(1, pending.size); continue }
                if (pending.size < total) break
                val crc = ((pending[total - 2].toInt() and 0xFF) shl 8) or (pending[total - 1].toInt() and 0xFF)
                if (crc != crc16(pending, total - FOOTER)) {
                    // Not a frame after all, or a damaged one: look for the next start.
                    log("bad checksum, ${pending.size} bytes")
                    pending = pending.copyOfRange(1, pending.size)
                    continue
                }
                val content = pending.copyOfRange(3, 3 + length)
                pending = pending.copyOfRange(total, pending.size)
                accept(content)?.let(out::add)
            }
            return out
        }

        private fun accept(content: ByteArray): Message? {
            val kind = content[0].toInt()
            if (kind == 0) return message(content.copyOfRange(1, content.size))
            if (kind == 1) sliced.reset()
            sliced.write(content, 2, content.size - 2)
            if (kind != 3) return null
            return message(sliced.toByteArray()).also { sliced.reset() }
        }

        private fun message(content: ByteArray): Message? =
            if (content.size < 2) null else Message(content[0].toInt() and 0xFF, content[1].toInt() and 0xFF, content.copyOfRange(2, content.size))
    }
}
