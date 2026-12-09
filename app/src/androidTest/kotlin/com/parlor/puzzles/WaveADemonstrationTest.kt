package com.parlor.puzzles

import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.DemonstrationScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WaveADemonstrationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun everyAdditionalFamilyReplaysWithoutEnablingMovesOrChangingSavedProgress() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val levels = runBlocking { app.content.load() }.levels.filter { it.puzzle != Puzzle.TRAFFIC_JAM && it.tier == Tier.EASY }
        val saved = runBlocking { Triple(app.progress.player.first(), app.progress.history.first(), app.progress.bests.first()) }
        val completions = runBlocking { app.progress.completionCount.first() }
        var selected by mutableStateOf(levels.first())
        compose.setContent { ParlorTheme { key(selected.id) { DemonstrationScreen(selected, PlayerSettings(reduceMotion = true), {}) } } }
        for (level in levels) {
            compose.runOnIdle { selected = level }
            compose.waitUntil(10_000) { step(0, level.reference.size) }
            // The piece the solution moves first: a playable board would accept a move on it.
            val first = level.reference.first()
            val tags = when (val board = level.initial) {
                is TilesBoard -> listOf("tile-${(first as SlideTile).tile}")
                is BlockEscapeBoard -> listOf("block-${(first as SlideBlock).id}")
                is BoxPusherBoard -> listOf("box-cell-${board.worker}", "box-cell-${board.floor.first { it != board.worker }}")
                is PegBoard -> listOf("peg-${(first as JumpPeg).from}")
                is QueensBoard -> listOf("queen-0")
                is KnightBoard -> listOf("knight-0")
                is CrossingBoard -> listOf("actor-${board.actors.first().id}", "cross-confirm")
                is HanoiBoard -> listOf("hanoi-peg-${(first as TransferDisk).from}")
                is SwitchBoard -> listOf("switch-cell-0")
                is JugsBoard -> listOf("jug-0", "jug-fill-0")
                is PancakeBoard -> listOf("flip-${(first as FlipPrefix).count}")
                is TrafficJamBoard -> error("Wave A")
            }
            tags.forEach { assertRefusesInput(it) }
            repeat(level.reference.size) { compose.onNodeWithTag("demo-next").performClick() }
            assertTrue(step(level.reference.size, level.reference.size))
            compose.onNodeWithTag("demo-next").assertIsNotEnabled()
            compose.onNodeWithText("The demonstration is complete. Return to try your own approach.").assertExists()
        }
        assertEquals(saved, runBlocking { Triple(app.progress.player.first(), app.progress.history.first(), app.progress.bests.first()) })
        assertEquals(completions, runBlocking { app.progress.completionCount.first() })
    }

    private fun step(position: Int, last: Int) =
        compose.onAllNodes(hasTestTag("demo-step") and hasContentDescription("Step $position of $last")).fetchSemanticsNodes().isNotEmpty()

    /**
     * A replay still describes its pieces to assistive technology. It must not act on them:
     * the control is disabled, or every action it offers is refused.
     */
    private fun assertRefusesInput(tag: String) {
        val config = compose.onNodeWithTag(tag).fetchSemanticsNode().config
        if (config.contains(SemanticsProperties.Disabled)) return
        val tap = config.getOrNull(SemanticsActions.OnClick)?.action
        val moves = config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertTrue("$tag offers nothing a replay could refuse", tap != null || moves.isNotEmpty())
        compose.runOnUiThread {
            if (tap != null) assertFalse("$tag accepted a tap during the replay", tap())
            moves.forEach { assertFalse("$tag accepted: ${it.label}", it.action()) }
        }
    }
}
