package com.parlor.puzzles

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class CompletionMotionTest {
    @get:Rule val compose = navigationComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication

    @Test fun completionIsDurableBeforeTheLastSlideAndRecreationDoesNotRepeatTheCelebration() = withAttempt(7, false) { level, attempt, before, scenario ->
        val board = attempt.board as TrafficJamBoard
        val start = left("piece-A")
        val cell = compose.onNodeWithTag("piece-A").fetchSemanticsNode().size.width / 2f
        compose.mainClock.autoAdvance = false
        drag(board, level.reference.last() as Translate)
        val saved = read { app.progress.observeAttempt(attempt.id).first { it?.completed == true }!! }
        assertEquals(8, saved.scoredMoves)
        // Completed attempts intentionally discard undo history after recording the result.
        assertTrue(saved.history.isEmpty())
        assertEquals(6, (saved.board as TrafficJamBoard).pieces.single { it.id == "A" }.x)
        advanceUntil { moves(8) }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("play-results").assertDoesNotExist()
        assertTrue("The saved final move is still visibly travelling", left("piece-A") > start)
        assertPlayIsClosed()
        capture("completion-last-slide")
        // The results wait a 520 ms beat from the solving move, long enough to watch the piece leave.
        compose.mainClock.advanceTimeBy(416)
        compose.onNodeWithTag("play-results").assertDoesNotExist()
        assertEquals("The last piece has landed before the results arrive", start + 4 * cell, left("piece-A"), 2f)
        compose.mainClock.advanceTimeBy(160)
        compose.onNodeWithTag("play-results").assertExists()
        compose.onNodeWithText("Perfect!").assertExists()
        compose.onNodeWithContentDescription("3 out of 3 stars").assertExists()
        compose.mainClock.advanceTimeBy(32)
        capture("completion-confetti")
        compose.onNodeWithTag("completion-confetti", useUnmergedTree = true).assertExists()
        scenario.recreate()
        advanceUntil { compose.onAllNodesWithTag("play-results").fetchSemanticsNodes().isNotEmpty() }
        compose.mainClock.advanceTimeBy(32)
        compose.onNodeWithTag("completion-confetti", useUnmergedTree = true).assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        assertEquals(before + 1, read { app.progress.completionCount.first() })
        assertEquals(saved, read { app.progress.observeAttempt(attempt.id).first() })
        val best = read { app.progress.bests.first().single { it.levelId == level.id } }
        assertEquals(3, best.stars)
        assertEquals(8, best.moves)
    }

    @Test fun reducedMotionShowsTheSavedResultWithoutASlideDelayOrConfetti() = withAttempt(7, true) { level, attempt, before, _ ->
        val start = left("piece-A")
        val cell = compose.onNodeWithTag("piece-A").fetchSemanticsNode().size.width / 2f
        compose.mainClock.autoAdvance = false
        drag(attempt.board as TrafficJamBoard, level.reference.last() as Translate)
        val saved = read { app.progress.observeAttempt(attempt.id).first { it?.completed == true }!! }
        // No beat and no slide: the card is there in the very frame that shows the saved completion.
        advanceUntil { moves(8) }
        compose.onNodeWithTag("play-results").assertExists()
        compose.onNodeWithText("Perfect!").assertExists()
        compose.onNodeWithTag("completion-confetti", useUnmergedTree = true).assertDoesNotExist()
        // The board stays under the card, with its piece already at the saved place.
        assertEquals(start + 4 * cell, left("piece-A"), 2f)
        assertEquals(8, saved.scoredMoves)
        capture("completion-reduced")
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithTag("completion-confetti", useUnmergedTree = true).assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        assertEquals(before + 1, read { app.progress.completionCount.first() })
    }

    @Test fun recreationDuringAnOrdinarySlideOpensAtTheCommittedPositionWithHistory() = withAttempt(1, false) { _, attempt, before, scenario ->
        val origin = left("piece-C")
        val cell = compose.onNodeWithTag("piece-C").fetchSemanticsNode().size.width / 2f
        val destination = origin + cell
        compose.mainClock.autoAdvance = false
        // Let go a little past half-way: the piece is committed to column 4 and still has to slide home.
        compose.onNodeWithTag("piece-C").performTouchInput {
            down(center)
            repeat(4) { moveBy(Offset(cell * .15f, 0f)) }
            up()
        }
        val saved = read { app.progress.observeAttempt(attempt.id).first { it?.history?.size == 2 }!! }
        advanceUntil { moves(2) }
        val moving = left("piece-C")
        assertTrue("Released at $moving between $origin and $destination", moving > origin && moving < destination)
        assertEquals(3, (saved.board as TrafficJamBoard).pieces.single { it.id == "C" }.x)
        scenario.recreate()
        advanceUntil { compose.onAllNodesWithTag("piece-C").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(destination, left("piece-C"), 2f)
        compose.mainClock.autoAdvance = true
        val restored = read { app.progress.observeAttempt(attempt.id).first()!! }
        assertEquals(saved.board, restored.board)
        assertEquals(saved.history, restored.history)
        assertEquals(saved.viewport, restored.viewport)
        assertEquals(2, restored.scoredMoves)
        assertTrue(restored.activeTimeMs >= saved.activeTimeMs)
        assertEquals(before, read { app.progress.completionCount.first() })
    }

    private fun withAttempt(steps: Int, reduced: Boolean, check: (LevelDefinition, Attempt, Int, ActivityScenario<MainActivity>) -> Unit) {
        val preferences = runBlocking { app.settings.settings.first() }
        val catalog = runBlocking { app.content.load() }
        val level = catalog.levels.first { it.puzzle == Puzzle.TRAFFIC_JAM && it.tier == Tier.EASY }
        val attempt = runBlocking {
            app.progress.configure(catalog, app.content.dailySchedule())
            val fresh = app.progress.restart(level, app.progress.startOrResume(level).id)
            level.reference.take(steps).forEach { app.progress.move(level, fresh.id, it, 10) }
            app.settings.update { it.copy(onboarded = true, tutorialsSeen = Puzzle.entries.toSet(), reduceMotion = reduced, sfxVolume = 0f, haptics = false) }
            app.progress.observeAttempt(fresh.id).first()!!
        }
        val before = runBlocking { app.progress.completionCount.first() }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                // Home offers the unfinished attempt on its main button.
                compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag("home-play") and hasText("Continue")).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("home-play").performScrollTo().performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("play-undo").fetchSemanticsNodes().isNotEmpty() && moves(steps) }
                compose.waitForIdle()
                check(level, attempt, before, scenario)
            }
        } finally {
            compose.mainClock.autoAdvance = true
            runBlocking { app.settings.replace(preferences) }
        }
    }

    private fun moves(count: Int) = compose.onAllNodes(hasTestTag("stat-moves") and hasContentDescription(if (count == 1) "1 move" else "$count moves"))
        .fetchSemanticsNodes().isNotEmpty()

    /** Laid-out position, also once the solved piece has left the visible board. */
    private fun left(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.x

    /** Drag a piece along its axis to where [move] puts it. The red block only has to cross the opening to leave. */
    private fun drag(board: TrafficJamBoard, move: Translate) {
        val piece = board.pieces.single { it.id == move.pieceId }
        val cells = if (move.to == board.width) board.width - piece.position - piece.length + 1 else move.to - piece.position
        compose.onNodeWithTag("piece-${piece.id}").performTouchInput {
            val step = (if (piece.axis == Axis.HORIZONTAL) Offset(width.toFloat() / piece.length, 0f) else Offset(0f, height.toFloat() / piece.length)) * (cells / 4f)
            down(center)
            repeat(4) { moveBy(step) }
            up()
        }
    }

    /** Once the completion is saved, the travelling board offers no move and the play controls are shut. */
    private fun assertPlayIsClosed() {
        val pieces = SemanticsMatcher("is a board piece") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("piece-") == true }
        val nodes = compose.onAllNodes(pieces).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        val offered = nodes.flatMap { it.config.getOrNull(SemanticsActions.CustomActions).orEmpty() }
        compose.runOnUiThread { offered.forEach { assertFalse("A finished board accepted: ${it.label}", it.action()) } }
        for (control in listOf("play-undo", "play-restart", "play-pause")) compose.onNodeWithTag(control).assertIsNotEnabled()
    }

    /** Observe a real transaction without advancing the animation clock past the frame under test. */
    private fun <T> read(block: suspend () -> T): T {
        val scope = CoroutineScope(Dispatchers.IO)
        val pending = scope.async { withTimeout(10_000) { block() } }
        try {
            compose.waitUntil(12_000) { pending.isCompleted }
            return runBlocking { pending.await() }
        } finally { scope.cancel() }
    }

    private fun advanceUntil(predicate: () -> Boolean) {
        compose.waitUntil(12_000) {
            compose.mainClock.advanceTimeByFrame()
            predicate()
        }
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(app.filesDir, "motion-$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
