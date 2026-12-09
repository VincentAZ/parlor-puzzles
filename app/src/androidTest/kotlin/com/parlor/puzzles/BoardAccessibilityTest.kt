package com.parlor.puzzles

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.parlor.core.game.TrafficJamEngine
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.PuzzleBoard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BoardAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun compactBoardAtDoubleFontSizeFitsItsSpaceAndProvidesAccessibleMoves() {
        var board by mutableStateOf(TrafficJamBoard(pieces = listOf(
            TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL), TrafficPiece("B", 2, 0, 3, Axis.VERTICAL),
        )))
        compose.setContent {
            ParlorTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                    Box(Modifier.size(280.dp, 420.dp).testTag("board-space")) {
                        PuzzleBoard(board, true, { board = TrafficJamEngine.apply(board, it) as TrafficJamBoard })
                    }
                }
            }
        }
        // The magnifier is gone: the whole six-by-six board is described and laid out inside its space.
        val space = compose.onNodeWithTag("board-space").fetchSemanticsNode().boundsInRoot
        val grid = compose.onNodeWithContentDescription("Traffic Jam board, six rows and six columns. Exit on the right of row three.")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("The board never outgrows a narrow space", grid.left >= space.left && grid.right <= space.right &&
            grid.top >= space.top && grid.bottom <= space.bottom)
        assertEquals("Six square cells", grid.width, grid.height, 1f)
        val cell = grid.width / 6
        val a = compose.onNodeWithContentDescription("Piece A, horizontal, row 3, column 1, length 2").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val b = compose.onNodeWithContentDescription("Piece B, vertical, row 1, column 3, length 3").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertEquals(grid.left, a.left, 1f); assertEquals(grid.top + 2 * cell, a.top, 1f)
        assertEquals(2 * cell, a.width, 1f); assertEquals(cell, a.height, 1f)
        assertEquals(grid.left + 2 * cell, b.left, 1f); assertEquals(grid.top, b.top, 1f)
        assertEquals(cell, b.width, 1f); assertEquals(3 * cell, b.height, 1f)
        // Without dragging, the same two moves are offered as accessibility actions.
        val blocked = compose.onNodeWithTag("piece-A").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertTrue("The way out is closed while B stands in row three", blocked.none { it.label == "Slide piece A through the exit" })
        val actions = compose.onNodeWithTag("piece-B").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { assertTrue(actions.first { it.label == "Move piece B to row 4" }.action()) }
        compose.runOnIdle { assertEquals(3, board.pieces.single { it.id == "B" }.y) }
        compose.onNodeWithContentDescription("Piece B, vertical, row 4, column 3, length 3").assertIsDisplayed()
        val exit = compose.onNodeWithTag("piece-A").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { assertTrue(exit.first { it.label == "Slide piece A through the exit" }.action()) }
        compose.runOnIdle { assertTrue(TrafficJamEngine.isGoal(board)) }
    }
}
