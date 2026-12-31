package app.fittrack.planner

import app.fittrack.content.Sections
import app.fittrack.content.typedSection
import kotlinx.serialization.Serializable

/** An example request on the Plan tab: one tap fills in the text and how far ahead to plan. */
@Serializable
data class PlanIdea(val id: String, val text: String, val horizon: Horizon) {
    companion object {
        val section = typedSection(Sections.PLAN_IDEAS, serializer(), PlanIdea::id) { idea, pack -> idea.copy(text = pack.text(idea.text)) }
    }
}
