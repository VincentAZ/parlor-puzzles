package com.parlor.puzzles

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.parlor.core.game.*
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.PuzzleBoard
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RtlBoardInteractionTest {
    @get:Rule val compose = createComposeRule()
    private var board by mutableStateOf<BoardState?>(null)
    private fun show(initial: BoardState, puzzle: Puzzle) {
        board = initial
        compose.setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            ParlorTheme { Surface { Column(Modifier.size(360.dp, 640.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Start", Modifier.testTag("chrome-start"))
                    Text("End", Modifier.testTag("chrome-end"))
                }
                // The board takes the rest of the column, as it does under the play screen's header.
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    PuzzleBoard(requireNotNull(board), true, {
                        board = requireNotNull(engineFor(puzzle).apply(requireNotNull(board), it))
                    })
                }
            } } }
        } }
        assertTrue("Surrounding controls still follow RTL",
            compose.onNodeWithTag("chrome-start").fetchSemanticsNode().boundsInRoot.left >
                compose.onNodeWithTag("chrome-end").fetchSemanticsNode().boundsInRoot.left)
    }
    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    @Test fun rightwardTrafficDragMovesThePieceRightInAnRtlInterface() {
        show(TrafficJamBoard(pieces = listOf(TrafficPiece("A", 1, 2, 2, Axis.HORIZONTAL))), Puzzle.TRAFFIC_JAM)
        val piece = compose.onNodeWithTag("piece-A")
        val before = piece.fetchSemanticsNode().boundsInRoot
        piece.performTouchInput { down(center); moveBy(Offset(width * .2f, 0f)); moveBy(Offset(width * .3f, 0f)); up() }
        compose.runOnIdle { assertEquals(2, (board as TrafficJamBoard).pieces.single().x) }
        val after = piece.fetchSemanticsNode().boundsInRoot
        assertEquals("The model and visible horizontal movement agree", before.left + before.width / 2, after.left, 1f)
    }

    @Test fun tileCoordinatesAndHorizontalDragAgreeInAnRtlInterface() {
        show(TilesBoard(3, listOf(1, 2, 3, 4, 5, 6, 7, 0, 8)), Puzzle.SLIDING_TILES)
        val tile = compose.onNodeWithTag("tile-8")
        // The gap has no node of its own: column one's tile marks the left of the bottom row.
        val first = bounds("tile-7")
        val third = bounds("tile-8")
        assertEquals("Column three stays two cells to the right of column one", first.left + 2 * first.width, third.left, 1f)
        assertEquals(first.top, third.top, 1f)
        tile.performTouchInput { down(center); moveBy(Offset(-width * .3f, 0f)); moveBy(Offset(-width * .7f, 0f)); up() }
        compose.runOnIdle { assertTrue(TilesEngine.isGoal(requireNotNull(board))) }
        assertEquals("The tile comes to rest in column two", first.left + first.width, bounds("tile-8").left, 1f)
    }

    @Test fun hanoiPegsKeepTheirSpatialOrderForARealDragInRtl() {
        show(HanoiBoard(listOf(listOf(3, 2, 1), emptyList(), emptyList())), Puzzle.HANOI)
        val source = compose.onNodeWithTag("hanoi-peg-0")
        val destination = compose.onNodeWithTag("hanoi-peg-1")
        val dx = destination.fetchSemanticsNode().boundsInRoot.center.x - source.fetchSemanticsNode().boundsInRoot.center.x
        assertTrue("Peg two stays to the right of peg one", dx > 0)
        source.performTouchInput { down(center); moveBy(Offset(dx * .3f, 0f)); moveBy(Offset(dx * .7f, 0f)); up() }
        compose.runOnIdle { assertEquals(listOf(1), (board as HanoiBoard).pegs[1]) }
    }

    @Test fun trianglePegJumpUsesPhysicalDiagonalCoordinatesInRtl() {
        show(PegBoard(PegLayout.TRIANGLE, listOf(0, 6), 12), Puzzle.PEG_SOLITAIRE)
        val source = compose.onNodeWithTag("peg-0")
        val destination = compose.onNodeWithTag("peg-12")
        val distance = destination.fetchSemanticsNode().boundsInRoot.center - source.fetchSemanticsNode().boundsInRoot.center
        assertTrue(distance.x > 0 && distance.y > 0)
        source.performTouchInput { swipe(center, center + distance, durationMillis = 400) }
        compose.runOnIdle { assertTrue(PegEngine.isGoal(requireNotNull(board))) }
    }

    @Test fun riverTravellersKeepTheirLeftToRightOrderWhileCrossingInRtl() {
        show(CrossingBoard(CrossingScenario.BRIDGE,
            listOf(CrossingActor("A", CrossingRole.WALKER, minutes = 1), CrossingActor("B", CrossingRole.WALKER, minutes = 2)), 2), Puzzle.CROSSINGS)
        // The banks are now near (bottom) and far (top); travellers stand in model order, left to right.
        val nearA = bounds("actor-A")
        val nearB = bounds("actor-B")
        assertTrue("The first traveller stays to the left of the second", nearA.right <= nearB.left)
        compose.onNodeWithTag("actor-A").assert(hasContentDescription("Traveller A, 1 crossing minutes, near bank."))
        compose.onNodeWithTag("actor-A").performClick()
        compose.onNodeWithTag("actor-B").performClick()
        // Seated travellers cover the middle of the bridge; its arrow on the leading edge stays clear.
        compose.onNodeWithTag("cross-confirm").performTouchInput { click(Offset(width / 2f, 18.dp.toPx())) }
        compose.runOnIdle { assertTrue(CrossingEngine.isGoal(requireNotNull(board))) }
        compose.mainClock.advanceTimeBy(500) // The party walks across before stepping onto the far bank.
        compose.waitForIdle()
        val farA = bounds("actor-A")
        val farB = bounds("actor-B")
        compose.onNodeWithTag("actor-A").assert(hasContentDescription("Traveller A, 1 crossing minutes, far bank."))
        assertTrue("The far bank is above the near bank", farA.bottom <= nearA.top && farB.bottom <= nearB.top)
        assertEquals("Each traveller keeps its own column", nearA.left, farA.left, 1f)
        assertEquals(nearB.left, farB.left, 1f)
    }
}
