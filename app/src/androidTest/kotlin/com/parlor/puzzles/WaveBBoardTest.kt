package com.parlor.puzzles

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.game.*
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.PuzzleBoard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class WaveBBoardTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var level:LevelDefinition
    private var attempt by mutableStateOf<Attempt?>(null)
    private var peek by mutableStateOf(false)
    private fun show(id:String) {
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        level=runBlocking {app.content.load()}.levels.single {it.id==id}
        attempt=Attempt.start("compact",level)
        compose.setContent {ParlorTheme {
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,2f)) {
                // The board fills what the margins leave and shows whole; nothing scrolls or pans.
                Surface {Box(Modifier.size(320.dp,640.dp).padding(16.dp).testTag("board-space")) {
                    val saved=requireNotNull(attempt)
                    PuzzleBoard(saved.board,!saved.completed,{attempt=requireNotNull(Session.move(engineFor(level.puzzle),saved,it))},
                        showLabels=saved.viewport.showLabels,peek=peek)
                }}
            }
        }}
    }
    /** A piece or square that is on screen and inside the space the board was given. */
    private fun target(tag:String):SemanticsNodeInteraction {
        val space=compose.onNodeWithTag("board-space").fetchSemanticsNode().boundsInRoot
        val node=compose.onNodeWithTag(tag).assertIsDisplayed()
        val bounds=node.fetchSemanticsNode().boundsInRoot
        assertTrue("$tag stays inside the board's space",bounds.left>=space.left-.5f&&bounds.top>=space.top-.5f&&
            bounds.right<=space.right+.5f&&bounds.bottom<=space.bottom+.5f)
        return node
    }
    /** A busy emulator can take longer than the library's two seconds to commit the frame being captured. */
    private fun SemanticsNodeInteraction.image():ImageBitmap {
        repeat(5) {try {return captureToImage()} catch(_:ComposeTimeoutException) {}}
        return captureToImage()
    }
    private fun capture(name:String) {
        val app=InstrumentationRegistry.getInstrumentation().targetContext
        File(app.filesDir,"wave-b-$name.png").outputStream().use {compose.onRoot().image().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private fun pixels():ByteArray {
        val bitmap=compose.onNodeWithTag("board-space").image().asAndroidBitmap()
        return ByteBuffer.allocate(bitmap.byteCount).also(bitmap::copyPixelsToBuffer).array()
    }

    @Test fun tileDragSurvivesACommittedTimerCheckpointWhileHeld() {
        show("tiles-001")
        val source=target("tile-4")
        val start=source.fetchSemanticsNode().boundsInRoot
        source.performTouchInput { down(center); moveBy(Offset(0f,-height*.3f)) }
        compose.runOnIdle { attempt=attempt!!.copy(activeTimeMs=1_000) }
        assertEquals("The held tile stays under the finger across the clock update",start.top-start.height*.3f,
            source.fetchSemanticsNode().boundsInRoot.top,2f)
        source.performTouchInput { moveBy(Offset(0f,-height*.7f)); up() }
        compose.runOnIdle {
            assertEquals(TilesEngine.apply(level.initial,SlideTile(4)),attempt!!.board)
            assertEquals(1,attempt!!.scoredMoves)
            assertEquals(1_000L,attempt!!.activeTimeMs)
        }
    }

    @Test fun blockDragCommitsOneWholeTranslationAcrossAClockUpdate() {
        show("blocks-001")
        val source=target("block-J")
        val start=source.fetchSemanticsNode().boundsInRoot
        source.performTouchInput { down(center); moveBy(Offset(-width*.3f,0f)) }
        compose.runOnIdle { attempt=attempt!!.copy(activeTimeMs=1_000) }
        assertEquals("The held block stays under the finger across the clock update",start.left-start.width*.3f,
            source.fetchSemanticsNode().boundsInRoot.left,2f)
        source.performTouchInput { moveBy(Offset(-width*.7f,0f)); up() }
        compose.runOnIdle {
            assertEquals(BlockEscapeEngine.apply(level.initial,SlideBlock("J",1,0)),attempt!!.board)
            assertEquals(1,attempt!!.scoredMoves)
            assertEquals(1_000L,attempt!!.activeTimeMs)
        }
    }

    @Test fun fiveByFiveBundledPictureSolvesByTappingTilesWithOptionalNumberLabelsAndPreview() {
        show("tiles-046")
        capture("tiles-compact-200")
        // Twenty-four tiles and no node for the gap: the whole picture is on the table at once.
        for(tile in 1..24) target("tile-$tile")
        compose.onNodeWithTag("tile-0").assertDoesNotExist()
        val numbered=pixels()
        compose.runOnIdle {attempt=attempt!!.copy(viewport=attempt!!.viewport.copy(showLabels=false))}
        assertFalse("Hiding the numbers leaves the bare picture tiles",numbered.contentEquals(pixels()))
        compose.onNodeWithTag("tile-picture").assertDoesNotExist()
        compose.runOnIdle {peek=true}
        target("tile-picture").assert(hasContentDescription("The complete picture: two potted plants on a wooden sill, with a blue window and a golden sun."))
        capture("picture-compact-200")
        compose.runOnIdle {peek=false}
        compose.onNodeWithTag("tile-picture").assertDoesNotExist()
        compose.runOnIdle {assertEquals(level.initial,attempt!!.board);assertEquals(0,attempt!!.scoredMoves)}
        // A tile that is not beside the gap refuses a tap; one beside it slides straight in.
        val far=(level.initial as TilesBoard).tiles.first()
        target("tile-$far").performClick()
        compose.runOnIdle {assertEquals(level.initial,attempt!!.board)}
        for(move in level.reference.filterIsInstance<SlideTile>()) target("tile-${move.tile}").performClick()
        compose.runOnIdle {assertTrue(attempt!!.completed);assertEquals(level.par,attempt!!.scoredMoves);assertFalse(attempt!!.viewport.showLabels)}
    }

    @Test fun expertBlocksRemainDistinctAndAccessibleForEveryTranslation() {
        show("blocks-039")
        capture("blocks-compact-200")
        val blocks=(level.initial as BlockEscapeBoard).blocks
        for(block in blocks) {
            compose.onAllNodesWithTag("block-${block.id}").assertCountEquals(1)
            target("block-${block.id}").assert(hasContentDescription(
                "Block ${block.id}, row ${block.y+1}, column ${block.x+1}. ${block.width} columns wide and ${block.height} rows tall."))
        }
        for(move in level.reference.filterIsInstance<SlideBlock>()) {
            val board=attempt!!.board as BlockEscapeBoard
            val source=target("block-${move.id}")
            val actions=source.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            val label=if(move.y==board.height) "Slide ${move.id} through the opening." else "Move ${move.id} to row ${move.y+1}, column ${move.x+1}."
            compose.runOnIdle {assertTrue(actions.single {it.label==label}.action())}
        }
        compose.runOnIdle {assertTrue(attempt!!.completed);assertEquals(level.par,attempt!!.scoredMoves)}
    }

    @Test fun sixBoxExpertSolvesWithTapsToWalkAndSwipesToPush() {
        show("boxes-046")
        capture("boxes-compact-200")
        // The whole warehouse is on the table; there is no overview to pan and nothing scrolls.
        for(cell in (level.initial as BoxPusherBoard).floor) target("box-cell-$cell")
        compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
        compose.runOnIdle {assertEquals(level.initial,attempt!!.board);assertEquals(0,attempt!!.scoredMoves)}
        for(move in level.reference) {
            val board=attempt!!.board as BoxPusherBoard
            when(move) {
                is WalkTo -> target("box-cell-${move.cell}").performClick()
                // One swipe of most of a cell, started on the worker, is one step or one push.
                is WorkerStep -> target("box-cell-${board.worker}").performTouchInput {
                    down(center);moveBy(Offset(move.direction.dx*width*.8f,move.direction.dy*height*.8f));up()
                }
                else -> error("box route")
            }
            compose.runOnIdle {assertEquals(BoxPusherEngine.apply(board,move),attempt!!.board)}
        }
        compose.runOnIdle {assertTrue(attempt!!.completed);assertEquals(level.par,attempt!!.scoredMoves);assertTrue(attempt!!.walkingSteps>0)}
    }
}
