package app.fittrack.plugin

import kotlinx.coroutines.flow.StateFlow

/** The kinds of data a plugin can be allowed to read of what others recorded ([PluginManifest.reads]). */
enum class DataKind {
    /** Workouts with their values, and the energy worked out for them. */
    WORKOUTS,
    /** Meals and what was in them. */
    FOOD,
    /** Body profile, weigh-ins and body composition, resting heart rate, FTP, VO2max. */
    BODY,
    /** Heart rate, its variability, oxygen, stress and breathing outside a workout's own values. */
    HEART_RATE,
    /** Steps and the energy of a whole day. */
    DAILY_ACTIVITY,
    /** Nights and naps. */
    SLEEP,
    /** What measuring devices installed from files recorded. */
    DEVICE_READINGS,
    /** Goals the person set. */
    GOALS;

    companion object {
        val all: Set<DataKind> = entries.toSet()
    }
}

private val body = setOf(
    Metric.BODY_WEIGHT, Metric.BODY_FAT, Metric.BMI, Metric.IMPEDANCE, Metric.FAT_FREE_MASS, Metric.SUBCUTANEOUS_FAT,
    Metric.VISCERAL_FAT, Metric.BODY_WATER, Metric.SKELETAL_MUSCLE, Metric.MUSCLE_MASS, Metric.BONE_MASS, Metric.BODY_PROTEIN,
    Metric.BASAL_METABOLIC_RATE, Metric.METABOLIC_AGE, Metric.CLOTHES, Metric.RESTING_HEART_RATE, Metric.VO2_MAX, Metric.FTP,
)
private val food = setOf(Metric.DIETARY_ENERGY, Metric.PROTEIN, Metric.CARBOHYDRATES, Metric.FAT)
private val heart = setOf(
    Metric.HEART_RATE, Metric.HEART_RATE_AVG, Metric.HEART_RATE_MAX, Metric.HEART_RATE_MIN, Metric.RR_INTERVAL, Metric.OXYGEN_SATURATION,
    Metric.HEART_RATE_VARIABILITY, Metric.STRESS, Metric.BODY_BATTERY, Metric.RESPIRATORY_RATE,
)
private val daily = setOf(Metric.STEPS, Metric.STEPS_TOGETHER, Metric.ACTIVE_ENERGY_BURNED)
private val sleep = setOf(Metric.SLEEP_DURATION, Metric.SLEEP_DEEP, Metric.SLEEP_LIGHT, Metric.SLEEP_REM, Metric.SLEEP_AWAKE)

private fun kindOf(m: Metric): DataKind = when (m) {
    in body -> DataKind.BODY
    in food -> DataKind.FOOD
    in heart -> DataKind.HEART_RATE
    in daily -> DataKind.DAILY_ACTIVITY
    in sleep -> DataKind.SLEEP
    else -> DataKind.WORKOUTS
}

/** The kind of data this record is, for [PluginManifest.reads]. */
val Record.dataKind: DataKind
    get() = when (this) {
        is SessionRecord -> when (activity) { ActivityType.MEAL -> DataKind.FOOD; ActivityType.SLEEP -> DataKind.SLEEP; else -> DataKind.WORKOUTS }
        is SampleRecord -> kindOf(metric)
        is SeriesRecord -> kindOf(metric)
        is MarkerRecord -> DataKind.DEVICE_READINGS
        is GoalRecord -> DataKind.GOALS
        is ProfileRecord -> DataKind.BODY
        is EnergyRevisionRecord, is RetractionRecord -> DataKind.WORKOUTS
    }

/** What the plugin [pluginId] may see of these records: its own, and those of the kinds it [reads]. */
fun List<Record>.readableBy(pluginId: String, reads: Set<DataKind>): List<Record> =
    if (reads.containsAll(DataKind.all)) this else filter { it.provenance.pluginId == pluginId || it.dataKind in reads }

/** These records as the plugin [pluginId] may see them, always in step, worked out once for each new list. */
fun StateFlow<List<Record>>.readableBy(pluginId: String, reads: Set<DataKind>): StateFlow<List<Record>> {
    if (reads.containsAll(DataKind.all)) return this
    val lock = Any()
    var input: List<Record>? = null
    var output: List<Record> = emptyList()
    return view { all ->
        synchronized(lock) {
            if (all !== input) { output = all.readableBy(pluginId, reads); input = all }
            output
        }
    }
}
