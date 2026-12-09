package com.parlor.puzzles

import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class TabletLessonsTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NativeTabletDisplayRule(2f)).around(compose)

    /** The wide layout keeps the board in its own pane, with [tag] in the pane beside it. */
    private fun assertBesideTheBoard(tag: String) {
        compose.onNodeWithTag("play-wide-layout").assertExists()
        val board = compose.onNodeWithTag("play-board-pane").fetchSemanticsNode().boundsInRoot
        val controls = compose.onNodeWithTag("play-controls-pane").fetchSemanticsNode().boundsInRoot
        assertTrue("$board is beside $controls", board.right < controls.left)
        val node = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("$tag $node sits in the controls pane $controls", node.left >= controls.left && node.right <= controls.right &&
            node.top >= controls.top && node.bottom <= controls.bottom)
    }

    @Test fun tutorialAndDemonstrationKeepTheBoardBesideTheInstructionsWithoutRewards() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as ParlorApplication
        val level = runBlocking { app.content.load() }.levels.first { it.puzzle == Puzzle.TRAFFIC_JAM }
        val before = runBlocking { Triple(app.progress.player.first(), app.progress.bests.first(), app.progress.history.first()) }
        var demo by mutableStateOf(false)
        var finishes = 0
        val settings = PlayerSettings(reduceMotion = true, sfxVolume = 0f, haptics = false)
        compose.setContent { ParlorTheme { Surface {
            if (demo) DemonstrationScreen(level, settings, {})
            else PuzzleTutorial(Puzzle.QUEENS, settings, app.feedback, { finishes++ }, {})
        } } }
        assertBesideTheBoard("tutorial-prompt")
        captureTabletScreen(compose, "tablet-tutorial-200.png")
        for (cell in listOf(7, 8, 14)) compose.onNodeWithTag("queen-$cell").assertIsDisplayed().performClick()
        compose.onNodeWithTag("tutorial-complete").assertIsDisplayed()
        assertEquals(0, finishes)
        compose.onNodeWithTag("tutorial-begin").assertTextEquals("Play").performClick()
        assertEquals(1, finishes)
        compose.runOnIdle { demo = true }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("demo-step").fetchSemanticsNodes().isNotEmpty() }
        assertBesideTheBoard("demo-next")
        // The replayed board offers the first solution move to assistive technology, and refuses it.
        val first = level.reference.first() as Translate
        val offered = compose.onNodeWithTag("piece-${first.pieceId}").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertTrue(offered.isNotEmpty())
        compose.runOnUiThread { offered.forEach { assertFalse("The replay accepted: ${it.label}", it.action()) } }
        val boardBounds = compose.onNodeWithTag("piece-A").fetchSemanticsNode().boundsInRoot
        repeat(3) { compose.onNodeWithTag("demo-next").performClick() }
        compose.onNodeWithTag("demo-step").assertContentDescriptionEquals("Step 3 of ${level.reference.size}")
        assertEquals(boardBounds, compose.onNodeWithTag("piece-A").fetchSemanticsNode().boundsInRoot)
        captureTabletScreen(compose, "tablet-demonstration-200.png")
        assertEquals(before, runBlocking { Triple(app.progress.player.first(), app.progress.bests.first(), app.progress.history.first()) })
    }

}
