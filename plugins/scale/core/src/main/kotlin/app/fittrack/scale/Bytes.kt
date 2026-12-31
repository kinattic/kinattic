package app.fittrack.scale

internal fun ByteArray.u8(i: Int): Int = this[i].toInt() and 0xFF
internal fun ByteArray.u16be(i: Int): Int = (u8(i) shl 8) or u8(i + 1)
internal fun ByteArray.u16le(i: Int): Int = u8(i) or (u8(i + 1) shl 8)
internal fun ByteArray.u32be(i: Int): Long = (u16be(i).toLong() shl 16) or u16be(i + 2).toLong()
internal fun ByteArray.u32le(i: Int): Long = u16le(i).toLong() or (u16le(i + 2).toLong() shl 16)

/** Low byte of the sum of [bytes] in [from] until [to]: the checksum both Renpho protocols use. */
internal fun sum8(bytes: ByteArray, from: Int = 0, to: Int = bytes.size): Int {
    var s = 0
    for (i in from until to) s += bytes[i].toInt() and 0xFF
    return s and 0xFF
}

internal fun bytesOf(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

fun hexBytes(hex: String): ByteArray {
    val clean = hex.replace(" ", "")
    return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

internal fun Double.round2(): Double = Math.round(this * 100) / 100.0
