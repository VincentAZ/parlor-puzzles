package com.parlor.puzzles

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class TabletPlayNavigationTest {
    private val compose = navigationComposeRule()
    private val display = NativeTabletDisplayRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(display).around(compose)

    @Test fun rotationRetainsTheDurableBoardAndHistoryThenAllowsCompletion() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val catalog = runBlocking { app.content.load() }
        val level = catalog.levels.first { it.puzzle == Puzzle.TRAFFIC_JAM && it.tier == Tier.EASY }
        val settings = runBlocking { app.settings.settings.first() }
        runBlocking {
            app.progress.configure(catalog, app.content.dailySchedule())
            val old = app.progress.startOrResume(level)
            app.progress.restart(level, old.id)
            app.settings.update { it.copy(onboarded = true, tutorialsSeen = it.tutorialsSeen + Puzzle.TRAFFIC_JAM) }
        }
        /** A blocking read can deadlock here: app start-up holds the database lease until the Compose dispatcher advances. */
        fun <T> read(block: suspend () -> T): T {
            val scope = CoroutineScope(Dispatchers.IO)
            val pending = scope.async { withTimeout(10_000) { block() } }
            try {
                compose.waitUntil(12_000) { pending.isCompleted }
                return runBlocking { pending.await() }
            } finally { scope.cancel() }
        }
        fun saved() = read { app.progress.startOrResume(level) }
        /** Drag the piece along its axis to where the move puts it; the red block only has to cross the opening. */
        fun move(action: Translate) {
            val board = saved().board as TrafficJamBoard
            val piece = board.pieces.single { it.id == action.pieceId }
            val cells = if (action.to == board.width) board.width - piece.position - piece.length + 1 else action.to - piece.position
            compose.onNodeWithTag("piece-${piece.id}").assertIsDisplayed().performTouchInput {
                val step = (if (piece.axis == Axis.HORIZONTAL) Offset(width.toFloat() / piece.length, 0f) else Offset(0f, height.toFloat() / piece.length)) * (cells / 4f)
                down(center)
                repeat(4) { moveBy(step) }
                up()
            }
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(15_000) { compose.onAllNodesWithTag("home-puzzle-TRAFFIC_JAM").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("home-puzzle-TRAFFIC_JAM").performScrollTo().performClick()
                compose.onNodeWithTag("level-${level.id}").performScrollTo().performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("play-wide-layout").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("piece-A").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("play-undo").assertIsDisplayed()
                // The whole board sits in its own pane, beside the controls.
                assertTrue(compose.onNodeWithTag("play-board-pane").fetchSemanticsNode().boundsInRoot.right <
                    compose.onNodeWithTag("play-controls-pane").fetchSemanticsNode().boundsInRoot.left)
                captureTabletScreen(compose, "tablet-play-landscape.png")
                move(level.reference.first() as Translate)
                compose.waitUntil(10_000) { saved().history.size == 1 }
                compose.waitUntil(10_000) { saved().activeTimeMs > 0 }
                val before = saved()
                display.orientation(true)
                compose.waitUntil(15_000) { compose.onAllNodesWithTag("play-single-layout").fetchSemanticsNodes().isNotEmpty() }
                val portrait = saved()
                assertEquals(before.board, portrait.board); assertEquals(before.history, portrait.history)
                assertEquals(before.viewport, portrait.viewport); assertEquals(before.hintsUsed, portrait.hintsUsed)
                assertTrue(portrait.activeTimeMs >= before.activeTimeMs)
                captureTabletScreen(compose, "tablet-play-portrait.png")
                display.orientation(false)
                compose.waitUntil(15_000) { compose.onAllNodesWithTag("play-wide-layout").fetchSemanticsNodes().isNotEmpty() }
                scenario.recreate()
                compose.waitUntil(15_000) { compose.onAllNodesWithTag("play-wide-layout").fetchSemanticsNodes().isNotEmpty() }
                assertEquals(before.viewport, saved().viewport); assertEquals(before.history, saved().history)
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("play-undo").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("play-undo").assertIsDisplayed().performClick()
                compose.waitUntil(10_000) { saved().history.isEmpty() }
                assertEquals(level.initial, saved().board)
                compose.onNodeWithTag("play-redo").performClick()
                compose.waitUntil(10_000) { saved().history.size == 1 }
                assertEquals(before.board, saved().board)
                compose.onNodeWithTag("play-restart").performClick()
                compose.waitUntil(10_000) { saved().history.isEmpty() && saved().scoredMoves == 0 }
                val id = saved().id
                val completions = read { app.progress.completionCount.first() }
                level.reference.forEachIndexed { index, action ->
                    move(action as Translate)
                    compose.waitUntil(10_000) {
                        val durable = read { app.progress.observeAttempt(id).first() }
                        if (index == level.reference.lastIndex) durable?.completed == true && durable.scoredMoves == level.reference.size
                        else durable?.history?.size == index + 1
                    }
                }
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("play-results").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("3 out of 3 stars").assertExists()
                compose.onNodeWithTag("results-next").assertTextEquals("Next level").assertIsDisplayed()
                // The results are a card over the table: the solved board keeps its pane.
                compose.onNodeWithTag("play-wide-layout").assertExists()
                compose.onNodeWithTag("piece-B").assertIsDisplayed()
                assertEquals(completions + 1, read { app.progress.completionCount.first() })
                captureTabletScreen(compose, "tablet-play-results.png")
            }
        } finally { runBlocking { app.settings.replace(settings) } }
    }
}
