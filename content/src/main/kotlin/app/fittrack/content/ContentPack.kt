package app.fittrack.content

import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** What went wrong with a pack file, worded for the user. */
class ContentException(message: String) : Exception(message)

/** Names of the lists a pack can hold, as written in the file. See docs/content-packs.md. */
object Sections {
    const val FOODS = "foods"
    const val EXERCISES = "exercises"
    const val ROUTINES = "routines"
    const val RIDE_WORKOUTS = "rideWorkouts"
    const val RUN_WORKOUTS = "runWorkouts"
    const val RUN_PLANS = "runPlans"
    const val ACTIVITIES = "activities"
    const val PLANS = "plans"
    /** Meals to log to the food diary (a day of eating, or a meal of a plan). */
    const val MEALS = "meals"
    /** App languages: each item names a language whose phrases are in the pack's `translations`. */
    const val LANGUAGES = "languages"
    /** How each sport reads the GPS: accuracy, auto-pause, split length. */
    const val TRACKING_RULES = "trackingRules"
    const val HEART_RATE_ZONES = "heartRateZones"
    /** Distances personal records are kept for. */
    const val RECORD_DISTANCES = "recordDistances"
    /** Models the AI planner offers, with their prices. */
    const val AI_MODELS = "aiModels"
    /** Example requests on the Plan tab. */
    const val PLAN_IDEAS = "planIdeas"
    /** Public GitHub repositories the free workout search looks in. */
    const val WORKOUT_SOURCES = "workoutSources"
    /** Food databases on the internet the free food search looks in. */
    const val FOOD_SOURCES = "foodSources"
    /** The same for exercises. */
    const val EXERCISE_SOURCES = "exerciseSources"

    val all = listOf(
        ROUTINES, RIDE_WORKOUTS, RUN_WORKOUTS, RUN_PLANS, PLANS, MEALS, EXERCISES, FOODS, ACTIVITIES, LANGUAGES,
        TRACKING_RULES, HEART_RATE_ZONES, RECORD_DISTANCES, AI_MODELS, PLAN_IDEAS, WORKOUT_SOURCES, FOOD_SOURCES, EXERCISE_SOURCES,
    )
}

/**
 * A content pack: trainings, exercises, foods and so on as plain JSON. The same format is used for
 * the packs that ship with the app, packs installed from a file and single items people share
 * (`.fittrack` files). Full description in docs/content-packs.md.
 */
@Serializable
data class ContentPack(
    val format: String = FORMAT,
    val formatVersion: Int = FORMAT_VERSION,
    val id: String,
    val version: Int = 1,
    val name: String,
    val description: String = "",
    val author: String = "",
    val license: String = "",
    val licenseUrl: String = "",
    val attribution: String = "",
    /** Section name (see [Sections]) to its items. Sections this version does not know are kept but ignored. */
    val content: Map<String, List<JsonObject>> = emptyMap(),
    /** Language tag ("es-419", "de") to English text -> translation, for any text in the pack. */
    val translations: Map<String, Map<String, String>> = emptyMap(),
) {
    /** [text] in the app's language: the pack's own translation first, then the app's table, else as written. */
    fun text(text: String): String = translations[I18n.activeTag]?.get(text)?.takeIf { it.isNotEmpty() } ?: tr(text)

    val counts: Map<String, Int> get() = content.mapValues { it.value.size }

    companion object {
        const val FORMAT = "fittrack-pack"
        const val FORMAT_VERSION = 1
        const val MAX_BYTES = 5 * 1024 * 1024
        const val EXTENSION = "fittrack"

        private val idPattern = Regex("[a-z0-9][a-z0-9._-]{0,79}")
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /** Reads and checks a pack file. Throws [ContentException] with a message for the user. */
        fun parse(text: String): ContentPack {
            val notOurs = tr("This is not a KinAttic content file.")
            val root = runCatching { json.parseToJsonElement(text.removePrefix("\uFEFF")) as JsonObject }.getOrNull() ?: throw ContentException(notOurs)
            if (runCatching { root["format"]?.jsonPrimitive?.contentOrNull }.getOrNull() != FORMAT) throw ContentException(notOurs)
            val v = runCatching { root["formatVersion"]?.jsonPrimitive?.intOrNull }.getOrNull() ?: 1
            if (v > FORMAT_VERSION) throw ContentException(tr("This file was made for a newer version of KinAttic. Update the app first."))
            val pack = runCatching { json.decodeFromJsonElement(serializer(), root) }.getOrNull()
                ?: throw ContentException(tr("This content file is damaged or incomplete."))
            // The id becomes a file name, so only plain characters are allowed.
            if (!idPattern.matches(pack.id) || pack.version < 1 || pack.name.isBlank()) throw ContentException(tr("This content file is damaged or incomplete."))
            return pack
        }

        fun encode(pack: ContentPack): String = json.encodeToString(serializer(), pack)
    }
}
