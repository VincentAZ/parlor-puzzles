package com.parlor.puzzles

import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Real navigation, tutorial, accepted controls and durable completion for each new family. */
class WaveAPlayLoopTest {
    @get:Rule val compose = navigationComposeRule()

    @Test fun hanoiFirstVisitTeachesThenScoresARealBoard() = play(Puzzle.HANOI, "Tower of Hanoi")
    @Test fun switchesFirstVisitTeachesThenScoresARealBoard() = play(Puzzle.SWITCH_GRID, "Switch Grid")
    @Test fun jugsFirstVisitTeachesThenScoresARealBoard() = play(Puzzle.WATER_JUGS, "Water Jugs")
    @Test fun pancakesFirstVisitTeachesThenScoresARealBoard() = play(Puzzle.PANCAKE_FLIP, "Pancake Flip")

    private fun play(puzzle: Puzzle, title: String) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val catalog = runBlocking { app.content.load() }
        val level = catalog.levels.single { it.puzzle == puzzle && it.tier == Tier.EASY }
        runBlocking {
            app.progress.configure(catalog, app.content.dailySchedule())
            app.progress.resetProgress(puzzle)
            app.settings.update { it.copy(onboarded = true, tutorialsSeen = Puzzle.entries.toSet() - puzzle, reduceMotion = true) }
        }
        val before = runBlocking { app.progress.completionCount.first() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForTag("home-puzzle-$puzzle", 15_000)
            compose.onNodeWithTag("home-puzzle-$puzzle").assert(hasContentDescription("$title.", substring = true))
                .performScrollTo().performClick()
            waitForTag("level-${level.id}")
            compose.onNodeWithTag("level-${level.id}").assert(hasContentDescription("Easy · Level 1")).performScrollTo().performClick()
            // A first visit opens the guided moves before the level itself.
            waitForTag("tutorial-prompt")
            compose.onNodeWithText("How to play").assertExists()
            when (puzzle) {
                Puzzle.HANOI -> listOf(TransferDisk(0, 2), TransferDisk(0, 1), TransferDisk(2, 1)).forEach(::move)
                Puzzle.SWITCH_GRID -> listOf(0, 4, 8).forEach { move(Toggle(it)) }
                Puzzle.WATER_JUGS -> { move(FillJug(0)); move(PourJug(0, 1)) }
                Puzzle.PANCAKE_FLIP -> listOf(3, 4, 2).forEach { move(FlipPrefix(it)) }
                else -> error("Unexpected family")
            }
            waitForTag("tutorial-complete")
            compose.onNodeWithText("You’ve got it!").assertExists()
            assertEquals(before, stored { app.progress.completionCount.first() })
            assertTrue(stored { app.progress.bests.first() }.none { it.levelId == level.id })
            compose.onNodeWithTag("tutorial-begin").performClick()
            waitForMoves("0 moves")
            level.reference.forEachIndexed { index, action ->
                move(action)
                if (index == level.reference.lastIndex) waitForTag("play-results")
                else waitForMoves(if (index == 0) "1 move" else "${index + 1} moves")
                if (index == 0) {
                    // Recreate through the real activity/navigation/viewmodel stack during play.
                    scenario.recreate()
                    waitForMoves("1 move")
                    // The returning board takes input again once access has been rechecked.
                    compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag("play-restart") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
                }
            }
            // The card reads as one node to a screen reader; the stars are a child of it.
            compose.onNodeWithTag("play-stars", useUnmergedTree = true).assert(hasContentDescription("3 out of 3 stars"))
            assertEquals(before + 1, stored { app.progress.completionCount.first() })
            assertEquals(3, stored { app.progress.bests.first() }.single { it.levelId == level.id }.stars)
        }
    }

    /** Every move is made by touching the board itself. */
    private fun move(move: Move) {
        when (move) {
            is TransferDisk -> {
                // The first tap lifts the top disc; the second sets it down.
                compose.onNodeWithTag("hanoi-peg-${move.from}").performClick().assertIsSelected()
                compose.onNodeWithTag("hanoi-peg-${move.to}").performClick()
            }
            is Toggle -> compose.onNodeWithTag("switch-cell-${move.index}").performClick()
            is FillJug -> compose.onNodeWithTag("jug-fill-${move.jug}").performClick()
            is EmptyJug -> compose.onNodeWithTag("jug-empty-${move.jug}").performClick()
            is PourJug -> {
                compose.onNodeWithTag("jug-${move.from}").performClick().assertIsSelected()
                compose.onNodeWithTag("jug-${move.to}").performClick()
            }
            // The n-th pancake from the top flips with everything above it.
            is FlipPrefix -> compose.onNodeWithTag("flip-${move.count}").performClick()
            else -> error("Unexpected action")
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
}
