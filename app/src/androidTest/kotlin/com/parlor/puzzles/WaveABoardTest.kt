package com.parlor.puzzles

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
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
import java.io.File

/** 320-dp phone content width (288 after margins), 200% type and actual semantic controls. */
class WaveABoardTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var level: LevelDefinition
    private var board by mutableStateOf<BoardState?>(null)
    private var actions = 0

    private fun show(id: String) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        level = runBlocking { app.content.load() }.levels.single { it.id == id }
        board = level.initial
        compose.setContent {
            ParlorTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    Surface {
                        // The board fills what the margins leave and shows whole; nothing scrolls or pans.
                        Box(Modifier.size(320.dp, 640.dp).padding(16.dp).testTag("board-space")) {
                            PuzzleBoard(requireNotNull(board), true, {
                                board = requireNotNull(engineFor(level.puzzle).apply(requireNotNull(board), it))
                                actions++
                            })
                        }
                    }
                }
            }
        }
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
    /** A busy emulator can take longer than the library's two seconds to commit the frame being captured. */
    private fun SemanticsNodeInteraction.image(): ImageBitmap {
        repeat(5) { try { return captureToImage() } catch (_: ComposeTimeoutException) { } }
        return captureToImage()
    }
    private fun save(name: String) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(app.filesDir, "wave-a-$name.png")
        file.outputStream().use { compose.onRoot().image().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun eightByEightSwitchesShowWholeAndSolveByTappingEachLamp() {
        show("switch-046")
        save("switch-compact-200")
        // All sixty-four lamps are laid out at once, in reading order, with no overview or pan controls.
        for (index in 0 until 64) target("switch-cell-$index")
        val first = compose.onNodeWithTag("switch-cell-0").fetchSemanticsNode().boundsInRoot
        val last = compose.onNodeWithTag("switch-cell-63").fetchSemanticsNode().boundsInRoot
        assertEquals(first.left + 7 * first.width, last.left, 2f)
        assertEquals(first.top + 7 * first.height, last.top, 2f)
        compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
        compose.runOnIdle { assertEquals(level.initial, board); assertEquals(0, actions) }
        for (action in level.reference.filterIsInstance<Toggle>()) {
            val row = action.index / 8
            val column = action.index % 8
            val lit = (board as SwitchBoard).lights[action.index]
            target("switch-cell-${action.index}")
                .assert(hasContentDescription("Row ${row + 1}, column ${column + 1}"))
                .assert(hasStateDescription(if (lit) "Light on" else "Light off"))
                .performClick()
            compose.runOnIdle { assertEquals(!lit, (board as SwitchBoard).lights[action.index]) }
        }
        compose.runOnIdle { assertTrue(SwitchEngine.isGoal(requireNotNull(board))); assertEquals(level.par, actions) }
    }

    @Test fun fourPegHanoiCanBeCompletedByTappingPegsAndThroughAccessibleActions() {
        show("hanoi-011")
        save("hanoi-compact-200")
        for (peg in 0..3) target("hanoi-peg-$peg")
        for ((step, move) in level.reference.filterIsInstance<TransferDisk>().withIndex()) {
            val before = board as HanoiBoard
            val source = target("hanoi-peg-${move.from}").assertIsNotSelected()
            if (step % 2 == 0) {
                // Alternate the two ways to move a disc: an accessibility action on its peg …
                val options = source.fetchSemanticsNode().config[SemanticsActions.CustomActions]
                compose.runOnIdle { assertTrue(options.single { it.label.endsWith("peg ${move.to + 1}.") }.action()) }
            } else {
                // … and a tap that lifts the top disc, then a tap on the peg that receives it.
                source.performClick()
                source.assertIsSelected()
                compose.runOnIdle { assertEquals(before, board); assertEquals(step, actions) }
                target("hanoi-peg-${move.to}").assertIsNotSelected().performClick()
            }
            compose.runOnIdle { assertEquals(HanoiEngine.apply(before, move), board); assertEquals(step + 1, actions) }
        }
        compose.runOnIdle { assertTrue(HanoiEngine.isGoal(requireNotNull(board))); assertEquals(level.par, actions) }
    }

    @Test fun threeJugsHaveDistinctAccessibleVolumesAndPourByTouchOrAccessibleAction() {
        show("jugs-039")
        save("jugs-compact-200")
        val capacities = (level.initial as JugsBoard).capacities
        for (jug in capacities.indices) {
            target("jug-$jug").assert(hasContentDescription("Jug ${jug + 1}, holding 0 of ${capacities[jug]} units."))
            target("jug-fill-$jug"); target("jug-empty-$jug")
        }
        assertEquals(capacities.size, capacities.distinct().size)
        for ((step, move) in level.reference.withIndex()) {
            val before = board as JugsBoard
            val from = when (move) { is FillJug -> move.jug; is EmptyJug -> move.jug; is PourJug -> move.from; else -> error("jug action") }
            if (step % 4 < 2) {
                // Alternate, two moves at a time, the two ways to play: an accessibility action on the jug …
                val options = target("jug-$from").fetchSemanticsNode().config[SemanticsActions.CustomActions]
                val label = when (move) { is FillJug -> "Fill jug ${from + 1}."; is EmptyJug -> "Empty jug ${from + 1}."; is PourJug -> "Pour from jug ${from + 1} into jug ${move.to + 1}."; else -> error("jug action") }
                compose.runOnIdle { assertTrue(options.single { it.label == label }.action()) }
            } else when (move) {
                // … and the touch controls: the drop above, the drain below, or one jug then the other.
                is FillJug -> target("jug-fill-$from").performClick()
                is EmptyJug -> target("jug-empty-$from").performClick()
                is PourJug -> {
                    target("jug-$from").assertIsNotSelected().performClick()
                    compose.onNodeWithTag("jug-$from").assertIsSelected()
                    compose.runOnIdle { assertEquals(before, board) }
                    target("jug-${move.to}").performClick()
                }
                else -> error("jug action")
            }
            compose.runOnIdle { assertEquals(JugsEngine.apply(before, move), board); assertEquals(step + 1, actions) }
            val now = board as JugsBoard
            compose.onNodeWithTag("jug-$from").assert(hasContentDescription("Jug ${from + 1}, holding ${now.amounts[from]} of ${capacities[from]} units."))
        }
        compose.runOnIdle { assertTrue(JugsEngine.isGoal(requireNotNull(board))); assertEquals(level.par, actions) }
    }

    @Test fun twelvePancakesCanBeFlippedByTappingThePancakeAboveTheSpatula() {
        show("pancake-031")
        save("pancake-compact-200")
        // Every pancake is its own control; the top one alone has nothing above it to turn over.
        for (position in 1..12) target("flip-$position")
        compose.onNodeWithTag("flip-1").performClick()
        compose.runOnIdle { assertEquals(level.initial, board); assertEquals(0, actions) }
        for (move in level.reference.filterIsInstance<FlipPrefix>()) {
            val before = (board as PancakeBoard).stack
            target("flip-${move.count}").assert(hasContentDescription("Pancake ${before[move.count - 1]}, position ${move.count} from the top"))
                .performClick()
            compose.runOnIdle { assertEquals(before.take(move.count).reversed() + before.drop(move.count), (board as PancakeBoard).stack) }
        }
        compose.runOnIdle { assertTrue(PancakeEngine.isGoal(requireNotNull(board))); assertEquals(level.par, actions) }
    }

    private fun hasStateDescription(value: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value)
}
