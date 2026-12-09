package com.parlor.puzzles

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.game.*
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.PuzzleBoard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/** Native 320 x 640 dp, 200% fonts, RTL chrome and canonical puzzle coordinates. */
class RtlCompactBoardTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NativeCompactDisplayRule()).around(compose)

    /** Boards fill their parent: the whole screen inside the system bars and a 16 dp margin. */
    private fun host(board: () -> BoardState, onMove: (Move) -> Unit) {
        compose.setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            ParlorTheme { Surface { Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp).testTag("board-space")) {
                PuzzleBoard(board(), true, onMove)
            } } }
        } }
    }
    /** A control that is on screen and inside the space the board was given. */
    private fun target(tag: String): SemanticsNodeInteraction {
        val space = compose.onNodeWithTag("board-space").fetchSemanticsNode().boundsInRoot
        val node = compose.onNodeWithTag(tag).assertIsDisplayed()
        val bounds = node.fetchSemanticsNode().boundsInRoot
        assertTrue("$tag stays inside the board's space", bounds.left >= space.left - .5f && bounds.top >= space.top - .5f &&
            bounds.right <= space.right + .5f && bounds.bottom <= space.bottom + .5f)
        return node
    }

    @Test fun everyExpertFamilyShowsWholeAndKeepsItsSpatialOrder() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val levels = runBlocking { app.content.load() }.levels.groupBy { it.puzzle }.values.map { it.last { level -> level.tier == Tier.EXPERT } }
        assertEquals(Puzzle.entries.toSet(), levels.map { it.puzzle }.toSet())
        var level by mutableStateOf(levels.first())
        host({ level.initial }) {}
        for (item in levels) {
            compose.runOnIdle { level = item }
            // Every control of the family, so that "whole" means the far corner as much as the first cell.
            val all: List<String>
            // Two controls whose model order is left-to-right; it must stay so under an RTL interface.
            val pair: Pair<String, String>?
            when (val state = item.initial) {
                is TrafficJamBoard -> {
                    all = state.pieces.map { "piece-${it.id}" }
                    pair = state.pieces.firstNotNullOfOrNull { a -> state.pieces.firstOrNull { b -> a.x + (if (a.axis == Axis.HORIZONTAL) a.length else 1) <= b.x }
                        ?.let { b -> "piece-${a.id}" to "piece-${b.id}" } }
                }
                is HanoiBoard -> { all = state.pegs.indices.map { "hanoi-peg-$it" }; pair = "hanoi-peg-0" to "hanoi-peg-1" }
                is SwitchBoard -> { all = state.lights.indices.map { "switch-cell-$it" }; pair = "switch-cell-0" to "switch-cell-1" }
                is JugsBoard -> {
                    all = state.capacities.indices.flatMap { listOf("jug-$it", "jug-fill-$it", "jug-empty-$it") }
                    pair = "jug-0" to "jug-1"
                }
                is PancakeBoard -> { all = state.stack.indices.map { "flip-${it + 1}" }; pair = null }
                is TilesBoard -> {
                    all = state.tiles.filter { it != 0 }.map { "tile-$it" }
                    // The gap has no node, so take the first two neighbouring tiles of one row.
                    val left = state.tiles.indices.first { it % state.side < state.side - 1 && state.tiles[it] != 0 && state.tiles[it + 1] != 0 }
                    pair = "tile-${state.tiles[left]}" to "tile-${state.tiles[left + 1]}"
                }
                is BlockEscapeBoard -> {
                    all = state.blocks.map { "block-${it.id}" }
                    pair = state.blocks.firstNotNullOfOrNull { a -> state.blocks.firstOrNull { b -> a.x + a.width <= b.x }?.let { b -> "block-${a.id}" to "block-${b.id}" } }
                }
                is BoxPusherBoard -> {
                    all = state.floor.map { "box-cell-$it" }
                    val left = state.floor.first { it + 1 in state.floor && it / state.width == (it + 1) / state.width }
                    pair = "box-cell-$left" to "box-cell-${left + 1}"
                }
                is PegBoard -> {
                    val geometry = pegGeometry(state.layout)
                    all = geometry.holes.map { "peg-$it" }
                    val left = geometry.holes.sorted().first { it + 1 in geometry.holes && it / geometry.width == (it + 1) / geometry.width }
                    pair = "peg-$left" to "peg-${left + 1}"
                }
                is QueensBoard -> { all = (0 until state.side * state.side).map { "queen-$it" }; pair = "queen-0" to "queen-1" }
                is KnightBoard -> { all = (0 until state.side * state.side).map { "knight-$it" }; pair = "knight-0" to "knight-1" }
                is CrossingBoard -> {
                    all = state.actors.map { "actor-${it.id}" } + "cross-confirm"
                    pair = "actor-${state.actors[0].id}" to "actor-${state.actors[1].id}"
                }
            }
            assertTrue("${item.puzzle}: the board has controls", all.isNotEmpty())
            for (tag in all) target(tag)
            if (item.puzzle != Puzzle.PANCAKE_FLIP) assertNotNull("${item.puzzle}: a left-to-right pair exists", pair)
            pair?.let { (first, second) ->
                assertTrue("${item.puzzle}: column order matches the model",
                    target(first).fetchSemanticsNode().boundsInRoot.right <= target(second).fetchSemanticsNode().boundsInRoot.left + 1f)
            }
            compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
            captureTabletScreen(compose, "rtl-${item.puzzle.name.lowercase()}-compact-200.png")
        }
    }

    @Test fun wholeEightByEightBoardsReachTheirFarCornersWithoutPanningOrChangingTheBoard() {
        var board by mutableStateOf<BoardState>(SwitchBoard(8, List(64) { it == 63 }))
        val moves = mutableListOf<Move>()
        host({ board }) { moves += it }
        for (kind in listOf("switch", "queens")) {
            if (kind == "queens") compose.runOnIdle { board = QueensBoard(8, emptyList()) }
            val before = board
            val prefix = if (kind == "switch") "switch-cell" else "queen"
            // The overview, magnifier and pan arrows are gone: all sixty-four squares are laid out at once.
            for (name in listOf("View left", "View right", "View up", "View down", "Magnify board", "Show whole board"))
                compose.onNodeWithContentDescription(name).assertDoesNotExist()
            compose.onNodeWithTag("$kind-overview").assertDoesNotExist()
            compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
            for (index in 0 until 64) target("$prefix-$index")
            val first = compose.onNodeWithTag("$prefix-0").fetchSemanticsNode().boundsInRoot
            val cell = first.width
            for (index in listOf(7, 56, 63)) {
                val bounds = compose.onNodeWithTag("$prefix-$index").fetchSemanticsNode().boundsInRoot
                assertEquals("$kind $index: columns run left to right", first.left + index % 8 * cell, bounds.left, 2f)
                assertEquals("$kind $index: rows run top to bottom", first.top + index / 8 * cell, bounds.top, 2f)
            }
            // Looking at the far corner changes nothing; touching it makes exactly that square's move.
            compose.runOnIdle { assertEquals(before, board); assertTrue(moves.isEmpty()) }
            target("$prefix-63").performClick()
            compose.runOnIdle {
                assertEquals(listOf(if (kind == "switch") Toggle(63) else PlaceQueen(63)), moves)
                assertEquals(before, board)
                moves.clear()
            }
            captureTabletScreen(compose, "rtl-$kind-whole-compact-200.png")
        }
    }
}
