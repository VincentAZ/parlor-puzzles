package com.parlor.puzzles

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.data.ContentRepository
import com.parlor.core.model.*
import com.parlor.feature.library.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.io.File

class HomeRoomTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NativeCompactDisplayRule()).around(compose)
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val catalog by lazy { runBlocking { ContentRepository(context).load() } }
    private val names = mapOf(Puzzle.TRAFFIC_JAM to "Traffic Jam", Puzzle.HANOI to "Tower of Hanoi", Puzzle.SLIDING_TILES to "Sliding Tiles",
        Puzzle.BLOCK_ESCAPE to "Block Escape", Puzzle.BOX_PUSHER to "Box Pusher", Puzzle.SWITCH_GRID to "Switch Grid",
        Puzzle.PEG_SOLITAIRE to "Peg Solitaire", Puzzle.QUEENS to "Queens", Puzzle.KNIGHTS_TOUR to "Knight’s Tour",
        Puzzle.WATER_JUGS to "Water Jugs", Puzzle.CROSSINGS to "Crossings", Puzzle.PANCAKE_FLIP to "Pancake Flip")
    /** Play order, written out here so the hero button is checked against the rule and not against the app's own helper. */
    private fun playOrder() = Puzzle.entries.flatMap { puzzle ->
        catalog.levels.filter { it.puzzle == puzzle }.sortedWith(compareBy({ it.tier }, { it.order }))
    }

    @Test fun bothLayoutsKeepAllCollectionsReachableAtNativeLargeTextWithCampaignOnlyProgress() {
        var simple by mutableStateOf(false)
        var rtl by mutableStateOf(false)
        var bests by mutableStateOf(emptyList<LevelBest>())
        var resume by mutableStateOf<Attempt?>(null)
        val chosen = mutableListOf<Puzzle>()
        val played = mutableListOf<String>()
        var daily = 0
        compose.setContent { ParlorTheme { Surface {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
                    HomeContent(catalog, bests, resume, emptyList(), "2026-09-28", simple, onPlay = { played += it.id },
                        onResumeDaily = { fail("No daily attempt is in progress") }, onPuzzle = { chosen += it }, onDaily = { daily++ })
                }
            }
        } } }
        val puzzles = catalog.levels.map { it.puzzle }.distinct()
        assertEquals(Puzzle.entries.toSet(), puzzles.toSet())
        fun assertSolved(puzzle: Puzzle, done: Int) {
            val total = catalog.levels.count { it.puzzle == puzzle }
            compose.onNodeWithTag("home-puzzle-$puzzle").performScrollTo().assertIsDisplayed()
                .assertContentDescriptionEquals("${names.getValue(puzzle)}. $done of $total solved")
            compose.onNodeWithTag("home-progress-$puzzle", useUnmergedTree = true).assertIsDisplayed()
        }
        fun play(label: String): String {
            compose.onNodeWithTag("home-play").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
                .assertTextEquals(label).performClick()
            return played.last()
        }
        puzzles.forEach { assertSolved(it, 0) }
        assertEquals(playOrder().first().id, play("Play"))
        val traffic = catalog.levels.filter { it.puzzle == Puzzle.TRAFFIC_JAM }
        val queen = catalog.levels.first { it.puzzle == Puzzle.QUEENS }
        val one = LevelBest(traffic.first().id, 1, 100, 100_000, 30, "2026-09-28")
        compose.runOnIdle {
            bests = listOf(one, one.copy(stars = 3, points = 350), // Duplicate deliveries still count one level.
                one.copy(levelId = traffic.last().id), one.copy(levelId = queen.id), one.copy(levelId = "uninstalled-content"))
        }
        // Three catalog levels are solved; the stray row for content that is not installed adds to no shelf.
        puzzles.forEach { assertSolved(it, when (it) { Puzzle.TRAFFIC_JAM -> 2; Puzzle.QUEENS -> 1; else -> 0 }) }
        val next = playOrder().first { it.id !in setOf(traffic.first().id, traffic.last().id, queen.id) }
        for (plain in listOf(false, true)) {
            compose.runOnIdle { simple = plain; rtl = plain }
            assertEquals(next.id, play("Play"))
            if (plain) compose.onNodeWithTag("home-room-scene", useUnmergedTree = true).assertDoesNotExist()
            else compose.onNodeWithTag("home-room-scene", useUnmergedTree = true).assertExists()
            val window = compose.onRoot().fetchSemanticsNode().boundsInRoot
            puzzles.forEach { puzzle ->
                val card = compose.onNodeWithTag("home-puzzle-$puzzle")
                // Two cards share a shelf on a 320 dp phone; each stays a comfortable target inside the window.
                card.performScrollTo().assertIsDisplayed().assertWidthIsAtLeast(120.dp).assertHeightIsAtLeast(48.dp).performClick()
                assertEquals(puzzle, chosen.last())
                val bounds = card.fetchSemanticsNode().boundsInRoot
                assertTrue("$puzzle leaves the window: $bounds in $window", bounds.left >= window.left && bounds.right <= window.right)
                val art = hasTestTag("home-object-$puzzle") and hasAnyAncestor(hasTestTag("home-puzzle-$puzzle"))
                if (plain) compose.onNode(art, useUnmergedTree = true).assertDoesNotExist()
                else compose.onNode(art, useUnmergedTree = true).assertExists()
            }
            assertEquals(12, chosen.takeLast(12).toSet().size)
            // Overflow is judged on what is drawn: no line may be wider than the text node, and no text may be cut off at the
            // bottom. (TextLayoutResult.didOverflowWidth alone misreports the letter-spaced hero eyebrow, which a screenshot
            // shows whole: its paragraph is laid out at the full column width while the node wraps the text.) One-line texts
            // the design ellipsizes on purpose (the Daily card's teaser) are allowed to end in "…", since their semantics keep
            // the full text; anything cut off without an ellipsis is a failure.
            fun ellipsized(layout: TextLayoutResult) = (0 until layout.lineCount).any { layout.isLineEllipsized(it) }
            fun clipped(layout: TextLayoutResult) = (layout.didOverflowHeight && !ellipsized(layout)) ||
                (0 until layout.lineCount).any { line -> layout.getLineRight(line) - layout.getLineLeft(line) > layout.size.width + 1f }
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
                .fetchSemanticsNodes().forEach { node ->
                    val layouts = mutableListOf<TextLayoutResult>()
                    node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                    if (layouts.any(::clipped)) capture("home-overflow.png")
                    if (rtl) layouts.forEach { assertEquals("English fallback must retain word/number order", ResolvedTextDirection.Ltr, it.getParagraphDirection(0)) }
                    assertTrue("Overflow: " + layouts.map { layout -> "${layout.layoutInput.text.text} size=${layout.size} lines=" +
                        (0 until layout.lineCount).map { layout.getLineRight(it) - layout.getLineLeft(it) } + " height=${layout.didOverflowHeight} ellipsized=${ellipsized(layout)}" },
                        layouts.none(::clipped))
                }
            compose.onNodeWithTag("home-puzzle-QUEENS").performScrollTo()
            capture("home-${if (plain) "simple-rtl" else "room"}-compact-200.png")
            compose.onNodeWithTag("home-daily").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        }
        assertEquals(2, daily)
        // An unfinished attempt takes over the hero button and opens its own level.
        val hanoi = catalog.levels.first { it.puzzle == Puzzle.HANOI }
        compose.runOnIdle { resume = Attempt.start("home-resume", hanoi) }
        assertEquals(hanoi.id, play("Continue"))
        compose.runOnIdle { resume = null; bests = emptyList() }
        assertSolved(Puzzle.TRAFFIC_JAM, 0)
        assertSolved(Puzzle.QUEENS, 0)
        assertEquals(playOrder().first().id, play("Play"))
    }

    private fun capture(name: String) {
        compose.waitForIdle(); SystemClock.sleep(250)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.filesDir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
    }
}
