package app.fittrack.app

import app.fittrack.ui.chipRows
import app.fittrack.ui.toggled
import org.junit.Assert.assertEquals
import org.junit.Test

/** Chips that don't fit on one row share two rows that scroll sideways (ChipRows' default). */
class ChipRowsTest {
    @Test fun chipsThatFitStayOnOneRow() = assertEquals(listOf(listOf(0, 1, 2)), chipRows(listOf(30, 30, 30), 10, 200, 2))

    @Test fun chipsThatFitOnTwoRowsWrap() = assertEquals(listOf(listOf(0, 1), listOf(2, 3)), chipRows(List(4) { 90 }, 10, 200, 2))

    @Test fun moreChipsStayOnTwoRowsThatScroll() {
        val rows = chipRows(List(21) { 90 }, 10, 200, 2)
        assertEquals(2, rows.size)
        assertEquals((0 until 21).toList(), rows.flatten())
        // About the same length each.
        assert(rows.maxOf { it.size } - rows.minOf { it.size } <= 1) { rows.toString() }
    }

    @Test fun aChipGoesOnAndOff() {
        assertEquals(setOf("a", "b"), setOf("a").toggled("b"))
        assertEquals(setOf("a"), setOf("a", "b").toggled("b"))
    }
}
