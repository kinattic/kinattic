package app.fittrack.scale

/**
 * Recognises Renpho scales in BLE advertisements and decodes the broadcast-only revision,
 * whose weight travels in the advertisement itself.
 *
 * QN and broadcast scales both use the catch-all company id 0xFFFF; broadcast frames start
 * with `AA BB`, while QN frames echo the scale's MAC. `55 AA` scales advertise under company id 0x1A10 with an `00 04` prefix and
 * a model id that says which flavor they speak.
 */
object Advertisement {
    const val GENERIC_COMPANY_ID = 0xFFFF

    data class Detected(val protocol: ScaleProtocol, val extended: Boolean = false)

    private val qnNames = listOf("qn-scale", "renpho-scale", "renpho scale")

    /**
     * [manufacturerData] maps company id to payload (company id stripped), as Android's
     * ScanRecord gives it. Returns null for anything that isn't a Renpho-family scale.
     */
    fun detect(name: String?, address: String?, manufacturerData: Map<Int, ByteArray>): Detected? {
        manufacturerData[X55aa.COMPANY_ID]?.let { p ->
            if (p.size >= 4 && p.u8(0) == 0x00 && p.u8(1) == 0x04) {
                return Detected(ScaleProtocol.X55AA, extended = p.u16be(2) in X55aa.EXTENDED_MODELS)
            }
        }
        manufacturerData[GENERIC_COMPANY_ID]?.let { p ->
            if (p.size >= 2 && p.u8(0) == 0xAA && p.u8(1) == 0xBB) return Detected(ScaleProtocol.AABB)
            // QN frames echo the scale's MAC, little-endian, at [5..10].
            val mac = address?.let(::macBytes)
            if (mac != null && p.size >= 11 && (0 until 6).all { p[5 + it] == mac[5 - it] }) return Detected(ScaleProtocol.QN)
        }
        val lower = name?.lowercase().orEmpty()
        if (qnNames.any { lower.startsWith(it) }) return Detected(ScaleProtocol.QN)
        return null
    }

    private fun macBytes(address: String): ByteArray? {
        val parts = address.split(":")
        if (parts.size != 6) return null
        return runCatching { ByteArray(6) { parts[it].toInt(16).toByte() } }.getOrNull()
    }

    data class Broadcast(val weightKg: Double, val final: Boolean)

    /**
     * Broadcast frame: `AA BB <mac 6> ...`, status at [15] (bit 0 = final), weight at [17..18]
     * little-endian in 0.01 kg.
     */
    fun parseBroadcast(p: ByteArray): Broadcast? {
        if (p.size < 19 || p.u8(0) != 0xAA || p.u8(1) != 0xBB) return null
        val weight = p.u16le(17) / 100.0
        if (weight <= 0) return null
        return Broadcast(weight.round2(), (p.u8(15) and 0x01) == 1)
    }
}
