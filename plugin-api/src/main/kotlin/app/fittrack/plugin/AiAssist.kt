package app.fittrack.plugin

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject

/**
 * The host's AI provider (the one connected for the AI planner), offered to plugins so any
 * "add new" screen can fill itself from a short description: a food, an exercise, a routine,
 * a ride workout. The plugin says what it wants and the JSON shape; the host picks the provider
 * and model, searches the web where the provider can, applies the spending limits and records
 * the cost. Plugins parse the JSON themselves and let the person review it before saving.
 */
interface AiAssist {
    /** True when a provider is connected, so the import box can work. */
    val ready: StateFlow<Boolean>

    /** Suspends until the provider answers. Never throws for provider or network errors. */
    suspend fun lookup(request: AiLookup): AiLookupResult
}

data class AiLookup(
    /** What to find, e.g. "nutrition facts of one food or packaged product". */
    val task: String,
    /** What the person typed. */
    val query: String,
    /** The JSON object to reply with, as an example with field notes. */
    val replyShape: String,
    /** Extra rules: allowed values, units, how to fill gaps. */
    val rules: List<String> = emptyList(),
    /** Ask the provider to search the web first when it can (real product labels, published programs). */
    val webSearch: Boolean = true,
    /** Output ceiling for this lookup; the planner's own limit still applies if lower. */
    val maxOutputTokens: Int = 4_000,
    /** Photos and files the person added; with these, [query] may be blank. */
    val attachments: List<AiAttachment> = emptyList(),
)

sealed interface AiLookupResult {
    data class Found(
        val json: JsonObject,
        /** Estimated cost of the request in USD. */
        val costUsd: Double,
        /** Whether the provider searched the web for this answer. */
        val searchedWeb: Boolean,
        /** e.g. "Claude Opus 5.5" for a caption. */
        val model: String,
    ) : AiLookupResult

    data class Failed(val message: String) : AiLookupResult
}
