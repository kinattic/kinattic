package app.fittrack.plugin.plan

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// What the assistant plans, item by item, as the plugins that carry the items out see it. The plan around them
// stays the assistant's own; see PlanSupport. The serial names are the old ones, so saved plans read the same.

@Serializable
@SerialName("app.fittrack.planner.PlanItem")
data class PlanItem(
    /** One of [PlanItemType] names in lower case; anything else is shown as a note. */
    val type: String = "note",
    /**
     * Id of the workout, run, routine, sport or meal this item is: one in the plan's [Plan.content], or one the
     * app already has. The fields below are then filled in from it for display.
     */
    val ref: String? = null,
    val title: String = "",
    val notes: String = "",
    val durationMin: Int? = null,
    // ride
    val phases: List<RidePhase> = emptyList(),
    // strength
    val exercises: List<PlanExercise> = emptyList(),
    // sport: LIGHT, MODERATE or HARD, and the answers to its questions
    val effort: String? = null,
    val inputs: Map<String, String> = emptyMap(),
    // meal
    val meal: String? = null,
    val foods: List<PlanFood> = emptyList(),
    val kcal: Double? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
) {
    val kind: PlanItemType get() = PlanItemType.from(type)
}

enum class PlanItemType { RIDE, RUN, STRENGTH, /** A sport installed from a file. */ SPORT, CARDIO, MEAL, REST, NOTE;
    companion object {
        fun from(s: String): PlanItemType = entries.firstOrNull { it.name.equals(s.trim(), ignoreCase = true) } ?: NOTE
    }
}

@Serializable
@SerialName("app.fittrack.planner.RidePhase")
data class RidePhase(val minutes: Double = 5.0, val ftpPercent: Double = 50.0, val notes: String = "")

@Serializable
@SerialName("app.fittrack.planner.PlanExercise")
data class PlanExercise(
    val exerciseId: String = "",
    val name: String = "",
    val sets: Int = 3,
    val reps: Int? = null,
    val weightKg: Double? = null,
    val durationS: Int? = null,
    val restSeconds: Int = 90,
)

@Serializable
@SerialName("app.fittrack.planner.PlanFood")
data class PlanFood(
    val foodId: String? = null,
    val name: String = "",
    val grams: Double = 100.0,
    val kcal: Double? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
)

/**
 * Something the app can do with a planned item, offered by a plugin: the smart trainer
 * runs rides, the home gym runs routines, nutrition logs meals. The planner only asks the
 * model for item types whose plugin is installed, using that plugin's ids.
 */
data class PlannerCapability(
    val type: PlanItemType,
    /** One line on what the plugin does, for the model. */
    val description: String,
    /** Extra facts the model needs (e.g. "Rider FTP: 230 W"). */
    val facts: List<String> = emptyList(),
    /** Allowed ids with names, e.g. "bench_press_bb = Bench Press (Barbell)". */
    val vocabulary: List<String> = emptyList(),
)

/** Something the app can do with a planned item, supplied by the plugin that carries it out. */
data class PlanAction(val label: String, val primary: Boolean = false, val run: () -> String?)
