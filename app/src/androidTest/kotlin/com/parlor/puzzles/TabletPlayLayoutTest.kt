package com.parlor.puzzles

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.design.LocalGameColors
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import kotlin.math.abs

class TabletPlayLayoutTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NativeTabletDisplayRule(2f)).around(compose)

    /** Where a node was laid out, before any clipping by its parents. */
    private fun SemanticsNode.frame() = Rect(positionInRoot, size.toSize())
    private fun frame(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().frame()
    private fun assertInside(inner: Rect, outer: Rect, what: String) = assertTrue("$what $inner must lie inside $outer",
        inner.left >= outer.left - 1f && inner.top >= outer.top - 1f && inner.right <= outer.right + 1f && inner.bottom <= outer.bottom + 1f)

    /** The board never scrolls, so every part of the puzzle has to be laid out inside its pane. */
    private fun assertBoardFitsItsPane(name: String): Rect {
        val pane = frame("play-board-pane")
        val parts = compose.onAllNodes(hasAnyAncestor(hasTestTag("play-board-pane")), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("$name shows a board", parts.isNotEmpty())
        parts.forEach { assertInside(it.frame(), pane, "$name board part") }
        return pane
    }

    private fun target(level: LevelDefinition) = when (val board = level.initial) {
        is TrafficJamBoard -> "piece-${board.targetId}"
        is HanoiBoard -> "hanoi-peg-0"
        is SwitchBoard -> "switch-cell-0"
        is JugsBoard -> "jug-0"
        is PancakeBoard -> "flip-1"
        is TilesBoard -> "tile-1"
        is BlockEscapeBoard -> "block-${board.blocks.first().id}"
        is BoxPusherBoard -> "box-cell-${board.worker}"
        is PegBoard -> "peg-${board.pegs.first()}"
        is QueensBoard -> "queen-0"
        is KnightBoard -> "knight-0"
        is CrossingBoard -> "actor-${board.actors.first().id}"
    }

    @Test fun everyFamilyFitsItsBoardBesideTheControlsWithNarrowWindowFallback() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as ParlorApplication
        val levels = runBlocking { app.content.load() }.levels.groupBy { it.puzzle }.values.map { group -> group.last { it.tier == Tier.EXPERT } }
        var level by mutableStateOf(levels.first())
        var width by mutableStateOf(960.dp)
        var showingBoard by mutableStateOf(true)
        var clicks = 0
        var gold = Color.Unspecified
        compose.setContent { ParlorTheme { Surface { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            gold = LocalGameColors.current.gold
            Box(Modifier.width(width).fillMaxHeight()) {
                PlayScene(header = { Text("Tablet layout fixture", style = MaterialTheme.typography.titleLarge) },
                    status = { Text(puzzleTitle(level.puzzle)); Text("Keep the board visible while reading the controls.") },
                    board = if (showingBoard) { { key(level.id) { PuzzleBoard(level.initial, true, {}) } } } else null,
                    actions = {
                        Button(onClick = { clicks++ }, modifier = Modifier.testTag("tablet-last-control").heightIn(min = 48.dp)) { Text("Continue") }
                    }, footer = { if (!showingBoard) Box(Modifier.fillMaxWidth().height(50.dp).testTag("tablet-results-banner")) })
            }
        } } } }
        for (item in levels) {
            compose.runOnIdle { level = item }
            compose.onNodeWithTag("play-wide-layout").assertExists()
            val window = compose.onRoot().fetchSemanticsNode().frame()
            val boardPane = assertBoardFitsItsPane(item.puzzle.name)
            val controlsPane = frame("play-controls-pane")
            assertTrue("${item.puzzle} board sits beside its controls", boardPane.right < controlsPane.left)
            assertInside(boardPane, window, "${item.puzzle} board pane")
            assertInside(controlsPane, window, "${item.puzzle} controls pane")
            val target = compose.onNodeWithTag(target(item)).assertIsDisplayed()
            val before = target.fetchSemanticsNode().boundsInRoot
            // Nothing scrolls any more: the control is already on screen and using it leaves the board where it was.
            val control = compose.onNodeWithTag("tablet-last-control").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            assertInside(control.fetchSemanticsNode().frame(), controlsPane, "${item.puzzle} control")
            control.performClick()
            assertEquals(before, target.fetchSemanticsNode().boundsInRoot)
            captureTabletScreen(compose, "tablet-${item.puzzle.name.lowercase()}-200.png")
            if (item.initial is QueensBoard) {
                val fixed = (item.initial as QueensBoard).fixed.first()
                val pixels = compose.onNodeWithTag("queen-$fixed").captureToImage().toPixelMap()
                // A brass stud beside the piece marks a queen that came with the board.
                val stud = pixels[(pixels.width * .77f).toInt(), (pixels.height * .77f).toInt()]
                assertTrue("Fixed queen keeps its brass stud at 200% text: $stud, expected $gold",
                    abs(stud.red - gold.red) < .08f && abs(stud.green - gold.green) < .08f && abs(stud.blue - gold.blue) < .08f)
            }
        }
        assertEquals(12, clicks)
        compose.runOnIdle { level = levels.first { it.puzzle == Puzzle.TRAFFIC_JAM }; width = 600.dp }
        compose.onNodeWithTag("play-single-layout").assertExists()
        compose.onNodeWithTag("play-controls-pane").assertDoesNotExist()
        compose.onNodeWithTag("piece-A").assertIsDisplayed()
        val narrowBoard = assertBoardFitsItsPane("narrow Traffic Jam")
        val below = compose.onNodeWithTag("tablet-last-control").assertIsDisplayed().fetchSemanticsNode().frame()
        assertTrue("A narrow window stacks the controls under the board", narrowBoard.bottom <= below.top)
        compose.runOnIdle { width = 960.dp }
        compose.onNodeWithTag("play-wide-layout").assertExists()
        compose.onNodeWithTag("piece-A").assertIsDisplayed()
        assertBoardFitsItsPane("restored Traffic Jam")
        compose.runOnIdle { showingBoard = false }
        compose.onNodeWithTag("play-single-layout").assertExists()
        compose.onNodeWithTag("tablet-last-control").assertIsDisplayed()
        val action = compose.onNodeWithTag("tablet-last-control").fetchSemanticsNode().boundsInRoot
        val banner = compose.onNodeWithTag("tablet-results-banner").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(action.bottom <= banner.top)
    }
}
