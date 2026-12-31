package app.fittrack.pluginkit

import java.io.ByteArrayOutputStream

/** Consistent overhead byte stuffing: messages without a zero inside. */
internal object Cobs {
    /** [data] with a zero before and after it. */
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

    /** What is between two zeros. */
    fun decode(block: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(block.size)
        var at = 0
        while (at < block.size) {
            val code = block[at++].toInt() and 0xff
            val n = (code - 1).coerceIn(0, block.size - at)
            out.write(block, at, n)
            at += n
            if (code != 0xff && at < block.size) out.write(0)
        }
        return out.toByteArray()
    }
}
