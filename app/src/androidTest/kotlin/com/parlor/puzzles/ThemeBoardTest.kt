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
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.data.*
import com.parlor.core.design.roomColors
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

class ThemeBoardTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val app get() = context.applicationContext as ParlorApplication
    /** A busy emulator can take longer than the library's two seconds to commit the frame being captured. */
    private fun SemanticsNodeInteraction.image(): ImageBitmap {
        repeat(5) { try { return captureToImage() } catch (_: ComposeTimeoutException) { } }
        return captureToImage()
    }
    private fun capture(name: String) {
        File(context.filesDir, name).outputStream().use {
            compose.onRoot().image().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    private fun digest(): String {
        val bitmap = compose.onNodeWithTag("board-space").image().asAndroidBitmap()
        val pixels = ByteBuffer.allocate(bitmap.byteCount).also(bitmap::copyPixelsToBuffer).array()
        return MessageDigest.getInstance("SHA-256").digest(pixels).joinToString("") { "%02x".format(it) }
    }

    @Test fun everyFamilyRendersInAllSixRoomsAndBothAppearancesAtCompactTextSize() {
        val levels = runBlocking { app.content.load() }.levels
        val samples = Puzzle.entries.map { puzzle -> levels.first { it.puzzle == puzzle && it.tier == Tier.EASY } }
        var level by mutableStateOf(samples.first { it.puzzle == Puzzle.TRAFFIC_JAM })
        var theme by mutableStateOf(RoomTheme.LINEN); var dark by mutableStateOf(false)
        compose.setContent { ParlorTheme(theme, dark) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                // A board fills its parent: here, a 320 x 640 dp phone inside its margins.
                Surface { key(level.id) { Box(Modifier.requiredSize(320.dp, 640.dp).padding(16.dp).testTag("board-space")) {
                    PuzzleBoard(level.initial, true, {})
                } } }
            }
        } }
        // A board can be played by tapping a control or by one of a piece's accessibility moves.
        val playable = hasClickAction() or SemanticsMatcher("offers a move") {
            it.config.getOrNull(SemanticsActions.CustomActions).orEmpty().isNotEmpty()
        }
        val looks = mutableSetOf<String>()
        for (choice in RoomTheme.entries) for (night in listOf(false, true)) {
            compose.runOnIdle { theme = choice; dark = night }
            for (sample in samples) {
                compose.runOnIdle { level = sample }; compose.waitForIdle()
                val space = compose.onNodeWithTag("board-space").fetchSemanticsNode().boundsInRoot
                val controls = compose.onAllNodes(playable).fetchSemanticsNodes()
                assertTrue("${sample.puzzle} in ${choice.id}", controls.isNotEmpty())
                for (control in controls) assertTrue("${sample.puzzle} in ${choice.id}: every control stays inside the board's space",
                    control.boundsInRoot.left >= space.left - .5f && control.boundsInRoot.top >= space.top - .5f &&
                        control.boundsInRoot.right <= space.right + .5f && control.boundsInRoot.bottom <= space.bottom + .5f)
                if (sample.puzzle == Puzzle.TRAFFIC_JAM) {
                    compose.onNodeWithTag("piece-A").assertIsDisplayed()
                    capture("theme-${choice.id}-${if (night) "dark" else "light"}-traffic.png")
                    looks += digest()
                } else if (choice == RoomTheme.WALNUT && night) {
                    capture("theme-walnut-dark-${sample.puzzle.name.lowercase()}.png")
                }
            }
        }
        // Each room paints the same board differently, by day and by night.
        assertEquals(RoomTheme.entries.size * 2, looks.size)
    }

    @Test fun themeAndProChangesPreservePausedPhotoBoardHistoryHintsAndLabelChoice() {
        val db = Room.inMemoryDatabaseBuilder(context, ParlorDatabase::class.java).build()
        var pro by mutableStateOf(true); var visible by mutableStateOf(true); var pause by mutableStateOf(true)
        var theme by mutableStateOf(RoomTheme.SAGE); var dark by mutableStateOf(false)
        val level = LevelDefinition("theme-tiles", puzzle = Puzzle.SLIDING_TILES, tier = Tier.EASY, order = 1,
            initial = TilesBoard(3, listOf(1,2,3,4,5,6,0,7,8)), reference = listOf(SlideTile(7), SlideTile(8)),
            par = 2, parKind = ParKind.PROVEN_OPTIMAL, targetTimeMs = 60_000, provenance = Provenance("Parlor", "theme UI fixture", 0, "original"))
        val repo = ProgressRepository(db, today = { "2026-09-28" }, isPro = { pro })
        repo.configure(Catalog(levels = listOf(level)), DailySchedule(listOf(ScheduleEpoch(1, "2026-09-28", listOf(LevelRef(level.id, 1))))))
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val image = try {
            bitmap.eraseColor(android.graphics.Color.BLUE)
            val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            PhotoCodec.normalize(bytes.inputStream(), context.cacheDir)
        } finally { bitmap.recycle() }
        val saved = runBlocking {
            val a = repo.startOrResume(level); repo.setPhoto(level, a.id, image)
            repo.move(level, a.id, SlideTile(7), 100); repo.undo(level, a.id, 100); repo.useHint(level, a.id, 50)
            // Selection and zoom are no longer part of a saved board; the number-label choice still is.
            repo.saveViewport(level, a.id, Viewport(showLabels = false), 0)
            requireNotNull(repo.observeAttempt(a.id).first())
        }
        lateinit var vm: PlayViewModel
        compose.setContent { if (visible) ParlorTheme(RoomTheme.displayed(theme.id, pro), dark) {
            Surface {
                vm = viewModel(factory = PlayViewModel.factory(level, repo))
                PlayScreen(vm, PlayerSettings(sfxVolume = 0f, reduceMotion = true), false,
                    app.feedback, {}, null, pro = pro, externalPause = pause)
            }
        } }
        try {
            compose.waitUntil(10_000) { vm.state.value.attempt != null && vm.state.value.paused }
            val before = requireNotNull(vm.state.value.attempt)
            assertEquals(saved.board, before.board)
            assertFalse(before.viewport.showLabels)
            for (choice in RoomTheme.entries) for (night in listOf(false, true)) {
                compose.runOnIdle { theme = choice; dark = night }
                compose.waitForIdle()
                assertEquals(before, vm.state.value.attempt)
                assertArrayEquals(PhotoCodec.bytes(image), runBlocking { repo.photo(image.id) })
            }
            compose.runOnIdle { pro = false }; compose.waitForIdle()
            assertEquals(before, vm.state.value.attempt)
            compose.runOnIdle { pro = true }; compose.waitForIdle()
            assertEquals(before, vm.state.value.attempt)
            compose.runOnIdle { pause = false }
            compose.waitUntil(10_000) { !vm.state.value.paused }
            compose.onNodeWithTag("play-redo").assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { vm.state.value.attempt?.history?.size == 1 }
            assertEquals(before.photoId, vm.state.value.attempt?.photoId)
            assertTrue(vm.state.value.attempt!!.hintsUsed)
            assertFalse(vm.state.value.attempt!!.viewport.showLabels)
        } finally {
            compose.runOnIdle { vm.lifecycle(false); visible = false }; compose.waitForIdle(); db.close()
        }
    }
}
