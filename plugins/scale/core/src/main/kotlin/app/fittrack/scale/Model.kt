package app.fittrack.scale

/**
 * The three Bluetooth protocols Renpho's ES-CS20M family ("ES-20M", ES-26M, ES-30M,
 * ES-32MD, Elis 1, R-A012 ...) ships with. The marketed model name doesn't say which one a
 * unit speaks; the hardware revision does, so the plugin detects it from the advertisement
 * and the GATT services instead.
 */
enum class ScaleProtocol(val label: String) {
    /** QN-Scale / "Renpho-Scale" hardware: GATT service FFF0 (or FFE0), commands and replies. */
    QN("QN"),
    /** LeFu hardware: vendor GATT service 1A10, framed `55 AA` messages. */
    X55AA("55AA"),
    /** Broadcast-only revision: the weight rides in the advertisement, no connection. */
    AABB("broadcast"),
}

enum class WeightUnit { KG, LB }

/** Who is standing on the scale, so it (or we) can estimate body fat from impedance. */
data class ScaleUser(
    val male: Boolean,
    val birthYear: Int,
    val heightCm: Double,
) {
    fun ageAt(year: Int): Int = (year - birthYear).coerceIn(10, 99)
}

/** One finished weigh-in. */
data class Reading(
    val weightKg: Double,
    /** Bioimpedance in ohms, when the scale measured it (bare feet on the electrodes). */
    val impedanceOhm: Int? = null,
    /** Body fat percent, from the scale itself or from [BodyFat] when we know the user. */
    val bodyFatPct: Double? = null,
)

/** What a protocol session wants the host to do next. */
sealed interface ScaleEvent {
    /** Send [bytes] to the scale's command characteristic. [alt] picks FFE4 over FFE3 on FFE0 scales. */
    class Write(val bytes: ByteArray, val alt: Boolean = false) : ScaleEvent {
        override fun toString() = "Write(${bytes.hex()}${if (alt) ", alt" else ""})"
    }

    /** The weight is still settling; show it but don't save it. */
    data class Live(val weightKg: Double) : ScaleEvent

    /** The measurement is done: save it. The scale may disconnect any moment now. */
    data class Final(val reading: Reading) : ScaleEvent
}
