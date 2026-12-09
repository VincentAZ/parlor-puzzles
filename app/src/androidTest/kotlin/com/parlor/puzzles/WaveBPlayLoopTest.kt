package com.parlor.puzzles

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.game.engineFor
import com.parlor.core.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WaveBPlayLoopTest {
    @get:Rule val compose=navigationComposeRule()
    @Test fun tilesTutorialAndCampaignKeepTileIdentityThroughRecreation() = play(Puzzle.SLIDING_TILES,"Sliding Tiles")
    @Test fun blocksTutorialAndCampaignKeepWholeSlideCostsThroughRecreation() = play(Puzzle.BLOCK_ESCAPE,"Block Escape")
    @Test fun boxesTutorialAndCampaignKeepPushAndWalkingCountsThroughRecreation() = play(Puzzle.BOX_PUSHER,"Box Pusher")

    private fun play(puzzle:Puzzle,title:String) {
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val catalog=runBlocking {app.content.load()}
        val level=catalog.levels.single {it.puzzle==puzzle&&it.tier==Tier.EASY}
        runBlocking {
            app.progress.configure(catalog,app.content.dailySchedule());app.progress.resetProgress(puzzle)
            app.settings.update {it.copy(onboarded=true,tutorialsSeen=Puzzle.entries.toSet()-puzzle,reduceMotion=true)}
        }
        val before=runBlocking {app.progress.completionCount.first()}
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForTag("home-puzzle-$puzzle",15_000)
            compose.onNodeWithTag("home-puzzle-$puzzle").assert(hasContentDescription("$title.",substring=true)).performScrollTo().performClick()
            waitForTag("level-${level.id}")
            compose.onNodeWithTag("level-${level.id}").assert(hasContentDescription("Easy · Level 1")).performScrollTo().performClick()
            // A first visit opens the guided moves before the level itself.
            waitForTag("tutorial-prompt")
            compose.onNodeWithText("How to play").assertExists()
            when(puzzle) {
                Puzzle.SLIDING_TILES -> listOf(4,5,8).forEach(::tile)
                Puzzle.BLOCK_ESCAPE -> {
                    // The one-wide block steps aside, then the two-wide block crosses and leaves through the bottom rim.
                    slide("B",1,-2f,0f);slide("A",2,1f,0f);slide("A",2,0f,3.6f)
                }
                Puzzle.BOX_PUSHER -> {
                    compose.onNodeWithTag("box-cell-13").performClick()
                    swipe(13,Direction.RIGHT);swipe(14,Direction.RIGHT)
                }
                else -> error("Wave B")
            }
            waitForTag("tutorial-complete")
            compose.onNodeWithText("You’ve got it!").assertExists()
            assertEquals(before,stored {app.progress.completionCount.first()})
            compose.onNodeWithTag("tutorial-begin").performClick()
            compose.waitUntil(15_000) {stored {app.progress.resume.first()}?.levelId==level.id}
            val unit=if(puzzle==Puzzle.BOX_PUSHER) "pushes" else "moves"
            waitForMoves("0 $unit")
            var board=level.initial
            val id=stored {app.progress.resume.first()}!!.id
            fun saved()=stored {app.progress.observeAttempt(id).first()}!!
            level.reference.forEachIndexed { index,action ->
                when(action) {
                    is SlideTile -> tile(action.tile)
                    is SlideBlock -> {
                        val table=board as BlockEscapeBoard
                        val block=table.blocks.single {it.id==action.id}
                        // The finger only has to carry the escaping block through the opening.
                        val down=if(action.y==table.height) table.height-block.y-block.height+.6f else (action.y-block.y).toFloat()
                        slide(block.id,block.width,(action.x-block.x).toFloat(),down)
                    }
                    is WalkTo -> compose.onNodeWithTag("box-cell-${action.cell}").performClick()
                    is WorkerStep -> swipe((board as BoxPusherBoard).worker,action.direction)
                    else -> error("Unexpected move")
                }
                board=requireNotNull(engineFor(puzzle).apply(board,action))
                compose.waitUntil(15_000) {saved().let { if(index==level.reference.lastIndex) it.completed else it.history.size==index+1 }}
                if(index==0) {
                    scenario.recreate()
                    waitForMoves(if(puzzle==Puzzle.BOX_PUSHER) "0 pushes" else "1 move")
                    assertEquals(board,saved().board)
                    // The returning board takes input again once access has been rechecked.
                    compose.waitUntil(15_000) {compose.onAllNodes(hasTestTag("play-restart") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
                }
            }
            waitForTag("play-results")
            // The card reads as one node to a screen reader; the stars are a child of it.
            compose.onNodeWithTag("play-stars",useUnmergedTree=true).assert(hasContentDescription("3 out of 3 stars"))
            assertEquals(before+1,stored {app.progress.completionCount.first()})
            val best=stored {app.progress.bests.first()}.single {it.levelId==level.id}
            assertEquals(level.par,best.moves)
            if(puzzle==Puzzle.BOX_PUSHER) {
                assertTrue(saved().walkingSteps>0)
                compose.onNodeWithText("${level.par} pushes · goal ${level.par}").assertExists()
                assertTrue("box-no-undo" in stored {app.progress.player.first()}.profile.achievements)
            }
        }
    }
    /** A tap on a tile beside the gap slides it in. */
    private fun tile(value:Int) { compose.onNodeWithTag("tile-$value").performClick() }
    /** Drag a block by whole cells; [across] is the block's own width in cells. */
    private fun slide(id:String,across:Int,right:Float,down:Float) = compose.onNodeWithTag("block-$id").performTouchInput {
        val cell=width.toFloat()/across
        down(center)
        repeat(4) {moveBy(Offset(right*cell/4,down*cell/4))}
        up()
    }
    /** Most of one cell, which is exactly one step or push. */
    private fun swipe(from:Int,direction:Direction) = compose.onNodeWithTag("box-cell-$from").performTouchInput {
        down(center)
        repeat(2) {moveBy(Offset(direction.dx*width*.4f,direction.dy*height*.4f))}
        up()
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
    private fun waitForMoves(count:String) = compose.waitUntil(15_000) {
        compose.onAllNodes(hasTestTag("stat-moves") and hasContentDescription(count)).fetchSemanticsNodes().isNotEmpty()
    }
}
