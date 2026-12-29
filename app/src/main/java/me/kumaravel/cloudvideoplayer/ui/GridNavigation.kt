package me.kumaravel.cloudvideoplayer.ui

enum class GridDirection {
    LEFT,
    RIGHT,
    UP,
    DOWN
}

sealed class GridNavTarget {
    data class Item(val index: Int) : GridNavTarget()
    data object TopBar : GridNavTarget()
}

/**
 * Resolves the target for D-pad navigation in a fixed-column grid:
 * - RIGHT at the end of a row wraps to the first item in that row.
 * - LEFT at the start of a row wraps to the last item in that row.
 * - UP from the top row moves focus to the top bar (Refresh / Settings).
 * - DOWN when there is no item below moves focus to the top bar (Refresh / Settings).
 */
fun resolveGridTarget(
    currentIndex: Int,
    itemCount: Int,
    columnCount: Int,
    direction: GridDirection
): GridNavTarget? {
    if (itemCount <= 0 || columnCount <= 0 || currentIndex !in 0 until itemCount) {
        return null
    }

    val row = currentIndex / columnCount
    val rowStart = row * columnCount
    val rowEnd = minOf(rowStart + columnCount - 1, itemCount - 1)

    return when (direction) {
        GridDirection.RIGHT -> {
            GridNavTarget.Item(if (currentIndex >= rowEnd) rowStart else currentIndex + 1)
        }
        GridDirection.LEFT -> {
            GridNavTarget.Item(if (currentIndex <= rowStart) rowEnd else currentIndex - 1)
        }
        GridDirection.DOWN -> {
            val below = currentIndex + columnCount
            if (below < itemCount) GridNavTarget.Item(below) else GridNavTarget.TopBar
        }
        GridDirection.UP -> {
            if (row > 0) GridNavTarget.Item(currentIndex - columnCount) else GridNavTarget.TopBar
        }
    }
}
