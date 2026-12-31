package app.fittrack.plugin

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * The common envelope for everything a source plugin emits.
 * Metric names and units follow Health Connect where an equivalent exists.
 */
@Serializable
sealed interface Record {
    val provenance: Provenance
}

/** Who produced a record, so the core can dedupe and rank overlapping sources. */
@Serializable
data class Provenance(
    val pluginId: String,
    val pluginVersion: String,
    /** e.g. "KICKR CORE 1A2B" or a BLE address. */
    val device: String? = null,
    val deviceKind: String? = null,
) {
    companion object {
        /**
         * [deviceKind] of records copied from a health store (Health Connect, HealthKit) that
         * other apps filled. The dashboard prefers a direct source when both saw the same workout.
         */
        const val KIND_AGGREGATOR = "aggregator"

        /**
         * [deviceKind] of what the phone itself noticed, without anybody starting anything. It stands in for a
         * watch left at home: any other record of the same time counts instead.
         */
        const val KIND_PHONE = "phone_steps"
    }
}

/** One value at one instant (e.g. a body weight reading). */
@Serializable
data class SampleRecord(
    override val provenance: Provenance,
    val metric: Metric,
    val timeEpochMs: Long,
    val value: Double,
    /** Optional, so a manual entry can be retracted later. */
    val id: String? = null,
    /**
     * Kilograms of clothes already taken off this BODY_WEIGHT ([Metric.CLOTHES]). Filled in when the
     * store is read, never saved: the saved weigh-in stays what the scale showed.
     */
    @Transient val clothesKg: Double = 0.0,
) : Record {
    /** What the scale showed, clothes included. */
    val measuredValue: Double get() = value + clothesKg
}

/**
 * One reading of something an installed device plugin measures, such as a body temperature.
 * [Metric] is a fixed list, so a marker of a plugin nobody has written yet is known by the
 * plugin (in [provenance]) and the plugin's own name for it.
 */
@Serializable
data class MarkerRecord(
    override val provenance: Provenance,
    val id: String,
    /** The plugin's key for what was measured, e.g. "bodyTemperature". */
    val marker: String,
    val unit: String,
    val timeEpochMs: Long,
    val value: Double,
    /** Its id in [SharedMeasurements], when the plugin gave one. */
    val measurement: String? = null,
) : Record

/** A regular or irregular time series covering one span (e.g. power during a ride). */
@Serializable
data class SeriesRecord(
    override val provenance: Provenance,
    val metric: Metric,
    val points: List<Point>,
) : Record {
    @Serializable
    data class Point(val timeEpochMs: Long, val value: Double)
}

/** A bounded activity (a ride, a run, a meal) with summary values. */
@Serializable
data class SessionRecord(
    override val provenance: Provenance,
    val id: String,
    val activity: ActivityType,
    val title: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    /** Moving time, excluding pauses. */
    val activeSeconds: Long,
    val summary: Map<Metric, Double>,
    /** Ids of attached files the plugin produced, e.g. a TCX export path. */
    val attachments: Map<String, String> = emptyMap(),
    /** Small plugin-defined labels, e.g. "meal" -> "BREAKFAST" on a food entry. */
    val tags: Map<String, String> = emptyMap(),
) : Record

@Serializable
enum class ActivityType {
    CYCLING_INDOOR, CYCLING, RUNNING, WALKING, STRENGTH, OTHER, MEAL,
    /** A night (or nap) of sleep, with stage minutes in the summary. Not a workout. */
    SLEEP,
    SWIMMING, HIKING,
}

/** True for activities that burn energy on purpose: everything except meals and sleep. */
val ActivityType.isWorkout: Boolean get() = this != ActivityType.MEAL && this != ActivityType.SLEEP

/** Metric names with their canonical unit in the name's doc. */
@Serializable
enum class Metric(val unit: String) {
    POWER("W"),
    POWER_AVG("W"),
    POWER_MAX("W"),
    CADENCE("rpm"),
    CADENCE_AVG("rpm"),
    SPEED("km/h"),
    SPEED_AVG("km/h"),
    DISTANCE("m"),
    HEART_RATE("bpm"),
    HEART_RATE_AVG("bpm"),
    HEART_RATE_MAX("bpm"),
    RR_INTERVAL("ms"),
    ENERGY("kJ"),
    TARGET_POWER("W"),
    FTP("W"),
    BODY_WEIGHT("kg"),
    /** Body fat percentage, e.g. from a bioimpedance scale (Health Connect: BodyFatRecord). */
    BODY_FAT("%"),
    /** Food energy eaten (Health Connect: NutritionRecord.energy). */
    DIETARY_ENERGY("kcal"),
    PROTEIN("g"),
    CARBOHYDRATES("g"),
    FAT("g"),
    /** Energy burnt by an activity on top of resting metabolism (Health Connect: ActiveCaloriesBurned). */
    ACTIVE_ENERGY_BURNED("kcal"),
    /** Strength training: sum of weight x reps over all working sets. */
    STRENGTH_VOLUME("kg"),
    SETS("count"),
    REPETITIONS("count"),
    /** Steps taken (Health Connect: StepsRecord). A daily total when sampled per day. */
    STEPS("count"),
    HEART_RATE_MIN("bpm"),
    /** Resting heart rate as the wearable reports it (Health Connect: RestingHeartRateRecord). */
    RESTING_HEART_RATE("bpm"),
    /** Blood oxygen saturation (Health Connect: OxygenSaturationRecord). */
    OXYGEN_SATURATION("%"),
    /** Time asleep in a sleep session, awake time excluded (Health Connect: SleepSessionRecord). */
    SLEEP_DURATION("min"),
    SLEEP_DEEP("min"),
    SLEEP_LIGHT("min"),
    SLEEP_REM("min"),
    SLEEP_AWAKE("min"),
    /** Metres climbed during an activity (Health Connect: ElevationGainedRecord). */
    ELEVATION_GAINED("m"),
    // Body composition from a bioimpedance scale. The scale measures weight and impedance;
    // the rest is derived from them and the profile (see BodyComposition).
    /** Body mass index, weight / height². */
    BMI("kg/m²"),
    /** Bioelectrical impedance the scale measured between the foot electrodes. */
    IMPEDANCE("ohm"),
    /** Everything except fat (Health Connect: LeanBodyMassRecord). */
    FAT_FREE_MASS("kg"),
    SUBCUTANEOUS_FAT("%"),
    /** Visceral fat rating, 1–59 (healthy is under 10). */
    VISCERAL_FAT("level"),
    /** Total body water as a share of weight. */
    BODY_WATER("%"),
    SKELETAL_MUSCLE("%"),
    MUSCLE_MASS("kg"),
    /** Health Connect: BoneMassRecord. */
    BONE_MASS("kg"),
    /** Protein as a share of body weight (not grams eaten, which is PROTEIN). */
    BODY_PROTEIN("%"),
    /** Basal metabolic rate (Health Connect: BasalMetabolicRateRecord). */
    BASAL_METABOLIC_RATE("kcal/day"),
    METABOLIC_AGE("years"),
    // What some watches work out from the time between heartbeats.
    /** How much the time between heartbeats varies, at night (Health Connect: HeartRateVariabilityRmssdRecord). */
    HEART_RATE_VARIABILITY("ms"),
    /** 0 (rested) to 100. */
    STRESS("level"),
    /** Garmin's measure of how much energy is left, 0 to 100. */
    BODY_BATTERY("%"),
    /** Breaths per minute (Health Connect: RespiratoryRateRecord). */
    RESPIRATORY_RATE("brpm"),
    /** Most oxygen the body can use, in ml per kg and minute, as a watch estimates it (Health Connect: Vo2MaxRecord). */
    VO2_MAX("ml/kg/min"),
    /**
     * Clothes worn at the weigh-in with the same time, to take off its weight. The last one saved for
     * that time counts, 0 takes the mark back.
     */
    CLOTHES("kg"),
    /** Strength training: average rest between the last set of one exercise and the first of the next. */
    REST_BETWEEN_EXERCISES("s"),
    /**
     * The steps of a day on which a watch was only worn at times: what it counted, and what the phone counted while it
     * was not worn. One sample per day. STEPS itself always stays what one device counted alone.
     */
    STEPS_TOGETHER("count"),
}

/**
 * A target the person set. [metric] says what is measured: BODY_WEIGHT for a weight goal
 * (start → target by [targetEpochMs]), DIETARY_ENERGY for a daily intake budget.
 * The newest goal for a metric replaces older ones.
 */
@Serializable
data class GoalRecord(
    override val provenance: Provenance,
    val id: String,
    val metric: Metric,
    val createdEpochMs: Long,
    val targetValue: Double,
    /** Value when the goal was set, for progress bars. Null for daily budgets. */
    val startValue: Double? = null,
    /** Deadline, or null for an open-ended or daily goal. */
    val targetEpochMs: Long? = null,
) : Record

/** Body facts other plugins need for energy estimates. The newest one wins. */
@Serializable
data class ProfileRecord(
    override val provenance: Provenance,
    val timeEpochMs: Long,
    val sex: Sex,
    val birthYear: Int,
    val heightCm: Double,
    /** Multiplier on resting metabolism for daily life outside logged workouts (1.2 = desk job). */
    val activityFactor: Double = 1.2,
) : Record {
    @Serializable
    enum class Sex { FEMALE, MALE }
}

/**
 * New calories for a session that is already stored, after a better formula or effort value, or once a
 * band has handed over what it measured during it. The
 * session itself stays as it was recorded, so its first figure is never lost; the last revision
 * of a session is the one that counts.
 */
@Serializable
data class EnergyRevisionRecord(
    override val provenance: Provenance,
    val sessionId: String,
    val timeEpochMs: Long,
    /** Null when only other values changed. */
    val activeKcal: Double?,
    /** One of [EnergySource], or null when the session did not say. */
    val energySource: String? = null,
    /** What the session showed before, for reference and to go back. */
    val previousKcal: Double? = null,
    val previousSource: String? = null,
    /** More values that changed, such as the average heart rate a band measured. */
    val summary: Map<Metric, Double> = emptyMap(),
    /** Session tags that changed, such as the devices that recorded. */
    val tags: Map<String, String> = emptyMap(),
) : Record

/** Withdraws an earlier record by its id (a session, goal or sample id), e.g. a deleted food entry. */
@Serializable
data class RetractionRecord(
    override val provenance: Provenance,
    val recordId: String,
    val timeEpochMs: Long,
) : Record
