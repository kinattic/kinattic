package app.fittrack.planner

import org.junit.Assert.assertEquals
import org.junit.Test

class PromptHistoryTest {
    @Test fun `keeps the newest 20, failed ones too, and settles unfinished ones`() {
        var list = emptyList<PromptEntry>()
        repeat(25) { list = PromptHistory.add(list, PromptEntry("p$it", "ask $it", Horizon.TODAY, it.toLong())) }
        assertEquals(20, list.size)
        assertEquals("p24", list.first().id)
        list = PromptHistory.update(list, "p24") { it.copy(outcome = PromptOutcome.FAILED, message = "rate limit") }
        assertEquals(PromptOutcome.FAILED, list.first().outcome)
        val settled = PromptHistory.settle(list)
        assertEquals(PromptOutcome.FAILED, settled.first().outcome)
        assertEquals(PromptOutcome.CANCELLED, settled[1].outcome)
    }
}
