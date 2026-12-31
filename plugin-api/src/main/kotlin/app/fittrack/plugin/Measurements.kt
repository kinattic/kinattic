package app.fittrack.plugin

/**
 * What is known about one kind of value, wherever it is measured, saved or shown. There is one for every [Metric], in
 * [Measurements]; a plugin that measures something else describes it the same way.
 */
class Measurement(
    /** Its name in saved records and plugin files: never change it. The app's own are those of [Metric]. */
    val id: String,
    /** The unit it is saved and exchanged in. */
    val unit: String,
    private val name: () -> String,
    private val shownAs: () -> String = { unit },
    val decimals: Int = 0,
    /** From the saved value to the shown one. */
    val factor: Double = 1.0,
    val perDay: PerDay = PerDay.AVERAGE,
    /** What cannot be true and is dropped when a device says it. Null where nobody measures it live. */
    val limits: ClosedFloatingPointRange<Double>? = null,
    /** The one this is an average, a peak or a part of, and which it is listed under. */
    val of: Metric? = null,
) {
    enum class PerDay { /** The values of a day have an average, such as a heart rate. */ AVERAGE, /** They add up, such as steps. */ TOTAL }

    /** What the person reads, in the app's language. */
    val label: String get() = name()
    /** The unit it is shown in, empty for a plain number. */
    val shownUnit: String get() = shownAs()
}

/**
 * Ids for what the app itself does not know, such as a body temperature: words in lower case with dots between them.
 * Two plugins that use the same id measure the same thing, so their values are shown together, count once, and reach
 * every sport that asks for them.
 */
object SharedMeasurements {
    /** Agreed ids and their units. Others are fine, as long as they are not one of these under another name. */
    val units: Map<String, String> = linkedMapOf(
        "body.temperature" to "°C", "skin.temperature" to "°C", "blood.glucose" to "mmol/L", "blood.ketones" to "mmol/L",
        "blood.lactate" to "mmol/L", "blood.pressure.systolic" to "mmHg", "blood.pressure.diastolic" to "mmHg", "muscle.oxygen" to "%",
    )

    private val pattern = Regex("[a-z][a-z0-9]*(\\.[a-z][a-z0-9]*)+")

    fun isId(text: String): Boolean = text.length <= 40 && pattern.matches(text)

    /** The name formulas have for it: `body.temperature` is `bodyTemperature`. */
    fun variable(id: String): String = id.split('.').mapIndexed { i, w -> if (i == 0) w else w.replaceFirstChar(Char::uppercaseChar) }.joinToString("")
}

/** The catalogue: every kind of value the app itself knows. */
object Measurements {
    operator fun get(metric: Metric): Measurement = byMetric.getValue(metric)

    /** In the order they are offered to look at. */
    val all: Map<Metric, Measurement> get() = byMetric

    /** What devices can give to workouts while they go on. */
    val live: Set<Metric> by lazy { byMetric.filterValues { it.limits != null }.keys }

    /** What an installed device can fill in because the goals are worked out from it. */
    val forGoals: List<Metric> = listOf(Metric.BODY_WEIGHT, Metric.RESTING_HEART_RATE)

    private val byMetric: Map<Metric, Measurement> = LinkedHashMap<Metric, Measurement>().apply {
        fun add(
            metric: Metric, name: () -> String, shownAs: () -> String = { metric.unit }, decimals: Int = 0, adds: Boolean = false, factor: Double = 1.0,
            limits: ClosedFloatingPointRange<Double>? = null, of: Metric? = null,
        ) { put(metric, Measurement(metric.name, metric.unit, name, shownAs, decimals, factor, if (adds) Measurement.PerDay.TOTAL else Measurement.PerDay.AVERAGE, limits, of)) }
        /** Listed with [of], and shown like it. */
        fun part(metric: Metric, of: Metric, name: () -> String = { getValue(of).label }) =
            getValue(of).let { m -> add(metric, name, { m.shownUnit }, m.decimals, m.perDay == Measurement.PerDay.TOTAL, m.factor, of = of) }

        add(Metric.HEART_RATE, { tr("Heart rate") }, limits = 30.0..240.0)
        part(Metric.HEART_RATE_AVG, Metric.HEART_RATE)
        part(Metric.HEART_RATE_MAX, Metric.HEART_RATE)
        part(Metric.HEART_RATE_MIN, Metric.HEART_RATE)
        add(Metric.RESTING_HEART_RATE, { tr("Resting HR") })
        add(Metric.STEPS, { tr("Steps") }, { tr("steps") }, adds = true, limits = 0.0..200_000.0)
        part(Metric.STEPS_TOGETHER, Metric.STEPS)
        add(Metric.SLEEP_DURATION, { tr("Sleep") }, { "h" }, 1, adds = true, factor = 1 / 60.0)
        part(Metric.SLEEP_DEEP, Metric.SLEEP_DURATION) { tr("Deep sleep") }
        part(Metric.SLEEP_LIGHT, Metric.SLEEP_DURATION) { tr("Light sleep") }
        part(Metric.SLEEP_REM, Metric.SLEEP_DURATION) { tr("REM sleep") }
        part(Metric.SLEEP_AWAKE, Metric.SLEEP_DURATION) { tr("Awake") }
        add(Metric.OXYGEN_SATURATION, { tr("Blood oxygen") }, decimals = 1)
        add(Metric.HEART_RATE_VARIABILITY, { tr("Heart rate variability") })
        add(Metric.STRESS, { tr("Stress") }, { "" })
        add(Metric.BODY_BATTERY, { "Body Battery" })
        add(Metric.RESPIRATORY_RATE, { tr("Breathing") }, { tr("breaths/min") }, decimals = 1)
        add(Metric.VO2_MAX, { "VO₂max" }, decimals = 1)
        add(Metric.BODY_WEIGHT, { tr("Weight") }, decimals = 1)
        add(Metric.CLOTHES, { tr("Weight of the clothes") }, decimals = 1)
        add(Metric.ACTIVE_ENERGY_BURNED, { tr("Calories burnt") }, adds = true)
        add(Metric.DISTANCE, { tr("Distance") }, { "km" }, 2, adds = true, factor = 0.001)
        add(Metric.POWER, { tr("Power") }, limits = 0.0..3000.0)
        part(Metric.POWER_AVG, Metric.POWER)
        part(Metric.POWER_MAX, Metric.POWER)
        add(Metric.TARGET_POWER, { tr("Target power") })
        add(Metric.CADENCE, { tr("Cadence") }, limits = 0.0..250.0)
        part(Metric.CADENCE_AVG, Metric.CADENCE)
        add(Metric.SPEED, { tr("Speed") }, decimals = 1, limits = 0.0..150.0)
        part(Metric.SPEED_AVG, Metric.SPEED)
        add(Metric.ELEVATION_GAINED, { tr("Meters climbed") }, adds = true)
        add(Metric.ENERGY, { tr("Work done") }, adds = true)
        add(Metric.STRENGTH_VOLUME, { tr("Weight lifted") }, adds = true)
        add(Metric.SETS, { tr("Sets") }, { "" }, adds = true)
        add(Metric.REPETITIONS, { tr("Reps") }, { "" }, adds = true)
        add(Metric.REST_BETWEEN_EXERCISES, { tr("Rest between exercises") })
        add(Metric.DIETARY_ENERGY, { tr("Calories eaten") }, adds = true)
        add(Metric.PROTEIN, { tr("Protein eaten") }, adds = true)
        add(Metric.CARBOHYDRATES, { tr("Carbs eaten") }, adds = true)
        add(Metric.FAT, { tr("Fat eaten") }, adds = true)
        add(Metric.BODY_FAT, { tr("Body fat") }, decimals = 1)
        add(Metric.BMI, { tr("BMI") }, { "" }, 1)
        add(Metric.FAT_FREE_MASS, { tr("Fat-free weight") }, decimals = 1)
        add(Metric.SUBCUTANEOUS_FAT, { tr("Subcutaneous fat") }, decimals = 1)
        add(Metric.VISCERAL_FAT, { tr("Visceral fat") }, { "" })
        add(Metric.BODY_WATER, { tr("Body water") }, decimals = 1)
        add(Metric.SKELETAL_MUSCLE, { tr("Skeletal muscle") }, decimals = 1)
        add(Metric.MUSCLE_MASS, { tr("Muscle mass") }, decimals = 1)
        add(Metric.BONE_MASS, { tr("Bone mass") }, decimals = 2)
        add(Metric.BODY_PROTEIN, { tr("Protein") }, decimals = 1)
        add(Metric.BASAL_METABOLIC_RATE, { tr("BMR") }, { "kcal" })
        add(Metric.METABOLIC_AGE, { tr("Metabolic age") }, { "" })
        add(Metric.IMPEDANCE, { tr("Impedance") })
        add(Metric.RR_INTERVAL, { tr("Time between beats") })
        add(Metric.FTP, { tr("FTP") })
    }
}
