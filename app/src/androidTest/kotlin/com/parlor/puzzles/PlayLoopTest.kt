package com.parlor.puzzles

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.game.engineFor
import com.parlor.core.model.Axis
import com.parlor.core.model.LevelDefinition
import com.parlor.core.model.Translate
import com.parlor.core.model.Puzzle
import com.parlor.core.model.TrafficJamBoard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class PlayLoopTest {
    @get:Rule val compose = navigationComposeRule()
    private lateinit var attemptId: String

    @Before fun startWithAFreshBoard() {
        // Instrumentation may install over a manually exercised debug build.
        // Preserve bests but reset this test's attempt so the reference starts at move zero.
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        runBlocking {
            val catalog = app.content.load()
            app.progress.configure(catalog, app.content.dailySchedule())
            val level = catalog.levels.first()
            val attempt = app.progress.startOrResume(level)
            attemptId = app.progress.restart(level, attempt.id).id
        }
    }

    @Test fun timerCheckpointDoesNotCancelARealTouch() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val level = runBlocking { app.content.load() }.levels.first()
        val move = level.reference.first() as Translate
        val piece = (level.initial as TrafficJamBoard).pieces.first { it.id == move.pieceId }
        val cells = (move.to - piece.position).toFloat()
        fun saved() = stored { app.progress.observeAttempt(attemptId).first()!! }
        runBlocking { app.settings.update { it.copy(onboarded = true, tutorialsSeen = setOf(Puzzle.TRAFFIC_JAM)) } }
        ActivityScenario.launch(MainActivity::class.java).use {
            openLevel(level)
            waitForMoves("0 moves")
            val node = compose.onNodeWithTag("piece-${move.pieceId}")
            // Pick the piece up, carry it half of the way and keep the finger down.
            node.performTouchInput { down(center); moveBy(travel(cells / 2)) }
            val heldSince = saved().activeTimeMs
            // Hold across a real one-second durable timer checkpoint, which republishes the attempt.
            compose.waitUntil(15_000) { saved().activeTimeMs > heldSince }
            compose.waitForIdle()
            assertTrue(saved().history.isEmpty())
            node.performTouchInput { moveBy(travel(cells / 2)); up() }
            // The same gesture still lands the piece on its destination.
            waitForMoves("1 move")
            assertEquals(listOf(move), saved().history.map { it.move })
        }
    }

    @Test fun tutorialTeachesMovementAndExitWithoutGrantingProgress() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        runBlocking { app.settings.update { it.copy(onboarded = true) } }
        val before = runBlocking { app.progress.completionCount.first() }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForTag("home-puzzle-TRAFFIC_JAM", 15_000)
            compose.onNodeWithTag("home-puzzle-TRAFFIC_JAM").performScrollTo().performClick()
            waitForTag("level-tutorial")
            compose.onNodeWithTag("level-tutorial").assert(hasContentDescription("How to play Traffic Jam")).performClick()
            waitForPrompt("Drag the tall block down, out of the way.")
            // The lesson board: A lies on the exit row behind the tall block B.
            compose.onNodeWithTag("piece-A").assertExists()
            slidePiece("B", 3f)
            waitForPrompt("Now slide the red block out through the gap.")
            compose.onAllNodesWithTag("tutorial-complete").assertCountEquals(0)
            // Four cells reach the rim; the rest carries the block through the opening.
            slidePiece("A", 4.6f)
            waitForTag("tutorial-complete")
            compose.onNodeWithText("You’ve got it!").assertExists()
            compose.onNodeWithTag("tutorial-begin").assert(hasText("Play")).performClick()
            waitForTag("level-tutorial")
            compose.onNodeWithTag("level-tutorial").assert(hasContentDescription("How to play Traffic Jam"))
            compose.onAllNodesWithTag("tutorial-prompt").assertCountEquals(0)
            assertEquals(before, stored { app.progress.completionCount.first() })
        }
    }

    @Test fun firstBoardCanBeSolvedWithAccessibilityActions() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val catalog = runBlocking { app.content.load() }
        val level = catalog.levels.first()
        runBlocking { app.settings.update { it.copy(onboarded = true, tutorialsSeen = setOf(Puzzle.TRAFFIC_JAM)) } }
        ActivityScenario.launch(MainActivity::class.java).use {
            openLevel(level)
            waitForMoves("0 moves")
            var board = level.initial as TrafficJamBoard
            level.reference.forEachIndexed { index, raw ->
                val move = raw as Translate
                // Every legal slide is offered as a named action, so no drag is ever required.
                val label = if (move.to == board.width) "Slide piece ${move.pieceId} through the exit" else {
                    val horizontal = board.pieces.first { it.id == move.pieceId }.axis == Axis.HORIZONTAL
                    "Move piece ${move.pieceId} to ${if (horizontal) "column" else "row"} ${move.to + 1}"
                }
                val action = compose.onNodeWithTag("piece-${move.pieceId}").fetchSemanticsNode()
                    .config[SemanticsActions.CustomActions].single { it.label == label }
                assertTrue(compose.runOnIdle { action.action() })
                board = requireNotNull(engineFor(Puzzle.TRAFFIC_JAM).apply(board, move)) as TrafficJamBoard
                if (index == level.reference.lastIndex) waitForTag("play-results")
                else waitForMoves(if (index == 0) "1 move" else "${index + 1} moves")
            }
            compose.onNodeWithText("Perfect!").assertExists()
            // The card reads as one node to a screen reader; the stars are a child of it.
            compose.onNodeWithTag("play-stars", useUnmergedTree = true).assert(hasContentDescription("3 out of 3 stars"))
            assertTrue(stored { app.progress.observeAttempt(attemptId).first()!!.completed })
        }
    }

    /**
     * The screen's own storage work resumes on this test's scheduler, so a repository read must
     * never park the test thread while the activity is open: keep the scheduler running instead.
     */
    private fun <T> stored(read: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.IO).async { read() }
        compose.waitUntil(15_000) { result.isCompleted }
        return runBlocking { result.await() }
    }

    private fun waitForTag(tag: String, timeout: Long = 15_000) =
        compose.waitUntil(timeout) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForMoves(count: String) = compose.waitUntil(15_000) {
        compose.onAllNodes(hasTestTag("stat-moves") and hasContentDescription(count)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForPrompt(text: String) = compose.waitUntil(15_000) {
        compose.onAllNodes(hasTestTag("tutorial-prompt") and hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    /** Home shelf, then the level's own tile. */
    private fun openLevel(level: LevelDefinition) {
        waitForTag("home-puzzle-${level.puzzle}", 15_000)
        compose.onNodeWithTag("home-puzzle-${level.puzzle}").performScrollTo().performClick()
        waitForTag("level-${level.id}")
        compose.onNodeWithTag("level-${level.id}").performScrollTo().performClick()
        waitForTag("piece-A")
    }

    /** A piece is one cell thick, and it only travels along its length. */
    private fun TouchInjectionScope.travel(cells: Float): Offset {
        val cell = minOf(width, height).toFloat()
        return if (width > height) Offset(cells * cell, 0f) else Offset(0f, cells * cell)
    }

    private fun slidePiece(id: String, cells: Float) = compose.onNodeWithTag("piece-$id").performTouchInput {
        down(center)
        repeat(4) { moveBy(travel(cells / 4)) }
        up()
    }
}
