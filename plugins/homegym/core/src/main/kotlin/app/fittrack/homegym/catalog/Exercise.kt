package app.fittrack.homegym.catalog

import app.fittrack.plugin.tr

import kotlinx.serialization.Serializable

/** [words] are other names people search a muscle by, separated by commas; each language has its own list. */
@Serializable
enum class MuscleGroup(val label: String, val words: String) {
    CHEST(tr("Chest"), tr("pecs, pectorals, upper body")),
    BACK(tr("Back"), tr("lats, latissimus, upper back, rhomboids, upper body")),
    LOWER_BACK(tr("Lower back"), tr("lumbar, spinal erectors")),
    TRAPS(tr("Traps"), tr("trapezius, trapeze, upper back")),
    NECK(tr("Neck"), tr("nape, cervical")),
    SHOULDERS(tr("Shoulders"), tr("delts, deltoids, upper body")),
    BICEPS(tr("Biceps"), tr("arms, upper body")),
    TRICEPS(tr("Triceps"), tr("arms, upper body")),
    FOREARMS(tr("Forearms"), tr("wrists, grip, hands, arms")),
    CORE(tr("Core"), tr("abs, abdominals, abdomen, belly, stomach")),
    OBLIQUES(tr("Obliques"), tr("waist, side abs, abdominals, core")),
    QUADS(tr("Quads"), tr("quadriceps, thighs, legs, lower body")),
    HAMSTRINGS(tr("Hamstrings"), tr("back of the thighs, legs, lower body")),
    GLUTES(tr("Glutes"), tr("butt, buttocks, gluteus, hips, legs, lower body")),
    ABDUCTORS(tr("Abductors"), tr("outer thighs, hip abduction, hips, legs, lower body")),
    ADDUCTORS(tr("Adductors"), tr("inner thighs, groin, hip adduction, hips, legs, lower body")),
    CALVES(tr("Calves"), tr("calf, lower legs, shins, lower body")),
    FULL_BODY(tr("Full body"), tr("whole body, total body")),
    CARDIO(tr("Cardio"), tr("endurance, conditioning, aerobic")),
}

@Serializable
enum class Equipment(val label: String, val words: String) {
    BARBELL(tr("Barbell"), tr("bar, Olympic bar, free weights")),
    DUMBBELL(tr("Dumbbell"), tr("free weights, hand weights")),
    KETTLEBELL(tr("Kettlebell"), tr("kettle bell, KB, free weights")),
    PLATE(tr("Weight plate"), tr("disc, free weights")),
    CABLE(tr("Cable"), tr("cable machine, pulley, pulldown, cable tower")),
    MACHINE(tr("Machine"), tr("gym machine, Smith machine")),
    BAND(tr("Resistance band"), tr("elastic, mini band, rubber band")),
    SUSPENSION(tr("Suspension trainer"), tr("TRX, straps, sling, gymnastic rings")),
    MEDICINE_BALL(tr("Medicine ball"), tr("med ball, slam ball, wall ball")),
    EXERCISE_BALL(tr("Exercise ball"), tr("stability ball, Swiss ball, gym ball, fitball")),
    BODYWEIGHT(tr("Bodyweight"), tr("no equipment, calisthenics")),
    CARDIO_MACHINE(tr("Cardio machine"), tr("ergometer")),
    MACE(tr("Mace"), tr("Indian mace, steel mace, gada, Indian club, clubbell")),
    OTHER(tr("Other"), ""),
}

/** What a set of this exercise records. */
@Serializable
enum class ExerciseKind {
    /** Weight and reps (bench press, curls). */
    WEIGHT_REPS,

    /** Reps, optionally with added weight (push-ups, pull-ups). */
    BODYWEIGHT_REPS,

    /** A duration, optionally with weight (plank, farmer's carry, rowing machine). */
    DURATION,
}

/**
 * One catalog entry. [met] is the session-level intensity used for the energy
 * estimate, taken from the 2024 Adult Compendium of Physical Activities
 *. Compendium values for resistance
 * training already include the normal rest between sets, which is how
 * [app.fittrack.homegym.energy.EnergyEstimator] applies them.
 */
@Serializable
data class Exercise(
    val id: String,
    val name: String,
    val muscle: MuscleGroup,
    val equipment: Equipment,
    val kind: ExerciseKind = ExerciseKind.WEIGHT_REPS,
    val met: Double = Met.RESISTANCE_MODERATE,
    val custom: Boolean = false,
    /** How to do it, when it came from an open exercise database. */
    val instructions: String = "",
    /** Where its details came from ("Free Exercise DB", "wger"), blank for built-in or hand-made ones. */
    val source: String = "",
    /** Muscles it trains besides [muscle]. */
    val secondary: List<MuscleGroup> = emptyList(),
    /** More names to find it by, such as a bench it needs or the part of a muscle it targets. */
    val keywords: List<String> = emptyList(),
) {
    /** "Traps · Kettlebell", with the other muscles behind it. */
    val summary: String get() = "${muscle.label} · ${equipment.label}" +
        if (secondary.isEmpty()) "" else tr(" · also {0}", secondary.joinToString { it.label })
}

/** MET values from the 2024 Adult Compendium of Physical Activities (approximate, by closest activity). */
object Met {
    /** resistance training, multiple exercises, 8-15 reps. */
    const val RESISTANCE_MODERATE = 3.5

    /** resistance training, squats, deadlifts, slow and controlled. */
    const val RESISTANCE_COMPOUND = 5.0

    /** resistance training, power lifting or body building, vigorous. */
    const val RESISTANCE_VIGOROUS = 6.0

    /** calisthenics (push-ups, sit-ups, pull-ups), moderate effort. */
    const val CALISTHENICS_MODERATE = 3.8

    /** calisthenics, vigorous effort. */
    const val CALISTHENICS_VIGOROUS = 7.5

    /** calisthenics, light effort (core work, planks). */
    const val CALISTHENICS_LIGHT = 2.8

    /** kettlebell swings and circuits, vigorous. */
    const val KETTLEBELL = 9.8

    /** circuit training with minimal rest, vigorous: the ceiling for lifting with short rests. */
    const val CIRCUIT_VIGOROUS = 7.5

    /** rowing machine, 100 to 149 watts. */
    const val ROWING_MODERATE = 7.5

    /** stationary bike, moderate. */
    const val CYCLING_STATIONARY = 6.8

    /** running on a treadmill, about 9.7 km/h. */
    const val TREADMILL_RUN = 9.3

    /** jumping rope, moderate. */
    const val JUMP_ROPE = 11.8

    /** standing quietly between sets when the gap is unusually long. */
    const val STANDING = 1.3
}
