package app.fittrack.planner

import kotlinx.serialization.Serializable

/** How a request from the Plan tab ended. */
enum class PromptOutcome { WAITING, DONE, FAILED, CANCELLED }

/** One request the person sent from the Plan tab, kept whether or not it worked. */
@Serializable
data class PromptEntry(
    val id: String,
    val text: String,
    val horizon: Horizon,
    val epochMs: Long,
    val outcome: PromptOutcome = PromptOutcome.WAITING,
    /** Why it failed, as shown to the person. */
    val message: String? = null,
    /** The plan it produced. */
    val planId: String? = null,
    /** Names of the files that went with it. The files themselves are not kept. */
    val files: List<String> = emptyList(),
)

/** The last [MAX] requests, newest first. */
object PromptHistory {
    const val MAX = 20

    fun add(list: List<PromptEntry>, entry: PromptEntry): List<PromptEntry> = (listOf(entry) + list.filter { it.id != entry.id }).take(MAX)

    fun update(list: List<PromptEntry>, id: String, change: (PromptEntry) -> PromptEntry): List<PromptEntry> =
        list.map { if (it.id == id) change(it) else it }

    /** After a restart nothing is still waiting: an unfinished request was cut off. */
    fun settle(list: List<PromptEntry>): List<PromptEntry> =
        list.map { if (it.outcome == PromptOutcome.WAITING) it.copy(outcome = PromptOutcome.CANCELLED) else it }
}
