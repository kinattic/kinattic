package app.fittrack.plugin

/**
 * One piece of information a plugin can attach to a request to the AI planner, such as "Running:
 * workouts of the last 4 weeks". The person picks which ones go along and in what order; the
 * planner keeps that choice under [id], so a [key] must never change its meaning.
 *
 * A plugin only describes and renders its own information. It is never told what is sent or to whom.
 */
class PromptInfo(
    val pluginId: String,
    /** Letters, digits, "-" or "_"; unique within the plugin. */
    val key: String,
    /** Shown to the person in the list, translated. */
    val title: String,
    /** One line on what exactly would be sent, translated. */
    val description: String,
    /** Whether it goes along until the person chooses. Installed plugins always start switched off. */
    val onByDefault: Boolean = true,
    private val text: (records: List<Record>, nowEpochMs: Long) -> String?,
) {
    val id: String get() = "$pluginId/$key"

    /**
     * The text for the prompt, in English, with totals and recent entries rather than raw series.
     * Empty when there is nothing to tell yet. [records] must be live ones (retractions applied).
     * May read files, so call it off the main thread.
     */
    fun render(records: List<Record>, nowEpochMs: Long): String {
        val full = text(records, nowEpochMs).orEmpty().trim()
        return if (full.length <= MAX_CHARS) full else full.take(MAX_CHARS).substringBeforeLast('\n').trimEnd() + "\n(shortened)"
    }

    companion object {
        /** About 1,000 tokens. */
        const val MAX_CHARS = 4_000
    }
}
