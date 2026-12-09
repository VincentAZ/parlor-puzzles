package com.parlor.puzzles

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.data.*
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class PausedInputTest {
    @get:Rule val compose = createComposeRule()

    @Test fun anUnreadableObservedAttemptPausesInputAndKeepsTheLastBoardUntilRetry() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val db = Room.inMemoryDatabaseBuilder(app, ParlorDatabase::class.java).build()
        val repo = ProgressRepository(db)
        val catalog = runBlocking { app.content.load() }
        val level = catalog.levels.first()
        repo.configure(catalog, runBlocking { app.content.dailySchedule() })
        lateinit var vm: PlayViewModel
        compose.setContent { vm = viewModel(factory = PlayViewModel.factory(level, repo)) }
        try {
            compose.waitUntil(10_000) { vm.state.value.attempt != null }
            compose.runOnIdle { vm.lifecycle(true) }
            compose.waitUntil(10_000) { !vm.state.value.checkingAccess }
            val before = runBlocking { db.progress().attempt(vm.state.value.attempt!!.id)!! }
            val board = vm.state.value.attempt!!.board
            runBlocking { db.progress().saveAttempt(before.copy(json = "{truncated")) }
            compose.waitUntil(10_000) { vm.state.value.error && vm.state.value.paused }
            assertEquals(board, vm.state.value.attempt!!.board)
            compose.runOnIdle { vm.move(level.reference.first()); vm.undo() }
            assertEquals(0, vm.state.value.attempt!!.scoredMoves)
            assertEquals("{truncated", runBlocking { db.progress().attempt(before.id)!!.json })
            runBlocking { db.progress().saveAttempt(before) }
            compose.runOnIdle { vm.open() }
            compose.waitUntil(10_000) { !vm.state.value.error }
            compose.runOnIdle { vm.pause(false); vm.move(level.reference.first()) }
            compose.waitUntil(10_000) { vm.state.value.attempt?.scoredMoves == 1 }
        } finally {
            val saved = AtomicBoolean(false)
            compose.runOnIdle { vm.lifecycle(false); vm.leave { saved.set(true) } }
            compose.waitUntil(10_000) { saved.get() }
            db.close()
        }
    }

    @Test fun aPauseInvalidatesQueuedInputAndStopsMovesAndTimeUntilResumed() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val db = Room.inMemoryDatabaseBuilder(app, ParlorDatabase::class.java).build()
        val repo = ProgressRepository(db)
        val catalog = runBlocking { app.content.load() }
        val level = catalog.levels.first()
        repo.configure(catalog, runBlocking { app.content.dailySchedule() })
        runBlocking { repo.refreshDay() }
        lateinit var vm: PlayViewModel
        val visible = mutableStateOf(true)
        val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val release = CompletableDeferred<Unit>()
        compose.setContent {
            if (visible.value) ParlorTheme {
                vm = viewModel(factory = PlayViewModel.factory(level, repo))
                PlayScreen(vm, PlayerSettings(), false, app.feedback, onLeave = {}, onNext = null)
            }
        }
        try {
            compose.waitUntil(10_000) { vm.state.value.attempt != null && !vm.state.value.checkingAccess }
            val entered = CompletableDeferred<Unit>()
            io.launch { db.withTransaction { entered.complete(Unit); release.await() } }
            runBlocking { withTimeout(10_000) { entered.await() } }
            compose.runOnIdle {
                vm.move(level.reference[0]) // Accepted, awaiting its transaction.
                vm.move(level.reference[1]) // Queued behind the first move.
                vm.pause(true)
                vm.pause(false) // Returning quickly must not replay the stale queued input.
            }
            release.complete(Unit)
            compose.waitUntil(10_000) { vm.state.value.attempt?.scoredMoves == 1 && !vm.state.value.busy }
            val saved = AtomicBoolean(false)
            compose.runOnIdle { vm.leave { saved.set(true) } }
            compose.waitUntil(10_000) { saved.get() }
            val baseline = runBlocking { repo.observeAttempt(vm.state.value.attempt!!.id).first()!! }
            val hints = runBlocking { repo.player.first().ledger.dailyHints }
            compose.runOnIdle {
                vm.move(level.reference[1]); vm.undo(); vm.redo()
                // Display preferences are the one thing the board still saves through the viewport.
                vm.viewport(Viewport(showLabels = false))
            }
            Thread.sleep(250)
            saved.set(false)
            compose.runOnIdle { vm.leave { saved.set(true) } }
            compose.waitUntil(10_000) { saved.get() }
            val paused = runBlocking { repo.observeAttempt(baseline.id).first()!! }
            assertEquals(baseline, paused)
            assertEquals(hints, runBlocking { repo.player.first().ledger.dailyHints })
            compose.runOnIdle { vm.pause(false); vm.move(level.reference[1]) }
            compose.waitUntil(10_000) { vm.state.value.attempt?.scoredMoves == 2 }
        } finally {
            release.complete(Unit)
            compose.runOnIdle { vm.lifecycle(false); visible.value = false }
            compose.waitForIdle(); io.cancel(); db.close()
        }
    }

    @Test fun thePauseMenuKeepsTheBoardStillUntilPlayIsResumed() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ParlorApplication
        val db = Room.inMemoryDatabaseBuilder(app, ParlorDatabase::class.java).build()
        val repo = ProgressRepository(db)
        val catalog = runBlocking { app.content.load() }
        val level = catalog.levels.first()
        repo.configure(catalog, runBlocking { app.content.dailySchedule() })
        runBlocking { repo.refreshDay() }
        val move = level.reference.first() as Translate
        val piece = (level.initial as TrafficJamBoard).pieces.first { it.id == move.pieceId }
        val horizontal = piece.axis == Axis.HORIZONTAL
        lateinit var vm: PlayViewModel
        val visible = mutableStateOf(true)
        compose.setContent {
            if (visible.value) ParlorTheme {
                vm = viewModel(factory = PlayViewModel.factory(level, repo))
                PlayScreen(vm, PlayerSettings(), false, app.feedback, onLeave = {}, onNext = null)
            }
        }
        // The first reference move, made the way a player makes it: drag the piece to its stop.
        fun drag() = compose.onNodeWithTag("piece-${piece.id}").performTouchInput {
            val step = (move.to - piece.position) * minOf(width, height) / 4f
            down(center)
            repeat(4) { moveBy(if (horizontal) Offset(step, 0f) else Offset(0f, step)) }
            up()
        }
        fun unmoved() {
            compose.waitForIdle()
            assertFalse(vm.state.value.busy)
            assertEquals(0, vm.state.value.attempt!!.scoredMoves)
        }
        try {
            compose.waitUntil(10_000) { vm.state.value.attempt != null && !vm.state.value.checkingAccess }
            compose.onNodeWithTag("play-pause").performClick()
            compose.onNodeWithTag("pause-menu").assertIsDisplayed()
            // The card is a plain container: its title is a node of its own for a screen reader.
            compose.onNode(hasText("Paused") and hasAnyAncestor(hasTestTag("pause-menu"))).assertIsDisplayed()
            compose.waitUntil(10_000) { vm.state.value.paused }
            // The board stays readable under the menu, but its own move actions are refused.
            val slide = compose.onNodeWithTag("piece-${piece.id}").fetchSemanticsNode().config[SemanticsActions.CustomActions]
                .single { it.label == "Move piece ${piece.id} to ${if (horizontal) "column" else "row"} ${move.to + 1}" }
            assertFalse(compose.runOnIdle { slide.action() })
            unmoved()
            compose.onNodeWithTag("pause-resume").performClick()
            compose.waitUntil(10_000) { !vm.state.value.paused }
            compose.onAllNodesWithTag("pause-menu").assertCountEquals(0)

            compose.onNodeWithTag("play-pause").performClick()
            compose.onNodeWithTag("pause-menu").assertIsDisplayed()
            compose.waitUntil(10_000) { vm.state.value.paused }
            // A finger on the board now lands on the menu's backdrop: that closes the menu and moves nothing.
            drag()
            compose.waitUntil(10_000) { !vm.state.value.paused }
            compose.onAllNodesWithTag("pause-menu").assertCountEquals(0)
            unmoved()
            // With play resumed, the same drag is a move.
            drag()
            compose.waitUntil(10_000) { vm.state.value.attempt?.scoredMoves == 1 }
            assertEquals(listOf(move), vm.state.value.attempt!!.history.map { it.move })
        } finally {
            compose.runOnIdle { vm.lifecycle(false); visible.value = false }
            compose.waitForIdle(); db.close()
        }
    }
}
