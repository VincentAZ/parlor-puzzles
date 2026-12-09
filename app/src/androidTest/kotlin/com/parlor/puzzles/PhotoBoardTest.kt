package com.parlor.puzzles

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.parlor.core.game.TilesEngine
import com.parlor.core.model.*
import com.parlor.feature.library.ParlorTheme
import com.parlor.feature.play.PuzzleBoard
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class PhotoBoardTest {
    @get:Rule val compose = createComposeRule()

    /** A busy emulator can take longer than the library's two seconds to commit the frame being captured. */
    private fun SemanticsNodeInteraction.image(): ImageBitmap {
        repeat(5) { try { return captureToImage() } catch (_: ComposeTimeoutException) { } }
        return captureToImage()
    }
    @Test fun everyBoardSizeKeepsImageIdentityWhenSlidingAndPreviewing() {
        var side by mutableIntStateOf(3)
        var board by mutableStateOf(TilesBoard(3, (1..7).toList() + listOf(0, 8)))
        var peek by mutableStateOf(false)
        val colors = (0 until 25).map { Color.HSVToColor(floatArrayOf(it * 360f / 25, .8f, .85f)) }
        fun atlas(side: Int) = Bitmap.createBitmap(side * 64, side * 64, Bitmap.Config.ARGB_8888).also { b ->
            val canvas = Canvas(b)
            repeat(side * side) { i -> canvas.drawRect((i % side * 64).toFloat(), (i / side * 64).toFloat(),
                (i % side * 64 + 64).toFloat(), (i / side * 64 + 64).toFloat(), Paint().apply { color = colors[i] }) }
        }
        val images = (3..5).associateWith { atlas(it) }
        compose.setContent { ParlorTheme { Surface {
            // The board fills what the margins leave of a 320 x 640 dp phone and never scrolls.
            Box(Modifier.size(320.dp, 640.dp).padding(16.dp).testTag("board-space")) {
                PuzzleBoard(board, true, { board = TilesEngine.apply(board, it) as TilesBoard },
                    photo = images.getValue(side).asImageBitmap(), showLabels = false, peek = peek)
            }
        } } }
        for (n in 3..5) {
            compose.runOnIdle { side = n; board = TilesBoard(n, (1 until n * n - 1).toList() + listOf(0, n * n - 1)); peek = false }
            val space = compose.onNodeWithTag("board-space").fetchSemanticsNode().boundsInRoot
            fun assertTile(tile: Int) {
                val node = compose.onNodeWithTag("tile-$tile").assertIsDisplayed()
                val bounds = node.fetchSemanticsNode().boundsInRoot
                assertTrue("Tile $tile at size $n stays inside the board's space", bounds.left >= space.left && bounds.top >= space.top &&
                    bounds.right <= space.right && bounds.bottom <= space.bottom)
                val bitmap = node.image().asAndroidBitmap()
                val actual = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
                fun distance(color: Int) = listOf(Color.red(actual) - Color.red(color), Color.green(actual) - Color.green(color),
                    Color.blue(actual) - Color.blue(color)).sumOf { it * it }
                // Renderer rounding may tint pixels, but not change crop identity.
                assertEquals("Tile $tile at size $n", tile - 1, colors.indices.minBy { distance(colors[it]) })
                assertTrue("Tile $tile must retain its source color", distance(colors[tile - 1]) < 900)
            }
            for (tile in 1 until n * n) assertTile(tile)
            // One tap slides the tile beside the gap; its crop travels with it.
            val start = compose.onNodeWithTag("tile-${n * n - 1}").fetchSemanticsNode().boundsInRoot
            compose.onNodeWithTag("tile-${n * n - 1}").performClick()
            compose.runOnIdle { assertEquals(n * n - 1, board.tiles[n * n - 2]) }
            assertEquals(start.left - start.width, compose.onNodeWithTag("tile-${n * n - 1}").fetchSemanticsNode().boundsInRoot.left, 1f)
            assertTile(n * n - 1)
            compose.onNodeWithTag("tile-picture").assertDoesNotExist()
            compose.runOnIdle { peek = true }
            val picture = compose.onNodeWithTag("tile-picture").assertIsDisplayed()
                .assert(hasContentDescription("Your selected puzzle photo")).image().asAndroidBitmap()
            assertEquals(colors[n * n - 1], picture.getPixel(picture.width - picture.width / n / 2, picture.height - picture.height / n / 2))
            assertEquals(colors[0], picture.getPixel(picture.width / n / 2, picture.height / n / 2))
            File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "photo-tiles-${n}x$n.png").outputStream().use {
                compose.onRoot().image().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            compose.runOnIdle { peek = false }
            compose.onNodeWithTag("tile-picture").assertDoesNotExist()
            // Hiding the preview leaves every tile, including the moved one, with its own crop.
            assertTile(1); assertTile(n * n - 1)
        }
    }
}
