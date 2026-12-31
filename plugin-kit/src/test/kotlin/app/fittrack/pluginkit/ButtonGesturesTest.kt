package app.fittrack.pluginkit

import app.fittrack.plugin.ButtonEvent
import app.fittrack.plugin.ButtonGestures
import app.fittrack.plugin.Gesture
import org.junit.Assert.assertEquals
import org.junit.Test

class ButtonGesturesTest {
    /** A clock that only moves when told, and the tasks waiting on it. */
    private class Clock {
        var now = 0L
        private val tasks = ArrayList<Pair<Long, () -> Unit>>()
        fun schedule(ms: Long, task: () -> Unit): () -> Unit { val t = (now + ms) to task; tasks += t; return { tasks.remove(t) } }
        fun pass(ms: Long) {
            val until = now + ms
            while (true) {
                val next = tasks.filter { it.first <= until }.minByOrNull { it.first } ?: break
                tasks.remove(next); now = next.first; next.second()
            }
            now = until
        }
    }

    private fun gestures(needs: Set<Gesture>, clock: Clock, out: MutableList<String>) =
        ButtonGestures({ needs }, clock::schedule) { b, g -> out += "$b ${g.name} at ${clock.now}" }

    @Test fun `with only a press linked it fires as the button goes down`() {
        val c = Clock(); val out = ArrayList<String>()
        val g = gestures(setOf(Gesture.PRESS), c, out)
        g.down("Y"); assertEquals(listOf("Y PRESS at 0"), out)
        c.pass(2_000); g.up("Y")
        assertEquals("holding it is still one press", 1, out.size)
    }

    @Test fun `a long press fires once it is held long enough, a short one on letting go`() {
        val c = Clock(); val out = ArrayList<String>()
        val g = gestures(setOf(Gesture.PRESS, Gesture.LONG), c, out)
        g.down("A"); c.pass(200); g.up("A")
        g.down("A"); c.pass(1_000); g.up("A")
        assertEquals(listOf("A PRESS at 200", "A LONG at 800"), out)
    }

    @Test fun `two quick presses are a double press, one waits to be sure`() {
        val c = Clock(); val out = ArrayList<String>()
        val g = gestures(setOf(Gesture.PRESS, Gesture.DOUBLE), c, out)
        g.tap("B"); c.pass(100); g.tap("B")
        c.pass(1_000)
        g.tap("B"); c.pass(1_000)
        assertEquals(listOf("B DOUBLE at 100", "B PRESS at 1450"), out)
    }

    @Test fun `a press waiting for its second half is not lost to a long press`() {
        val c = Clock(); val out = ArrayList<String>()
        val g = gestures(Gesture.entries.toSet(), c, out)
        g.tap("Z"); c.pass(100); g.down("Z"); c.pass(700); g.up("Z")
        assertEquals(listOf("Z PRESS at 350", "Z LONG at 700"), out)
    }

    @Test fun `event keys are read back`() {
        assertEquals(Triple("installed.zwift-click-v2", "+", Gesture.DOUBLE), ButtonEvent.parse(ButtonEvent.key("installed.zwift-click-v2", "+", Gesture.DOUBLE)))
        assertEquals(null, ButtonEvent.parse("nonsense"))
    }
}
