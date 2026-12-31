package app.fittrack.planner

import app.fittrack.content.Sections
import app.fittrack.content.typedSection
import kotlinx.serialization.Serializable

/** How a provider lets an app sign in. None of the big providers offers account passwords to third-party apps. */
enum class AuthKind {
    /** A secret key the person creates on the provider's console and pastes in. */
    API_KEY,
}

/**
 * A model the settings screen offers, with list prices in USD per million tokens. The `aiModels`
 * section holds them, so a file can add a new model or correct a price without an app update.
 * Where requests go is not in the file: a shared one must never be able to send a key elsewhere.
 */
@Serializable
data class ModelOption(
    val id: String,
    val provider: ProviderId,
    val label: String = id,
    val inputPerMTok: Double,
    val outputPerMTok: Double,
    /** Used until the person picks another model. */
    val default: Boolean = false,
) {
    init { require(inputPerMTok > 0 && outputPerMTok > 0 && id.length <= 120) }

    companion object {
        val section = typedSection(Sections.AI_MODELS, serializer(), ModelOption::id)
    }
}

enum class ProviderId(
    val label: String,
    /** Where the person creates a key. */
    val keyConsoleUrl: String,
    val auth: Set<AuthKind>,
    /** What a key looks like, for a hint in the text field. */
    val keyHint: String,
) {
    ANTHROPIC(
        label = "Anthropic (Claude)",
        keyConsoleUrl = "https://platform.claude.com/settings/keys",
        auth = setOf(AuthKind.API_KEY),
        keyHint = "sk-ant-…",
    ),
    OPENAI(
        label = "OpenAI (GPT)",
        keyConsoleUrl = "https://platform.openai.com/api-keys",
        auth = setOf(AuthKind.API_KEY),
        keyHint = "sk-…",
    ),
    GEMINI(
        label = "Google (Gemini)",
        keyConsoleUrl = "https://aistudio.google.com/apikey",
        auth = setOf(AuthKind.API_KEY),
        keyHint = "AIza…",
    ),
    OPENROUTER(
        label = "OpenRouter (many models)",
        keyConsoleUrl = "https://openrouter.ai/settings/keys",
        auth = setOf(AuthKind.API_KEY),
        keyHint = "sk-or-…",
    );

    /** The company alone, for running text. */
    val shortLabel: String get() = label.substringBefore(" (")

    /** What the settings screen offers: models of every file that is on, or the ones that come with the app when there are none. */
    val models: List<ModelOption>
        get() = ModelOption.section.items.filter { it.provider == this }.map { option(it.id) ?: it }.ifEmpty { ModelOption.section.inUse { it.provider == this } }

    val defaultModel: String get() = (ModelOption.section.inUse { it.provider == this && it.default }.firstOrNull() ?: models.first()).id

    fun option(modelId: String): ModelOption? = ModelOption.section.inUse { it.provider == this && it.id == modelId }.firstOrNull()
}
