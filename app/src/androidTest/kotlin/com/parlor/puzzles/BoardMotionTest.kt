package com.parlor.puzzles

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.design.gameColors
import com.parlor.core.design.roomColors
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
import java.security.MessageDigest
import kotlin.math.abs

class BoardMotionTest {
    @get:Rule val compose = createComposeRule()
    private var board by mutableStateOf<BoardState?>(null)
    private var puzzle by mutableStateOf(Puzzle.TRAFFIC_JAM)
    private var reduced by mutableStateOf(false)
    private var session by mutableIntStateOf(0)
    private var actions = 0
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun show(initial: BoardState, family: Puzzle, rtl: Boolean = false) {
        board = initial; puzzle = family
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                ParlorTheme { Surface {
                    // A board fills its parent, so the scene is a fixed phone-sized box.
                    Box(Modifier.size(360.dp, 640.dp).testTag("motion-scene")) {
                        key(session) { PuzzleBoard(requireNotNull(board), true, {
                            actions++
                            board = requireNotNull(engineFor(puzzle).apply(requireNotNull(board), it))
                        }, reduceMotion = reduced) }
                    }
                } }
            }
        }
        settleStill()
    }

    /**
     * Composing under the automatic clock applies the standard test policy to ambient loops
     * (exit chevrons, breathing goals): they never start. Afterwards the clock is stepped by
     * hand, so the only thing that can change between two frames is a real move.
     */
    private fun settleStill() {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun move(action: Move) {
        compose.runOnIdle { board = requireNotNull(engineFor(puzzle).apply(requireNotNull(board), action)) }
        compose.mainClock.advanceTimeByFrame()
    }
    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    /** Pieces settle on a spring; a crossing party also rides the boat before stepping ashore. */
    private fun finish(millis: Long = 600) = compose.mainClock.advanceTimeBy(millis)

    @Test fun trafficUsesPhysicalRightwardIntermediatePositionsAndAcceptsTouchesDuringMotion() {
        show(TrafficJamBoard(pieces = listOf(TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL))), Puzzle.TRAFFIC_JAM, rtl = true)
        val before = bounds("piece-A")
        move(Translate("A", 1))
        compose.mainClock.advanceTimeBy(64)
        val middle = bounds("piece-A")
        assertEquals(1, (board as TrafficJamBoard).pieces.single().x)
        assertTrue(middle.left > before.left && middle.left < before.left + before.width / 2)
        // A tap on a moving block is accepted (it only wobbles) and never invents a move.
        compose.onNodeWithTag("piece-A").assertIsEnabled().performTouchInput { down(center); up() }
        compose.runOnIdle { assertEquals(0, actions) }
        finish()
        assertEquals(before.left + before.width / 2, bounds("piece-A").left, 1f)
        compose.onNodeWithTag("piece-A").assertIsEnabled()
    }

    @Test fun catchingAMovingCarContinuesFromItsVisiblePosition() {
        show(TrafficJamBoard(pieces = listOf(TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL))), Puzzle.TRAFFIC_JAM)
        val origin = bounds("piece-A").left
        val cell = bounds("piece-A").width / 2
        move(Translate("A", 3))
        compose.mainClock.advanceTimeBy(64)
        val caught = bounds("piece-A").left
        assertTrue("The car is caught part-way", caught > origin + 1f && caught < origin + 3 * cell - 1f)
        val piece = compose.onNodeWithTag("piece-A")
        piece.performTouchInput { down(center); moveBy(Offset(.3f * cell, 0f)) }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(caught + .3f * cell, bounds("piece-A").left, 2f)
        piece.performTouchInput { cancel() }
        finish()
        assertEquals("A cancelled catch lets the car finish its committed move", origin + 3 * cell, bounds("piece-A").left, 1f)
        compose.runOnIdle { assertEquals(0, actions) }
    }

    @Test fun holdingAMovingTilePausesItUntilTheGestureEnds() {
        show(TilesBoard(3, listOf(1,2,3,4,0,6,7,5,8), TileArt.NUMBERS), Puzzle.SLIDING_TILES)
        val tile = compose.onNodeWithTag("tile-5")
        val origin = bounds("tile-5")
        move(SlideTile(5))
        compose.mainClock.advanceTimeBy(64)
        val caught = bounds("tile-5").top
        assertTrue("The tile is caught part-way", caught < origin.top - 1f && caught > origin.top - origin.height + 1f)
        tile.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(250)
        assertEquals(caught, bounds("tile-5").top, 2f)
        tile.performTouchInput { cancel() }
        finish()
        assertEquals(origin.top - origin.height, bounds("tile-5").top, 2f)
        compose.runOnIdle { assertEquals(0, actions) }
    }

    @Test fun releasingASlideSettlesFromTheLastHeldFrame() {
        show(TrafficJamBoard(pieces = listOf(TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL))), Puzzle.TRAFFIC_JAM)
        val piece = compose.onNodeWithTag("piece-A")
        val origin = bounds("piece-A")
        val cell = origin.width / 2
        piece.performTouchInput { down(center); moveBy(Offset(1.7f * cell, 0f)) }
        compose.mainClock.advanceTimeBy(48)
        val held = bounds("piece-A").left
        assertEquals(origin.left + 1.7f * cell, held, 2f)
        piece.performTouchInput { up() }
        compose.mainClock.advanceTimeByFrame()
        val released = bounds("piece-A").left
        assertTrue("The spring starts from the finger, not from a snapped cell", released >= held - 1f && released < origin.left + 2 * cell - 1f)
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            assertTrue("A released piece must keep moving toward its landing", bounds("piece-A").left >= held - 1f)
        }
        finish()
        assertEquals(origin.left + 2 * cell, bounds("piece-A").left, 2f)
        compose.runOnIdle { assertEquals(1, actions) }
    }

    @Test fun tilesSlideVerticallyAcrossRowsWithoutDuplicateInteractiveTiles() {
        show(TilesBoard(3, listOf(1, 2, 3, 4, 0, 6, 7, 5, 8), TileArt.GARDEN), Puzzle.SLIDING_TILES)
        val before = bounds("tile-5")
        move(SlideTile(5)); compose.mainClock.advanceTimeBy(64)
        val middle = bounds("tile-5")
        assertTrue(middle.top < before.top && middle.top > before.top - before.height)
        assertEquals(before.left, middle.left, 1f)
        compose.onAllNodesWithTag("tile-5").assertCountEquals(1)
        compose.onNodeWithTag("tile-5").assertIsEnabled()
        snapshot("tiles-middle")
        finish()
        assertEquals(before.top - before.height, bounds("tile-5").top, 1f)
        compose.onNodeWithTag("tile-5").assertIsEnabled()
    }

    @Test fun aWholeBlockStaysInOnePieceDuringAMove() {
        show(BlockEscapeBoard(blocks = listOf(EscapeBlock("A", 1, 0, 2, 2))), Puzzle.BLOCK_ESCAPE)
        val first = bounds("block-A")
        val cell = first.height / 2
        move(SlideBlock("A", 1, 1)); compose.mainClock.advanceTimeBy(64)
        val moving = bounds("block-A")
        assertTrue(moving.top > first.top && moving.top < first.top + cell)
        // One node carries all four cells, so they cannot drift apart mid-slide.
        compose.onAllNodesWithTag("block-A").assertCountEquals(1)
        assertEquals(first.left, moving.left, 1f)
        assertEquals(first.size, moving.size)
        finish()
        assertEquals(first.top + cell, bounds("block-A").top, 1f)
    }

    @Test fun automaticWorkerWalkingAndAnInterruptedUndoStayInsideTheKnownCorridor() {
        val initial = BoxPusherBoard(4, 4, listOf(0, 1, 2, 6, 10, 14, 15), listOf(14), listOf(15), 0)
        show(initial, Puzzle.BOX_PUSHER)
        val cell = bounds("box-cell-0").width
        // The walk 0 → 1 → 2 → 6 turns one corner; a shortcut would cut across the wall at cell 5.
        val corner = Rect(bounds("box-cell-0").topLeft, bounds("box-cell-6").bottomRight)
        val origin = worker(corner)
        val slack = cell * .04f
        fun assertInCorridor(at: Offset) = assertTrue("The worker follows the corner instead of crossing a wall",
            abs(at.y - origin.y) < slack || abs(at.x - origin.x - 2 * cell) < slack)
        move(WalkTo(6))
        assertEquals(6, (board as BoxPusherBoard).worker)
        var walking = false
        var turned = false
        repeat(6) {
            compose.mainClock.advanceTimeBy(32)
            val current = worker(corner)
            assertInCorridor(current)
            if (current.x > origin.x + cell * .25f && current.x < origin.x + cell * 1.75f) walking = true
            if (current.y > origin.y + cell * .1f) turned = true
        }
        assertTrue("The walk is shown along the top row, not skipped", walking)
        assertTrue("The walk has turned the corner", turned)
        assertTrue("The undo interrupts an unfinished walk", worker(corner).y < origin.y + cell - slack)
        compose.runOnIdle { board = initial }
        compose.mainClock.advanceTimeByFrame()
        repeat(4) {
            compose.mainClock.advanceTimeBy(32)
            assertInCorridor(worker(corner))
        }
        finish()
        val home = worker(corner)
        assertEquals(origin.x, home.x, slack)
        assertEquals(origin.y, home.y, slack)
    }

    @Test fun enablingReducedMotionFinishesTheCurrentMoveAndLaterChangesAreImmediate() {
        val initial = TrafficJamBoard(pieces = listOf(TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL)))
        show(initial, Puzzle.TRAFFIC_JAM)
        val origin = bounds("piece-A")
        move(Translate("A", 1)); compose.mainClock.advanceTimeBy(48)
        assertTrue(bounds("piece-A").left < origin.left + origin.width / 2 - 1f)
        compose.runOnIdle { reduced = true }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(origin.left + origin.width / 2, bounds("piece-A").left, 1f)
        compose.onNodeWithTag("piece-A").assertIsEnabled()
        compose.runOnIdle { board = initial }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(origin.left, bounds("piece-A").left, 1f)
        compose.mainClock.advanceTimeBy(32)
        compose.runOnIdle { reduced = false }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(origin.left, bounds("piece-A").left, 1f)
    }

    @Test fun everyFamilyHasAnIntermediateVisualFrameBeforeSettling() = gallery(false)
    @Test fun everyFamilyRendersTheCommittedResultImmediatelyWithReducedMotion() = gallery(true)

    private fun gallery(reduce: Boolean) {
        val app = context.applicationContext as ParlorApplication
        val catalog = runBlocking { app.content.load() }
        show(catalog.levels.first().initial, catalog.levels.first().puzzle)
        for (family in Puzzle.entries) {
            val level = catalog.levels.first { it.puzzle == family && it.tier == Tier.EASY }
            val action = level.reference.first()
            compose.runOnIdle { session++; puzzle = family; board = level.initial; reduced = reduce }
            settleStill()
            val before = snapshot()
            // Nothing but a move may change the picture, or the comparisons below would prove nothing.
            compose.mainClock.advanceTimeBy(64)
            assertTrue("$family is at rest before its move", before.contentEquals(snapshot()))
            move(action)
            compose.mainClock.advanceTimeBy(if (reduce) 32 else 64)
            val intermediate = snapshot("${family.name.lowercase()}-${if (reduce) "reduced" else "middle"}")
            finish(1200)
            val settled = snapshot(if (reduce) null else "${family.name.lowercase()}-settled")
            assertFalse("$family must visibly reflect the real move", before.contentEquals(settled))
            assertEquals("$family motion preference must govern its visual transition", reduce, intermediate.contentEquals(settled))
            compose.mainClock.advanceTimeBy(64)
            assertTrue("$family comes to rest", settled.contentEquals(snapshot()))
        }
    }

    /**
     * The worker is drawn rather than laid out, so its place is read from the frame: the centre
     * of the pixels painted in the token's own colour inside [region].
     */
    private fun worker(region: Rect): Offset {
        val scene = compose.onNodeWithTag("motion-scene")
        val corner = scene.fetchSemanticsNode().boundsInRoot.topLeft
        val bitmap = scene.image().asAndroidBitmap()
        val left = (region.left - corner.x).toInt()
        val top = (region.top - corner.y).toInt()
        val width = region.width.toInt()
        val height = region.height.toInt()
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, left, top, width, height)
        val token = gameColors(roomColors(RoomTheme.LINEN, false).board).target.toArgb()
        var x = 0.0
        var y = 0.0
        var count = 0
        for (index in pixels.indices) {
            val pixel = pixels[index]
            val near = abs((pixel shr 16 and 255) - (token shr 16 and 255)) < 48 &&
                abs((pixel shr 8 and 255) - (token shr 8 and 255)) < 48 && abs((pixel and 255) - (token and 255)) < 48
            if (near) { x += index % width; y += index / width; count++ }
        }
        assertTrue("The worker token is on screen", count > 400)
        return Offset(region.left + (x / count).toFloat(), region.top + (y / count).toFloat())
    }

    /** A busy emulator can take longer than the library's two seconds to commit the frame being captured. */
    private fun SemanticsNodeInteraction.image(): ImageBitmap {
        repeat(5) { try { return captureToImage() } catch (_: ComposeTimeoutException) { } }
        return captureToImage()
    }
    private fun snapshot(name: String? = null): ByteArray {
        val bitmap = compose.onNodeWithTag("motion-scene").image().asAndroidBitmap()
        if (name != null) File(context.filesDir, "motion-$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val pixels = ByteBuffer.allocate(bitmap.byteCount)
        bitmap.copyPixelsToBuffer(pixels)
        return MessageDigest.getInstance("SHA-256").digest(pixels.array())
    }
}
