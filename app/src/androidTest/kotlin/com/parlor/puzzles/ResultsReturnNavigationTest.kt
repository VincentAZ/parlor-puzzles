package com.parlor.puzzles

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ResultsReturnNavigationTest {
    @get:Rule val compose = navigationComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication

    @Test fun backSavesAndRestartResetsWithOneTap() {
        val preferences = runBlocking { app.settings.settings.first() }
        val catalog = runBlocking { app.content.load() }
        val level = catalog.levels.first { it.puzzle == Puzzle.HANOI && it.tier == Tier.EASY }
        runBlocking {
            app.progress.configure(catalog, app.content.dailySchedule())
            val fresh = app.progress.restart(level, app.progress.startOrResume(level).id)
            app.progress.move(level, fresh.id, level.reference.first(), 10)
            app.settings.update { it.copy(onboarded = true, tutorialsSeen = Puzzle.entries.toSet()) }
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                resume()
                awaitMoves(1)
                compose.onNodeWithText("Hint").assertDoesNotExist()
                compose.onNodeWithContentDescription("Hint").assertDoesNotExist()
                compose.onNodeWithText("Unlimited hints").assertDoesNotExist()
                compose.onNodeWithTag("play-back").assertContentDescriptionEquals("Back").performClick()
                resume()
                awaitMoves(1)
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                resume()
                awaitMoves(1)
                compose.onNodeWithTag("play-restart").assertContentDescriptionEquals("Restart").performClick()
                awaitMoves(0)
                compose.onNodeWithTag("play-undo").assertIsNotEnabled()
                val move = level.reference.first() as TransferDisk
                val peg = compose.onNodeWithTag("hanoi-peg-${move.from}")
                val from = peg.fetchSemanticsNode().boundsInRoot.center
                val to = compose.onNodeWithTag("hanoi-peg-${move.to}").fetchSemanticsNode().boundsInRoot.center
                peg.performTouchInput {
                    down(center)
                    moveBy(Offset(0f, -height * .2f))
                    moveBy(to - from)
                    up()
                }
                // Back straight after the drop still saves the move that was just made.
                compose.onNodeWithTag("play-back").performClick()
                resume()
                awaitMoves(1)
            }
        } finally { runBlocking { app.settings.replace(preferences) } }
    }

    @Test fun resumedCampaignReturnsToItsOwnCollectionAndConsumesTheDestinationOnce() {
        val preferences = runBlocking { app.settings.settings.first() }
        val catalog = runBlocking { app.content.load() }
        val level = catalog.levels.first { it.puzzle == Puzzle.HANOI && it.tier == Tier.EASY }
        val attempt = runBlocking {
            app.progress.configure(catalog, app.content.dailySchedule())
            val fresh = app.progress.restart(level, app.progress.startOrResume(level).id)
            app.progress.move(level, fresh.id, level.reference.first(), 10)
            app.settings.update { it.copy(onboarded = true, tutorialsSeen = Puzzle.entries.toSet(), reduceMotion = true) }
            fresh
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                resume()
                compose.waitUntil { compose.onAllNodesWithTag("hanoi-peg-0").fetchSemanticsNodes().isNotEmpty() }
                for ((index, action) in level.reference.drop(1).withIndex()) {
                    val move = action as TransferDisk
                    // Tap a peg to lift its top disc, then the peg it should go to.
                    compose.onNodeWithTag("hanoi-peg-${move.from}").performClick()
                    compose.onNodeWithTag("hanoi-peg-${move.to}").performClick()
                    if (index == level.reference.size - 2) compose.waitUntil(10_000) { compose.onAllNodesWithTag("play-results").fetchSemanticsNodes().isNotEmpty() }
                    else awaitMoves(index + 2)
                }
                compose.onNodeWithTag("results-back").assertTextEquals("Levels").performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("level-list").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Tower of Hanoi").assertExists()
                compose.onNodeWithTag("level-${level.id}").performScrollTo().assertIsDisplayed()
                scenario.recreate()
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("level-list").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Tower of Hanoi").assertExists()
                compose.onNodeWithTag("menu-back").performClick()
                compose.onNodeWithTag("home-settings").performClick()
                scenario.recreate()
                compose.waitUntil { compose.onAllNodesWithText("Reminders").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("level-list").assertDoesNotExist()
            }
        } finally { runBlocking { app.settings.replace(preferences) } }
    }

    @Test fun resumedDailyReturnsToDailyHistoryInsteadOfHome() {
        val preferences = runBlocking { app.settings.settings.first() }
        val daily = runBlocking {
            app.progress.configure(app.content.load(), app.content.dailySchedule())
            val session = app.progress.startDaily()
            val fresh = app.progress.restart(session.level, session.attempt.id)
            app.settings.update { it.copy(onboarded = true, tutorialsSeen = Puzzle.entries.toSet(), reduceMotion = true) }
            session.copy(attempt = fresh)
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                resume()
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("play-undo").fetchSemanticsNodes().isNotEmpty() }
                // The repository delivers a real durable daily completion while this route observes it.
                readWhileAdvancingUi { daily.level.reference.forEach { app.progress.move(daily.level, daily.attempt.id, it, 10) } }
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("results-back").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("results-back").assertTextEquals("Daily Challenge").performClick()
                // The Daily Challenge list, with this challenge's own card, not Home.
                compose.waitUntil(10_000) { dailyList(requireNotNull(daily.attempt.challengeDate)) }
                compose.onNodeWithText("Your recent days").performScrollTo().assertIsDisplayed()
                compose.onNodeWithTag("home-play").assertDoesNotExist()
                scenario.recreate()
                compose.waitUntil(10_000) { dailyList(requireNotNull(daily.attempt.challengeDate)) }
                compose.onNodeWithTag("home-play").assertDoesNotExist()
                assertEquals(daily.attempt.challengeDate, readWhileAdvancingUi { app.progress.observeAttempt(daily.attempt.id).first() }?.challengeDate)
            }
        } finally { runBlocking { app.settings.replace(preferences) } }
    }

    /** Home offers the unfinished attempt on its main button. */
    private fun resume() {
        compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag("home-play") and hasText("Continue")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("home-play").performScrollTo().performClick()
    }

    private fun awaitMoves(count: Int) = compose.waitUntil(10_000) {
        compose.onAllNodes(hasTestTag("stat-moves") and hasContentDescription(if (count == 1) "1 move" else "$count moves")).fetchSemanticsNodes().isNotEmpty()
    }

    private fun dailyList(date: String) = compose.onAllNodesWithTag("daily-$date").fetchSemanticsNodes().isNotEmpty() &&
        compose.onAllNodesWithText("Your recent days").fetchSemanticsNodes().isNotEmpty()

    /** Startup work may own the database lease until the controlled Compose dispatcher advances. */
    private fun <T> readWhileAdvancingUi(read: suspend () -> T): T {
        val scope = CoroutineScope(Dispatchers.IO)
        val pending = scope.async { withTimeout(10_000) { read() } }
        try {
            compose.waitUntil(12_000) { pending.isCompleted }
            return runBlocking { pending.await() }
        } finally { scope.cancel() }
    }
}
