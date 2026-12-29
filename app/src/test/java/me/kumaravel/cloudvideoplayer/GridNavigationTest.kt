package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.ui.GridDirection
import me.kumaravel.cloudvideoplayer.ui.GridNavTarget
import me.kumaravel.cloudvideoplayer.ui.resolveGridTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GridNavigationTest {

    // 4-column grid with 10 items:
    // Row 0: [0, 1, 2, 3]
    // Row 1: [4, 5, 6, 7]
    // Row 2: [8, 9]

    @Test
    fun rightWrapsFromEndOfFirstRowToStartOfFirstRow() {
        assertEquals(
            GridNavTarget.Item(0),
            resolveGridTarget(3, itemCount = 10, columnCount = 4, GridDirection.RIGHT)
        )
    }

    @Test
    fun rightMovesWithinRow() {
        assertEquals(
            GridNavTarget.Item(1),
            resolveGridTarget(0, itemCount = 10, columnCount = 4, GridDirection.RIGHT)
        )
        assertEquals(
            GridNavTarget.Item(6),
            resolveGridTarget(5, itemCount = 10, columnCount = 4, GridDirection.RIGHT)
        )
    }

    @Test
    fun rightWrapsOnPartialLastRow() {
        assertEquals(
            GridNavTarget.Item(8),
            resolveGridTarget(9, itemCount = 10, columnCount = 4, GridDirection.RIGHT)
        )
    }

    @Test
    fun leftWrapsFromStartOfRowToEndOfRow() {
        assertEquals(
            GridNavTarget.Item(3),
            resolveGridTarget(0, itemCount = 10, columnCount = 4, GridDirection.LEFT)
        )
        assertEquals(
            GridNavTarget.Item(9),
            resolveGridTarget(8, itemCount = 10, columnCount = 4, GridDirection.LEFT)
        )
    }

    @Test
    fun downMovesWithinGridAndExitsToTopBarFromBottom() {
        assertEquals(
            GridNavTarget.Item(4),
            resolveGridTarget(0, itemCount = 10, columnCount = 4, GridDirection.DOWN)
        )
        // Last row exits to top bar (Refresh)
        assertEquals(
            GridNavTarget.TopBar,
            resolveGridTarget(8, itemCount = 10, columnCount = 4, GridDirection.DOWN)
        )
        assertEquals(
            GridNavTarget.TopBar,
            resolveGridTarget(9, itemCount = 10, columnCount = 4, GridDirection.DOWN)
        )
        // Column 2 has no item in row 2, so row 1 col 2 (6) also exits to top bar
        assertEquals(
            GridNavTarget.TopBar,
            resolveGridTarget(6, itemCount = 10, columnCount = 4, GridDirection.DOWN)
        )
    }

    @Test
    fun upMovesWithinGridAndExitsToTopBarFromFirstRow() {
        assertEquals(
            GridNavTarget.Item(4),
            resolveGridTarget(8, itemCount = 10, columnCount = 4, GridDirection.UP)
        )
        assertEquals(
            GridNavTarget.Item(0),
            resolveGridTarget(4, itemCount = 10, columnCount = 4, GridDirection.UP)
        )
        // First row exits to top bar (Refresh)
        assertEquals(
            GridNavTarget.TopBar,
            resolveGridTarget(0, itemCount = 10, columnCount = 4, GridDirection.UP)
        )
        assertEquals(
            GridNavTarget.TopBar,
            resolveGridTarget(3, itemCount = 10, columnCount = 4, GridDirection.UP)
        )
    }

    @Test
    fun singleItemRowAndColumnBehavior() {
        assertEquals(
            GridNavTarget.Item(0),
            resolveGridTarget(0, itemCount = 1, columnCount = 4, GridDirection.RIGHT)
        )
        assertEquals(
            GridNavTarget.Item(0),
            resolveGridTarget(0, itemCount = 1, columnCount = 4, GridDirection.LEFT)
        )
        assertEquals(
            GridNavTarget.TopBar,
            resolveGridTarget(0, itemCount = 1, columnCount = 4, GridDirection.UP)
        )
        assertEquals(
            GridNavTarget.TopBar,
            resolveGridTarget(0, itemCount = 1, columnCount = 4, GridDirection.DOWN)
        )
    }

    @Test
    fun invalidInputsReturnNull() {
        assertNull(resolveGridTarget(0, itemCount = 0, columnCount = 4, GridDirection.RIGHT))
        assertNull(resolveGridTarget(0, itemCount = 5, columnCount = 0, GridDirection.RIGHT))
        assertNull(resolveGridTarget(5, itemCount = 5, columnCount = 4, GridDirection.RIGHT))
    }
}
