package com.parlor.puzzles

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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

class WaveCBoardTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var level:LevelDefinition
    private var attempt by mutableStateOf<Attempt?>(null)
    private var refusals=0
    private fun show(id:String) {
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        level=runBlocking {app.content.load()}.levels.single {it.id==id}
        attempt=Attempt.start("compact-c",level)
        compose.setContent {ParlorTheme {
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,2f)) {
                // The board fills what the margins leave and shows whole; nothing scrolls or pans.
                Surface {Box(Modifier.size(320.dp,640.dp).padding(16.dp).testTag("board-space")) {
                    val saved=requireNotNull(attempt)
                    PuzzleBoard(saved.board,!saved.completed,
                        {attempt=requireNotNull(Session.move(engineFor(level.puzzle),saved,it))},onIllegal={refusals++})
                }}
            }
        }}
    }
    /** A square or token that is on screen and inside the space the board was given. */
    private fun target(tag:String):SemanticsNodeInteraction {
        val space=compose.onNodeWithTag("board-space").fetchSemanticsNode().boundsInRoot
        val node=compose.onNodeWithTag(tag).assertIsDisplayed()
        val bounds=node.fetchSemanticsNode().boundsInRoot
        assertTrue("$tag stays inside the board's space",bounds.left>=space.left-.5f&&bounds.top>=space.top-.5f&&
            bounds.right<=space.right+.5f&&bounds.bottom<=space.bottom+.5f)
        return node
    }
    private fun center(tag:String)=compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center
    /** A busy emulator can take longer than the library's two seconds to commit the frame being captured. */
    private fun SemanticsNodeInteraction.image():ImageBitmap {
        repeat(5) {try {return captureToImage()} catch(_:ComposeTimeoutException) {}}
        return captureToImage()
    }
    private fun capture(name:String) {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        File(context.filesDir,"wave-c-$name.png").outputStream().use {compose.onRoot().image().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun diamondPegsShowWholeAndCompleteWithAccessibleJumps() {
        show("pegs-031")
        val geometry=pegGeometry((level.initial as PegBoard).layout)
        capture("pegs-compact-200")
        // Every hole of the diamond is on the table at once; there is no overview to pan.
        for(hole in geometry.holes) target("peg-$hole")
        compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
        compose.runOnIdle {assertEquals(level.initial,attempt!!.board)}
        for(move in level.reference.filterIsInstance<JumpPeg>()) {
            val source=target("peg-${move.from}")
            val label="Jump from row ${move.from/geometry.width+1}, column ${move.from%geometry.width+1} to row ${move.to/geometry.width+1}, column ${move.to%geometry.width+1}."
            val actions=source.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            compose.runOnIdle {assertTrue(actions.single {it.label==label}.action())}
        }
        compose.runOnIdle {assertTrue(attempt!!.completed);assertEquals(level.par,attempt!!.scoredMoves)}
    }

    @Test fun triangularPegJumpsUseBothDragAxesAtLargeTextSize() {
        show("pegs-011");capture("triangle-compact-200")
        var slanted=0
        for(move in level.reference.filterIsInstance<JumpPeg>()) {
            // Drag the peg itself from its hole to the landing hole, wherever the triangle puts them.
            val jump=center("peg-${move.to}")-center("peg-${move.from}")
            if(kotlin.math.abs(jump.x)>1f&&kotlin.math.abs(jump.y)>1f) slanted++
            val before=attempt!!.board
            target("peg-${move.from}").performTouchInput {swipe(center,center+jump,durationMillis=400)}
            compose.runOnIdle {assertEquals(PegEngine.apply(before,move),attempt!!.board)}
        }
        assertTrue("The route includes jumps along the triangle's slanted rows",slanted>0)
        compose.runOnIdle {assertTrue(attempt!!.completed);assertEquals(level.par,attempt!!.scoredMoves);assertEquals(0,refusals)}
    }

    @Test fun constrainedEightQueensKeepFixedPiecesAndReachEveryPlacement() {
        show("queens-024");capture("queens-compact-200")
        val initial=attempt!!.board as QueensBoard
        for(cell in 0 until 64) target("queen-$cell")
        val fixed=initial.fixed.first()
        target("queen-$fixed").assert(hasContentDescription("Fixed queen, row ${fixed/8+1}, column ${fixed%8+1}.")).performClick()
        compose.runOnIdle {assertEquals(initial,attempt!!.board);assertEquals(1,refusals)}
        // A blocked square and a square the fixed queen attacks are refused as well.
        target("queen-${initial.blocked.first()}").performClick()
        val attacked=(0 until 64).first {it!=fixed&&it !in initial.blocked&&QueensEngine.attacks(8,fixed,it)}
        target("queen-$attacked").performClick()
        compose.runOnIdle {assertEquals(initial,attempt!!.board);assertEquals(3,refusals)}
        for(move in level.reference.filterIsInstance<PlaceQueen>()) target("queen-${move.cell}").performClick()
        compose.runOnIdle {assertTrue(attempt!!.completed);assertEquals(initial.fixed,(attempt!!.board as QueensBoard).fixed);assertEquals(3,refusals)}
    }

    @Test fun closedEightTourFollowsTheKnightAcrossTheWholeBoard() {
        show("knight-024");capture("knight-compact-200")
        for(cell in 0 until 64) target("knight-$cell")
        compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
        for((step,move) in level.reference.filterIsInstance<KnightStep>().withIndex()) {
            val board=attempt!!.board as KnightBoard
            val source=target("knight-${board.path.last()}").assertIsSelected()
            if(step%2==0) {
                // Alternate the two ways to move: an accessibility action from the knight's square …
                val actions=source.fetchSemanticsNode().config[SemanticsActions.CustomActions]
                val label="Go to row ${move.cell/8+1}, column ${move.cell%8+1}."
                compose.runOnIdle {assertTrue(actions.single {it.label==label}.action())}
            } else target("knight-${move.cell}").assertIsNotSelected().performClick() // … and a tap on a marked square.
            compose.runOnIdle {assertEquals(move.cell,(attempt!!.board as KnightBoard).path.last())}
        }
        compose.runOnIdle {
            assertTrue(attempt!!.completed);assertEquals(64,(attempt!!.board as KnightBoard).path.size)
            assertEquals(8,KnightEngine.completionFacts(attempt!!.board).closedKnightSide);assertEquals(0,refusals)
        }
    }

    @Test fun bridgeTravellersAndBoatRemainVisibleAtTwoHundredPercent()=crossings("crossings-031","bridge")
    @Test fun missionaryPartiesUseDistinctTokensAndSafeCrossings()=crossings("crossings-011","missionaries")
    @Test fun pairedTravellersUseDistinctTokensAndSafeCrossings()=crossings("crossings-021","couples")
    private fun crossings(id:String,name:String) {
        show(id)
        target("cross-confirm")
        capture("$name-compact-200")
        val actors=(level.initial as CrossingBoard).actors
        // Every traveller is a separate token with its own name; none overlaps its neighbour on the bank.
        val names=actors.map {compose.onNodeWithTag("actor-${it.id}").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()}
        assertEquals(actors.size,names.distinct().size)
        actors.zipWithNext {a,b -> assertTrue(target("actor-${a.id}").fetchSemanticsNode().boundsInRoot.right<=
            target("actor-${b.id}").fetchSemanticsNode().boundsInRoot.left+.5f)}
        for(move in level.reference.filterIsInstance<CrossRiver>()) {
            val before=attempt!!.board as CrossingBoard
            for(actor in move.passengers) target("actor-$actor").assertIsNotSelected().performClick()
            for(actor in move.passengers) compose.onNodeWithTag("actor-$actor").assertIsSelected()
            // All travellers remain available for planning while the boat waits to be sent.
            before.actors.forEach {target("actor-${it.id}")}
            val boat=target("cross-confirm").assertIsEnabled()
                .assert(hasContentDescription(if(before.boatRight) "Send the boat back" else "Send the boat across"))
            // Seated travellers cover the middle of the boat; its arrow on the leading edge stays clear.
            boat.performTouchInput {click(Offset(width/2f,if(before.boatRight) height-18.dp.toPx() else 18.dp.toPx()))}
            compose.runOnIdle {assertEquals(CrossingEngine.apply(before,move),attempt!!.board)}
            // The party rides for about 430 ms before stepping ashore; only then does the boat take another order.
            compose.mainClock.advanceTimeBy(500)
            if(!attempt!!.completed) compose.onNodeWithTag("cross-confirm").assertIsEnabled()
        }
        compose.runOnIdle {
            assertTrue(attempt!!.completed);assertEquals(level.par,attempt!!.scoredMoves);assertEquals(0,refusals)
            if((attempt!!.board as CrossingBoard).scenario==CrossingScenario.BRIDGE) assertEquals(level.par,(attempt!!.board as CrossingBoard).elapsedMinutes)
        }
    }
}
