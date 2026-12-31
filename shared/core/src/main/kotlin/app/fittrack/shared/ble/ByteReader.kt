package app.fittrack.shared.ble

/** Little-endian reader for GATT payloads. Throws [MalformedPacket] on short data. */
class ByteReader(private val bytes: ByteArray) {
    var offset = 0
        private set

    val remaining: Int get() = bytes.size - offset

    private fun need(n: Int) {
        if (remaining < n) throw MalformedPacket("need $n bytes at $offset, have $remaining")
    }

    fun u8(): Int { need(1); return bytes[offset++].toInt() and 0xFF }

    fun s8(): Int { need(1); return bytes[offset++].toInt() }

    fun u16(): Int { need(2); val v = (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8); offset += 2; return v }

    fun s16(): Int = u16().toShort().toInt()

    fun u24(): Int { need(3); val v = (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8) or ((bytes[offset + 2].toInt() and 0xFF) shl 16); offset += 3; return v }

    fun u32(): Long { need(4); var v = 0L; for (i in 0 until 4) v = v or ((bytes[offset + i].toLong() and 0xFF) shl (8 * i)); offset += 4; return v }

    fun skip(n: Int) { need(n); offset += n }
}

class MalformedPacket(message: String) : IllegalArgumentException(message)

fun Int.bit(n: Int): Boolean = (this shr n) and 1 == 1
fun Long.bit(n: Int): Boolean = (this shr n) and 1L == 1L

fun ByteArray.toHex(): String = joinToString(" ") { "%02x".format(it) }
