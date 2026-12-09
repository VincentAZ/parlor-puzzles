package com.parlor.puzzles

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.data.ContentRepository
import com.parlor.core.model.*
import com.parlor.feature.library.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.RuleChain
import java.io.File

class LevelSelectScreenTest {
    private val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NativeCompactDisplayRule()).around(compose)
    private val source by lazy { runBlocking { ContentRepository(context).load() } }
    // Layout/load fixture only. These repeated boards never enter the shipped content catalog.
    private val fixture by lazy {
        val sample = source.levels.first { it.puzzle == Puzzle.TRAFFIC_JAM }
        Catalog(levels = Tier.entries.flatMap { tier -> (1..20).map { order -> sample.copy(id = "layout-${tier.name.lowercase()}-$order", tier = tier, order = order) } })
    }
    private fun reveal(id: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("level-list").performScrollToNode(hasTestTag("level-$id"))
        return compose.onNodeWithTag("level-$id")
    }
    private fun tierName(tier: Tier) = when (tier) { Tier.EASY -> "Easy"; Tier.MEDIUM -> "Medium"; Tier.HARD -> "Hard"; Tier.EXPERT -> "Expert" }
    private fun capture(name: String) {
        compose.waitForIdle(); SystemClock.sleep(400)
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        File(context.filesDir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
    }

    /**
     * The level list is one plain scrolling grid now (no lazy list, no Difficulty jump): every tile is in the tree,
     * numbered 1..80 in play order, the last one is reachable by scrolling and stays put across recreation.
     */
    @Test fun eightyNumberedTilesAndLastLevelSurvivesRecreationWithoutCoveringNavigationOrAds() {
        var locked: LevelDefinition? = null
        var plays = 0
        var backs = 0
        val restoration = StateRestorationTester(compose)
        restoration.setContent { ParlorTheme { Surface {
            LevelSelectScreen(fixture, Puzzle.TRAFFIC_JAM, emptyList(), emptyMap(), false, { plays++ }, {}, {}, { backs++ },
                onLockedLevel = { locked = it }, banner = { Box(Modifier.fillMaxWidth().height(50.dp).testTag("fixture-banner")) })
        } } }
        val cards = SemanticsMatcher("level card") { it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("level-layout-") }
        assertEquals(80, compose.onAllNodes(cards).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription("0 / 240").assertExists()
        // Running numbers across tiers, in tier then order sequence.
        val ordered = fixture.levels.sortedWith(compareBy({ it.tier }, { it.order }))
        ordered.forEachIndexed { index, level ->
            compose.onNodeWithTag("level-${level.id}").assertContentDescriptionEquals("${tierName(level.tier)} · Level ${index + 1}")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Not played yet"))
        }
        val last = fixture.levels.last()
        reveal(last.id).assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertNull(locked); assertEquals(1, plays)
        val cardBounds = compose.onNodeWithTag("level-${last.id}").fetchSemanticsNode().boundsInRoot
        val bannerBounds = compose.onNodeWithTag("fixture-banner").fetchSemanticsNode().boundsInRoot
        assertTrue(cardBounds.bottom <= bannerBounds.top + 1)
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("level-${last.id}").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        capture("levels-80-last-compact-200.png")
        reveal(fixture.levels.first().id).assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick(); assertEquals(1, backs)
    }

    @Test fun allTiersStayPlayableWithNoProgressOwnershipOrTemporaryGrant() {
        var pro by mutableStateOf(false)
        var now = 1_000L
        val played = mutableListOf<String>()
        val locked = mutableListOf<String>()
        compose.setContent { ParlorTheme { Surface {
            LevelSelectScreen(fixture, Puzzle.TRAFFIC_JAM, emptyList(), emptyMap(), pro,
                { played += it.id }, {}, {}, {}, onLockedLevel = { locked += it.id }, wallTime = { now })
        } } }
        for (tier in Tier.entries) {
            val id = fixture.levels.last { it.tier == tier }.id
            reveal(id).assertIsDisplayed().performClick()
            assertEquals(id, played.last())
        }
        compose.runOnIdle { now = Long.MAX_VALUE; pro = true }
        reveal("layout-expert-20").performClick()
        compose.runOnIdle { pro = false }
        reveal("layout-expert-20").performClick()
        assertEquals("layout-expert-20", played.last())
        assertTrue(locked.isEmpty())
        compose.onNodeWithText("A little more practice").assertDoesNotExist()
    }

    @Test fun everyBestUnitAndEarnedStarsRemainReadableWithTheLockAfterProRevocationInRtl() {
        val samples = ScoringUnit.entries.map { unit -> source.levels.first { it.scoringUnit == unit }.copy(tier = Tier.HARD, order = 20) }
        val catalog = Catalog(levels = samples)
        var level by mutableStateOf(samples.first())
        var pro by mutableStateOf(true)
        val bests = samples.map { LevelBest(it.id, 3, 350, 45_000, 17, "2026-09-28") }
        compose.setContent { ParlorTheme { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface { key(level.id) { LevelSelectScreen(catalog, level.puzzle, bests, emptyMap(), pro, {}, {}, {}, {}) } }
        } } }
        samples.forEach { sample ->
            compose.runOnIdle { level = sample; pro = true }
            val best = when (sample.scoringUnit) {
                ScoringUnit.MOVES -> "Best: 17 moves"
                ScoringUnit.PUSHES -> "Best: 17 pushes"
                ScoringUnit.SCENARIO_MINUTES -> "Best: 17 crossing minutes"
                ScoringUnit.TIME, ScoringUnit.TIME_AND_BACKTRACKS -> "Best time: 45 seconds"
            }
            val number = samples.filter { it.puzzle == sample.puzzle }.sortedWith(compareBy({ it.tier }, { it.order })).indexOf(sample) + 1
            reveal(sample.id).assertContentDescriptionEquals("Hard · Level $number")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "3 of 3 stars. $best"))
            compose.runOnIdle { pro = false }
            reveal(sample.id).assertIsDisplayed().assertContentDescriptionEquals("Hard · Level $number")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "3 of 3 stars. $best"))
            capture("levels-${sample.scoringUnit.name.lowercase()}-rtl-compact-200.png")
            // The tile's tier/number/star texts are cleared from semantics (the tile speaks for them), so the old
            // "Level 20" text-overflow check has no node to read; check instead that the tile is a full target inside the window.
            val window = compose.onRoot().fetchSemanticsNode().boundsInRoot
            val tile = compose.onNodeWithTag("level-${sample.id}").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                .fetchSemanticsNode().boundsInRoot
            assertTrue("Tile leaves the window: $tile in $window", tile.left >= window.left && tile.right <= window.right)
        }
    }

    /** The Difficulty dialog and empty-tier notices were removed; an empty puzzle still offers How to play and Back. */
    @Test fun emptyPuzzleKeepsTutorialAndBackReachableAcrossRecreation() {
        var tutorial: Puzzle? = null
        var backs = 0
        val restoration = StateRestorationTester(compose)
        restoration.setContent { ParlorTheme { Surface {
            LevelSelectScreen(Catalog(levels = emptyList()), Puzzle.HANOI, emptyList(), emptyMap(), false, {}, { tutorial = it }, {}, { backs++ })
        } } }
        compose.onNodeWithTag("level-tutorial").assertContentDescriptionEquals("How to play Tower of Hanoi")
            .assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(Puzzle.HANOI, tutorial)
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Tower of Hanoi").assertIsDisplayed()
        compose.onNodeWithContentDescription("0 / 0").assertExists()
        compose.onAllNodes(SemanticsMatcher("level tile") { it.config.getOrElse(SemanticsProperties.TestTag) { "" }.let { tag ->
            tag.startsWith("level-") && tag != "level-list" && tag != "level-tutorial" } }).assertCountEquals(0)
        capture("levels-empty-compact-200.png")
        compose.onNodeWithContentDescription("Back").performClick(); assertEquals(1, backs)
    }
}
