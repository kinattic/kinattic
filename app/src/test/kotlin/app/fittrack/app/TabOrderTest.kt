package app.fittrack.app

import app.fittrack.app.ui.TabOrder
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Saved bottom tab order survives missing, unknown and duplicate names. */
@RunWith(RobolectricTestRunner::class)
class TabOrderTest {
    @Test
    fun emptyGivesDefaultOrder() {
        assertEquals(listOf(Tab.DASHBOARD, Tab.GYM, Tab.CYCLING, Tab.RUN, Tab.NUTRITION, Tab.WEIGH, Tab.HISTORY, Tab.PLANNER), Tab.entries.toList())
        assertEquals(Tab.entries.toList(), TabOrder.parse(null))
        assertEquals(Tab.entries.toList(), TabOrder.parse(""))
    }

    @Test
    fun savedOrderComesFirstAndNewTabsAreAppended() {
        val order = TabOrder.parse("DASHBOARD,NUTRITION,RUN,GONE,RUN")
        assertEquals(listOf(Tab.DASHBOARD, Tab.NUTRITION, Tab.RUN), order.take(3))
        assertEquals(Tab.entries.size, order.size)
        assertEquals(Tab.entries.toSet(), order.toSet())
    }

    @Test
    fun roundTripAndMove() {
        val moved = TabOrder.move(Tab.entries.toList(), Tab.entries.indexOf(Tab.NUTRITION), 1)
        assertEquals(Tab.NUTRITION, moved[1])
        assertEquals(Tab.DASHBOARD, moved[0])
        assertEquals(moved, TabOrder.parse(TabOrder.format(moved)))
        assertEquals(moved, TabOrder.move(moved, 0, 99))
    }

    @Test
    fun pagerWrapsAround() {
        val order = Tab.entries.toList()
        val start = app.fittrack.app.ui.TabPager.startPage(order, Tab.DASHBOARD)
        assertEquals(Tab.DASHBOARD, app.fittrack.app.ui.TabPager.tabAt(order, start))
        // One swipe left of the first tab is the last tab.
        assertEquals(order.last(), app.fittrack.app.ui.TabPager.tabAt(order, start - 1))
        assertEquals(Tab.DASHBOARD, app.fittrack.app.ui.TabPager.tabAt(order, start + order.size))
        // Tapping the last tab from the first goes one step left, not six right.
        assertEquals(start - 1, app.fittrack.app.ui.TabPager.pageFor(order, order.last(), start))
        assertEquals(start + 2, app.fittrack.app.ui.TabPager.pageFor(order, order[2], start))
    }
}
