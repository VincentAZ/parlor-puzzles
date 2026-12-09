package com.parlor.puzzles

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.PlayScreen
import com.parlor.feature.play.PlayViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CompletionCallbackTest {
    @get:Rule val compose = createComposeRule()

    @Test fun resultsCallbackWaitsForTheFinalSlideAndFiresOnce() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val catalog = runBlocking { app.content.load() }
        val level = catalog.levels.first { it.puzzle == Puzzle.TRAFFIC_JAM && it.tier == Tier.EASY }
        val attempt = runBlocking {
            app.progress.configure(catalog, app.content.dailySchedule())
            val fresh = app.progress.restart(level, app.progress.startOrResume(level).id)
            level.reference.dropLast(1).forEach { app.progress.move(level, fresh.id, it, 10) }
            fresh
        }
        var callbacks = 0
        compose.setContent {
            ParlorTheme {
                val vm: PlayViewModel = viewModel(factory = PlayViewModel.factory(level, app.progress))
                PlayScreen(vm, PlayerSettings(sfxVolume = 0f, haptics = false, reduceMotion = false), false,
                    app.feedback, onLeave = {}, onNext = null,
                    onCompleted = { callbacks++ })
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("piece-A").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val saved = runBlocking { app.progress.move(level, attempt.id, level.reference.last(), 10) }
        assertTrue(requireNotNull(saved).completed)
        // The durable completion reaches the screen first; from that frame the results wait one 520 ms beat.
        compose.waitUntil(10_000) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodes(hasTestTag("stat-moves") and hasContentDescription("${level.reference.size} moves")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeBy(80)
        compose.onNodeWithTag("piece-A").assertExists()
        compose.onNodeWithTag("play-results").assertDoesNotExist()
        assertEquals(0, callbacks)
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithTag("play-results").assertDoesNotExist()
        assertEquals(0, callbacks)
        compose.mainClock.advanceTimeBy(160)
        compose.onNodeWithTag("play-results").assertExists()
        compose.onNodeWithText("Perfect!").assertExists()
        assertEquals(1, callbacks)
        compose.mainClock.advanceTimeBy(400)
        assertEquals(1, callbacks)
        compose.mainClock.autoAdvance = true
    }
}
