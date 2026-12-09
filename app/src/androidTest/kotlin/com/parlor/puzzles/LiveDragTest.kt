package com.parlor.puzzles

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.parlor.core.game.*
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.PuzzleBoard
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LiveDragTest {
    @get:Rule val compose = createComposeRule()
    private var board by mutableStateOf<BoardState?>(null)
    private var enabled by mutableStateOf(true)
    private var moves = 0
    private var refusals = 0

    /** A board fills its parent, so it is hosted in a fixed phone-sized box. */
    private fun show(initial: BoardState, engine: PuzzleEngine, reduced: Boolean = false) {
        board = initial
        compose.setContent {
            ParlorTheme { Surface { Box(Modifier.size(360.dp, 640.dp)) {
                PuzzleBoard(requireNotNull(board), enabled, {
                    board = requireNotNull(engine.apply(requireNotNull(board), it)); moves++
                }, onIllegal = { refusals++ }, reduceMotion = reduced)
            } } }
        }
    }
    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    @Test fun trafficMovesBeforeReleaseAndCommitsOnlyOnce() {
        show(TrafficJamBoard(pieces=listOf(TrafficPiece("A",0,2,2,Axis.HORIZONTAL))), TrafficJamEngine)
        val start = bounds("piece-A")
        compose.onNodeWithTag("piece-A").performTouchInput { down(center); moveBy(Offset(start.width * .65f, 0f)) }
        compose.waitForIdle()
        assertTrue(bounds("piece-A").left > start.left + start.width * .3f)
        compose.runOnIdle { assertEquals(0,moves) }
        compose.onNodeWithTag("piece-A").performTouchInput { up() }
        compose.runOnIdle { assertEquals(1,moves); assertEquals(1,(board as TrafficJamBoard).pieces.single().x) }
        assertEquals("The released piece settles on the committed cell", start.left + start.width / 2, bounds("piece-A").left, 1f)
    }

    @Test fun trafficStopsAtBlockersAndCancelDoesNotCommit() {
        show(TrafficJamBoard(pieces=listOf(TrafficPiece("A",0,2,2,Axis.HORIZONTAL), TrafficPiece("B",3,1,2,Axis.VERTICAL))), TrafficJamEngine)
        val start = bounds("piece-A")
        compose.onNodeWithTag("piece-A").performTouchInput { down(center); moveBy(Offset(start.width*2,0f)) }
        compose.waitForIdle()
        assertEquals(start.left+start.width/2,bounds("piece-A").left,1f)
        compose.onNodeWithTag("piece-A").performTouchInput { cancel() }
        compose.waitForIdle()
        assertEquals(start.left,bounds("piece-A").left,1f)
        compose.runOnIdle { assertEquals(0,moves) }
    }

    @Test fun landingMarkerStaysOnTheDisplayedStopThroughSmallReversals() {
        show(TrafficJamBoard(pieces = listOf(TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL))), TrafficJamEngine)
        val piece = compose.onNodeWithTag("piece-A")
        val start = bounds("piece-A")
        val cell = start.width / 2
        piece.performTouchInput { down(center); moveBy(Offset(1.65f * cell, 0f)) }
        compose.waitForIdle()
        assertEquals(start.left + 2 * cell, bounds("slide-landing").left, 2f)
        piece.performTouchInput { moveBy(Offset(-.18f * cell, 0f)) }
        compose.waitForIdle()
        assertEquals(start.left + 2 * cell, bounds("slide-landing").left, 2f)
        piece.performTouchInput { up() }
        compose.onNodeWithTag("slide-landing").assertDoesNotExist()
        compose.runOnIdle { assertEquals(2, (board as TrafficJamBoard).pieces.single().x); assertEquals(1, moves) }
    }

    @Test fun clearTrafficExitCanBeReachedWithTheFingerInsideTheBoard() {
        show(TrafficJamBoard(pieces = listOf(TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL))), TrafficJamEngine)
        val piece = compose.onNodeWithTag("piece-A")
        val start = bounds("piece-A")
        val cell = start.width / 2
        // The finger stops 5.35 cells along a six-cell row; the block only has to cross the opening.
        piece.performTouchInput { down(center); moveBy(Offset(4.35f * cell, 0f)) }
        compose.waitForIdle()
        assertEquals(start.left + 4.35f * cell, bounds("piece-A").left, 2f)
        // A block on its way out has no resting place on the board, so no landing ghost is drawn.
        compose.onNodeWithTag("slide-landing").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, moves) }
        piece.performTouchInput { up() }
        compose.runOnIdle { assertTrue(TrafficJamEngine.isGoal(requireNotNull(board))); assertEquals(1, moves) }
    }

    @Test fun blockCanBackOutOfTheExitPreviewBeforeRelease() {
        show(BlockEscapeBoard(blocks = listOf(EscapeBlock("A", 1, 2, 2, 2))), BlockEscapeEngine)
        val piece = compose.onNodeWithTag("block-A")
        val start = bounds("block-A")
        val cell = start.height / 2
        piece.performTouchInput { down(center); moveBy(Offset(0f, 1.35f * cell)) }
        compose.waitForIdle()
        // Past the opening the block is leaving: no landing ghost while the exit is previewed.
        compose.onNodeWithTag("slide-landing").assertDoesNotExist()
        piece.performTouchInput { moveBy(Offset(0f, -.32f * cell)) }
        compose.waitForIdle()
        assertEquals("Backing out previews the last row inside the tray", start.top + cell, bounds("slide-landing").top, 2f)
        piece.performTouchInput { up() }
        compose.runOnIdle { assertEquals(3, (board as BlockEscapeBoard).blocks.single().y); assertEquals(1, moves) }
    }

    @Test fun blockCanExitWithAShortOutwardDragAtTheOpening() {
        show(BlockEscapeBoard(blocks = listOf(EscapeBlock("A", 1, 3, 2, 2))), BlockEscapeEngine)
        val piece = compose.onNodeWithTag("block-A")
        val cell = bounds("block-A").height / 2
        piece.performTouchInput { down(center); moveBy(Offset(0f, .35f * cell)); up() }
        compose.runOnIdle { assertTrue(BlockEscapeEngine.isGoal(requireNotNull(board))); assertEquals(1, moves) }
    }

    @Test fun trafficReversesImmediatelyAfterPushingPastABlocker() {
        show(TrafficJamBoard(pieces = listOf(
            TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL), TrafficPiece("B", 3, 1, 2, Axis.VERTICAL),
        )), TrafficJamEngine)
        val piece = compose.onNodeWithTag("piece-A")
        val origin = bounds("piece-A").left
        val cell = bounds("piece-A").width / 2
        piece.performTouchInput { down(center); moveBy(Offset(2.3f * cell, 0f)) }
        compose.waitForIdle()
        assertEquals(origin + cell, bounds("piece-A").left, 2f)
        piece.performTouchInput { moveBy(Offset(-.8f * cell, 0f)) }
        compose.waitForIdle()
        assertEquals(origin + .2f * cell, bounds("piece-A").left, 2f)
        piece.performTouchInput { up() }
        compose.runOnIdle { assertEquals(0, moves) }
    }

    @Test fun reducedMotionKeepsTrackingAndSnapsToTheLandingOnRelease() {
        show(TrafficJamBoard(pieces = listOf(TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL))), TrafficJamEngine, reduced = true)
        val start = bounds("piece-A")
        val cell = start.width / 2
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("piece-A").performTouchInput { down(center); moveBy(Offset(2.6f * cell, 0f)) }
        compose.mainClock.advanceTimeByFrame()
        assertEquals("The finger still carries the piece", start.left + 2.6f * cell, bounds("piece-A").left, 2f)
        compose.onNodeWithTag("piece-A").performTouchInput { up() }
        compose.mainClock.advanceTimeByFrame()
        assertEquals("No settling animation follows the release", start.left + 3 * cell, bounds("piece-A").left, 1f)
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertEquals(1, moves); assertEquals(3, (board as TrafficJamBoard).pieces.single().x) }
    }

    @Test fun touchingASecondPieceCancelsTheSlide() {
        show(TrafficJamBoard(pieces = listOf(
            TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL),
            TrafficPiece("B", 3, 0, 2, Axis.VERTICAL),
        )), TrafficJamEngine)
        val start = bounds("piece-A")
        val other = bounds("piece-B")
        val origin = compose.onRoot().fetchSemanticsNode().boundsInRoot.topLeft
        compose.onRoot().performTouchInput {
            down(0, start.center - origin)
            moveBy(0, Offset(start.width * .6f, 0f))
            down(1, other.center - origin)
            up(1)
            up(0)
        }
        compose.waitForIdle()
        assertEquals(start.left, bounds("piece-A").left, 1f)
        assertEquals(other.top, bounds("piece-B").top, 1f)
        compose.runOnIdle { assertEquals(0, moves) }
    }

    @Test fun aShortDiagonalTileDragSlidesAlongItsLegalAxis() {
        show(TilesBoard(3, listOf(1,2,3,4,0,6,7,5,8), TileArt.NUMBERS), TilesEngine)
        val tile = bounds("tile-5")
        compose.onNodeWithTag("tile-5").performTouchInput {
            down(center)
            moveBy(Offset(tile.width * .6f, -tile.height * .45f))
            up()
        }
        compose.runOnIdle { assertEquals(1, moves); assertEquals(5, (board as TilesBoard).tiles[4]) }
    }

    @Test fun tileFollowsFingerAndMarksOnlyTheGapAsItsLanding() {
        show(TilesBoard(3,listOf(1,2,3,4,0,6,7,5,8),TileArt.GARDEN),TilesEngine)
        val start=bounds("tile-5")
        compose.onNodeWithTag("slide-landing").assertDoesNotExist()
        compose.onNodeWithTag("tile-5").performTouchInput { down(center); moveBy(Offset(0f,-start.height*.85f)) }
        compose.waitForIdle()
        val held=bounds("tile-5")
        assertEquals(start.top-start.height*.85f,held.top,2f)
        assertEquals("A tile slides only along the gap's axis",start.left,held.left,1f)
        // The landing ghost replaces the old selected-gap highlight: one marker, on the empty square.
        compose.onAllNodesWithTag("slide-landing").assertCountEquals(1)
        val landing=bounds("slide-landing")
        assertEquals(start.top-start.height,landing.top,1f)
        assertEquals(start.left,landing.left,1f)
        assertEquals(start.width,landing.width,1f)
        compose.runOnIdle { assertEquals(0,moves) }
        compose.onNodeWithTag("tile-5").performTouchInput { up() }
        compose.runOnIdle { assertEquals(1,moves); assertEquals(5,(board as TilesBoard).tiles[4]) }
        compose.onNodeWithTag("slide-landing").assertDoesNotExist()
    }

    @Test fun draggingABlockByItsCornerMovesTheWholeBlock() {
        show(BlockEscapeBoard(blocks=listOf(EscapeBlock("A",1,0,2,2))),BlockEscapeEngine)
        val start=bounds("block-A")
        val cell=start.height/2
        // Every cell of a block belongs to one piece: grab the top-right cell, not the centre.
        compose.onNodeWithTag("block-A").performTouchInput { down(Offset(width*.75f,height*.25f)); moveBy(Offset(0f,cell*.85f)) }
        compose.waitForIdle()
        val held=bounds("block-A")
        assertEquals(start.top+cell*.85f,held.top,2f)
        assertEquals(start.left,held.left,1f)
        assertEquals(start.size,held.size)
        compose.onNodeWithTag("block-A").performTouchInput { up() }
        compose.runOnIdle { assertEquals(1,moves); assertEquals(1,(board as BlockEscapeBoard).blocks.single().y) }
    }

    @Test fun aTrafficExitKeepsTheGestureAliveOutsideTheBoard() {
        show(TrafficJamBoard(pieces=listOf(TrafficPiece("A",4,2,2,Axis.HORIZONTAL))),TrafficJamEngine)
        val start=bounds("piece-A")
        compose.onNodeWithTag("piece-A").performTouchInput { down(Offset(4f,center.y)); moveBy(Offset(start.width*1.4f,0f)) }
        compose.waitForIdle()
        compose.onNodeWithTag("piece-A").performTouchInput { up() }
        compose.runOnIdle { assertEquals(1,moves); assertTrue(TrafficJamEngine.isGoal(requireNotNull(board))) }
    }

    @Test fun severalDragEventsContinueTrackingWithoutAJumpOrExtraMove() {
        show(TrafficJamBoard(pieces=listOf(TrafficPiece("A",0,2,2,Axis.HORIZONTAL))),TrafficJamEngine)
        val start=bounds("piece-A")
        compose.onNodeWithTag("piece-A").performTouchInput { down(center); moveBy(Offset(start.width*.3f,0f)) }
        compose.waitForIdle()
        val first=bounds("piece-A")
        compose.onNodeWithTag("piece-A").performTouchInput { moveBy(Offset(start.width*.3f,0f)) }
        compose.waitForIdle()
        assertEquals(first.left+start.width*.3f,bounds("piece-A").left,2f)
        compose.runOnIdle { assertEquals(0,moves) }
        compose.onNodeWithTag("piece-A").performTouchInput { up() }
        compose.runOnIdle { assertEquals(1,moves) }
    }

    @Test fun hanoiSeatsTheDiskOnThePegUnderTheReleasingFinger() {
        show(HanoiBoard(listOf(listOf(3,2,1), emptyList(), emptyList()), 2), HanoiEngine)
        val first = bounds("hanoi-peg-0")
        val second = bounds("hanoi-peg-1")
        val localGrab = Offset(first.width * .08f, first.height * .65f)
        val drop = Offset(second.left + second.width * .85f, first.top + localGrab.y)
        compose.onNodeWithTag("hanoi-peg-0").performTouchInput {
            down(localGrab)
            moveBy(drop - (first.topLeft + localGrab))
            up()
        }
        compose.runOnIdle { assertEquals(listOf(1), (board as HanoiBoard).pegs[1]); assertEquals(1, moves) }
    }

    @Test fun hanoiRefusesAnIllegalPegAndPauseCancelsTheDrag() {
        val initial = HanoiBoard(listOf(listOf(3,2),listOf(1),emptyList()),2)
        show(initial,HanoiEngine)
        val peg = compose.onNodeWithTag("hanoi-peg-0")
        val column = bounds("hanoi-peg-0").width
        // Disc 2 cannot rest on disc 1: releasing over the middle peg is refused, never committed.
        peg.performTouchInput { down(center); moveBy(Offset(column,0f)); up() }
        compose.runOnIdle { assertEquals(0,moves); assertEquals(1,refusals); assertEquals(initial,board) }
        // Pausing while the disc is held over the legal third peg abandons the gesture.
        peg.performTouchInput { down(center); moveBy(Offset(column*2,0f)) }
        compose.runOnIdle { assertEquals(0,moves); enabled=false }
        peg.performTouchInput { up() }
        compose.runOnIdle { assertEquals(0,moves); assertEquals(initial,board) }
        // A paused board ignores a fresh drag, taps and accessibility actions alike.
        peg.performTouchInput { down(center); moveBy(Offset(column*2,0f)); up() }
        peg.performClick()
        peg.assertIsNotSelected()
        compose.onNodeWithTag("hanoi-peg-2").performClick()
        val actions = peg.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle {
            assertTrue(actions.isNotEmpty())
            actions.forEach { assertFalse(it.action()) }
            assertEquals(0,moves); assertEquals(initial,board)
        }
        // Resuming leaves nothing half-held: the same drag now commits exactly one move.
        compose.runOnIdle { enabled=true }
        peg.performTouchInput { down(center); moveBy(Offset(column*2,0f)); up() }
        compose.runOnIdle { assertEquals(1,moves); assertEquals(listOf(2),(board as HanoiBoard).pegs[2]); assertEquals(1,refusals) }
    }
}
