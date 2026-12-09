package com.parlor.puzzles

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.model.*
import com.parlor.core.game.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WaveCPlayLoopTest {
    @get:Rule val compose=navigationComposeRule()
    @Test fun pegTutorialCampaignAndRecreation()=play(Puzzle.PEG_SOLITAIRE,"Peg Solitaire")
    @Test fun queensTutorialCampaignAndRecreation()=play(Puzzle.QUEENS,"Queens")
    @Test fun knightTutorialCampaignAndRecreation()=play(Puzzle.KNIGHTS_TOUR,"Knight’s Tour")
    @Test fun crossingTutorialCampaignAndRecreation()=play(Puzzle.CROSSINGS,"Crossings")
    private fun play(puzzle:Puzzle,title:String) {
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val catalog=runBlocking {app.content.load()};val level=catalog.levels.single {it.puzzle==puzzle&&it.tier==Tier.EASY}
        runBlocking {
            app.progress.configure(catalog,app.content.dailySchedule());app.progress.resetProgress(puzzle)
            app.settings.update {it.copy(onboarded=true,tutorialsSeen=Puzzle.entries.toSet()-puzzle,reduceMotion=true)}
        }
        val before=runBlocking {app.progress.completionCount.first()}
        ActivityScenario.launch(MainActivity::class.java).use {scenario ->
            waitForTag("home-puzzle-$puzzle",15_000)
            compose.onNodeWithTag("home-puzzle-$puzzle").assert(hasContentDescription("$title.",substring=true)).performScrollTo().performClick()
            waitForTag("level-${level.id}")
            compose.onNodeWithTag("level-${level.id}").assert(hasContentDescription("Easy · Level 1")).performScrollTo().performClick()
            // A first visit opens the guided moves before the level itself.
            waitForTag("tutorial-prompt")
            compose.onNodeWithText("How to play").assertExists()
            when(puzzle) {
                Puzzle.PEG_SOLITAIRE -> listOf(JumpPeg(12,10),JumpPeg(15,5),JumpPeg(0,10)).forEach {move(it)}
                Puzzle.QUEENS -> listOf(7,8,14).map(::PlaceQueen).forEach {move(it)}
                Puzzle.KNIGHTS_TOUR -> listOf(7,4,13).map(::KnightStep).forEach {move(it)}
                Puzzle.CROSSINGS -> listOf(CrossRiver(listOf("G")),CrossRiver(emptyList()),CrossRiver(listOf("C"))).forEach {move(it)}
                else -> error("Wave C")
            }
            waitForTag("tutorial-complete")
            compose.onNodeWithText("You’ve got it!").assertExists()
            assertEquals(before,stored {app.progress.completionCount.first()})
            compose.onNodeWithTag("tutorial-begin").performClick()
            compose.waitUntil(15_000) {stored {app.progress.resume.first()}?.levelId==level.id}
            val id=stored {app.progress.resume.first()}!!.id
            fun saved()=stored {app.progress.observeAttempt(id).first()}!!
            // Timed boards have no move counter; their chip counts what is on the board instead.
            val afterFirstMove=when(puzzle) {
                Puzzle.QUEENS -> hasContentDescription("Queens: 2/4")
                Puzzle.KNIGHTS_TOUR -> hasContentDescription("Seen: 2/25")
                else -> hasTestTag("stat-moves") and hasContentDescription("1 move")
            }
            waitForTag("play-goal")
            var board=level.initial
            level.reference.forEachIndexed {index,action ->
                move(action)
                board=requireNotNull(engineFor(puzzle).apply(board,action))
                compose.waitUntil(15_000) {saved().let {if(index==level.reference.lastIndex) it.completed else it.history.size==index+1}}
                if(index==0) {
                    scenario.recreate()
                    compose.waitUntil(15_000) {compose.onAllNodes(afterFirstMove).fetchSemanticsNodes().isNotEmpty()}
                    assertEquals(board,saved().board)
                    // The returning board takes input again once access has been rechecked.
                    compose.waitUntil(15_000) {compose.onAllNodes(hasTestTag("play-restart") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
                }
            }
            waitForTag("play-results")
            // The card reads as one node to a screen reader; the stars are a child of it.
            compose.onNodeWithTag("play-stars",useUnmergedTree=true).assert(hasContentDescription("3 out of 3 stars"))
            assertEquals(before+1,stored {app.progress.completionCount.first()})
        }
    }
    /** Every move is made by touching the board itself. */
    private fun move(move:Move) {
        when(move) {
            is JumpPeg -> {
                // Tap a peg to pick it, then the hole it should land in.
                compose.onNodeWithTag("peg-${move.from}").performClick().assertIsSelected()
                compose.onNodeWithTag("peg-${move.to}").performClick()
            }
            is PlaceQueen -> compose.onNodeWithTag("queen-${move.cell}").performClick()
            is KnightStep -> compose.onNodeWithTag("knight-${move.cell}").performClick()
            is CrossRiver -> {
                for(id in move.passengers) compose.onNodeWithTag("actor-$id").performClick().assertIsSelected()
                // The pilot's seat at the left end never holds a traveller, so a tap there always reaches the boat.
                compose.onNodeWithTag("cross-confirm").performTouchInput {click(Offset(width*.25f,height/2f))}
            }
            else -> error("Wave C action")
        }
    }
    /**
     * The screen's own storage work resumes on this test's scheduler, so a repository read must
     * never park the test thread while the activity is open: keep the scheduler running instead.
     */
    private fun <T> stored(read: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.IO).async { read() }
        compose.waitUntil(15_000) { result.isCompleted }
        return runBlocking { result.await() }
    }
    private fun waitForTag(tag:String,timeout:Long=15_000) =
        compose.waitUntil(timeout) {compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()}
}
