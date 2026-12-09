package com.parlor.puzzles

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.data.PlayerRow
import com.parlor.core.game.TrafficJamEngine
import com.parlor.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DailyLoopTest {
    @get:Rule val compose = navigationComposeRule()
    private var moves = 0
    private lateinit var board: TrafficJamBoard

    @Test fun dailyResumeResultsReplayAndAchievementsStaySeparateFromCampaign() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val level = runBlocking {
            app.progress.configure(app.content.load(), app.content.dailySchedule())
            app.progress.resetProgress()
            // Isolate allowances from earlier debug installs; production reset deliberately retains them.
            app.database.progress().savePlayer(PlayerRow(ledgerJson = ParlorJson.encodeToString(RewardLedger())))
            app.progress.refreshDay()
            app.settings.update { it.copy(onboarded = true, tutorialsSeen = setOf(Puzzle.TRAFFIC_JAM)) }
            app.progress.dailyEntry().level
        }
        val today = app.progress.localDate()
        board = level.initial as TrafficJamBoard
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("home-daily").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("home-daily").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Play for stars").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Play for stars").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("piece-A").fetchSemanticsNodes().isNotEmpty() }
            play(level.reference.first() as Translate)
            compose.onNodeWithTag("play-back").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Continue saved daily").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("menu-back").performClick()
            // Home resumes the unfinished daily from its main button.
            compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("home-play") and hasText("Continue")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("home-play").performScrollTo().performClick()
            compose.waitUntil(10_000) { shows(1) }
            level.reference.drop(1).forEach { play(it as Translate) }
            compose.waitUntil(10_000) { results() }
            compose.onNodeWithContentDescription("3 out of 3 stars").assertExists()
            assertTrue(read { app.progress.bests.first() }.isEmpty())
            val before = read { app.progress.player.first() }.profile.dailyTotals
            assertEquals(3, before.getValue(Puzzle.TRAFFIC_JAM).stars)
            // Every retry of a daily is scored now; an equal result leaves the saved daily best as it is.
            compose.onNodeWithTag("results-replay").performClick()
            compose.waitUntil(10_000) { !results() && shows(0) }
            compose.onNodeWithText("Practice run · your daily best is safe").assertDoesNotExist()
            moves = 0
            board = level.initial as TrafficJamBoard
            level.reference.forEach { play(it as Translate) }
            compose.waitUntil(10_000) { results() }
            compose.onNodeWithContentDescription("3 out of 3 stars").assertExists()
            assertEquals(before, read { app.progress.player.first() }.profile.dailyTotals)
            assertTrue(read { app.progress.bests.first() }.isEmpty())
            compose.onNodeWithTag("results-back").assertTextEquals("Daily Challenge").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("daily-$today").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Your recent days").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("menu-back").performClick()
            compose.onNodeWithTag("home-stats").performClick()
            compose.onAllNodesWithText("Levels completed: 0")[0].assertExists()
            compose.onNodeWithText("Achievements").performScrollTo().performClick()
            compose.onNodeWithTag("progress-list").performScrollToNode(hasText("Complete your first puzzle"))
            compose.onNodeWithText("Complete your first puzzle").assertIsDisplayed()
        }
    }

    /** A blocking read can deadlock here: the screen's own work holds the database lease until the Compose dispatcher advances. */
    private fun <T> read(block: suspend () -> T): T {
        val scope = CoroutineScope(Dispatchers.IO)
        val pending = scope.async { withTimeout(10_000) { block() } }
        try {
            compose.waitUntil(12_000) { pending.isCompleted }
            return runBlocking { pending.await() }
        } finally { scope.cancel() }
    }

    private fun shows(count: Int) = compose.onAllNodes(hasTestTag("stat-moves") and hasContentDescription(if (count == 1) "1 move" else "$count moves"))
        .fetchSemanticsNodes().isNotEmpty()

    private fun results() = compose.onAllNodesWithTag("play-results").fetchSemanticsNodes().isNotEmpty()

    /** Drag the piece along its axis to where the move puts it; the red block only has to cross the opening. */
    private fun play(move: Translate) {
        val piece = board.pieces.single { it.id == move.pieceId }
        val cells = if (move.to == board.width) board.width - piece.position - piece.length + 1 else move.to - piece.position
        compose.onNodeWithTag("piece-${piece.id}").performTouchInput {
            val step = (if (piece.axis == Axis.HORIZONTAL) Offset(width.toFloat() / piece.length, 0f) else Offset(0f, height.toFloat() / piece.length)) * (cells / 4f)
            down(center)
            repeat(4) { moveBy(step) }
            up()
        }
        board = TrafficJamEngine.apply(board, move) as TrafficJamBoard
        moves++
        compose.waitUntil(10_000) { shows(moves) || results() }
    }
}
