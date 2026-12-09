package com.parlor.feature.play

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.parlor.core.design.FoldPane
import com.parlor.core.design.FoldRegions
import com.parlor.core.design.largestPane

/**
 * The play table. Nothing scrolls: the board takes all the room the header and the action bar
 * leave, so the whole puzzle and every control are always on screen together.
 */
@Composable
fun PlayScene(
    header: @Composable () -> Unit,
    status: @Composable ColumnScope.() -> Unit,
    board: (@Composable BoxScope.() -> Unit)?,
    actions: @Composable ColumnScope.() -> Unit,
    footer: @Composable () -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    FoldRegions(Modifier.fillMaxSize()) { panes ->
        val density = LocalDensity.current
        // The board comes first. Captions and counters follow the system font only as far as
        // the screen can spare, so large type on a short phone cannot squeeze the puzzle out.
        // Menus, which scroll, still scale fully.
        val roomForType = when { maxHeight < 600.dp -> 1f; maxHeight < 720.dp -> 1.15f; else -> 1.3f }
        CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, roomForType))) {
        val pair = board != null && panes.size == 2 && panes.all {
            it.width >= with(density) { 288.dp.roundToPx() } && it.height >= with(density) { 240.dp.roundToPx() }
        }
        if (pair) {
            FoldPane(panes[0], Modifier.testTag("play-fold-layout")) {
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    header()
                    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp).testTag("play-board-pane"),
                        contentAlignment = Alignment.Center) { board?.invoke(this) }
                }
            }
            FoldPane(panes[1]) {
                Column(Modifier.fillMaxSize().padding(16.dp).testTag("play-controls-pane"),
                    verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    status()
                    Spacer(Modifier.weight(1f))
                    actions()
                    footer()
                }
            }
            largestPane(panes)?.let { FoldPane(it) { overlay() } }
        } else largestPane(panes)?.let { pane ->
            FoldPane(pane) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val wide = board != null && maxWidth >= 840.dp && maxWidth > maxHeight
                    val boardGap = if (maxHeight < 700.dp) 6.dp else 10.dp
                    if (wide) {
                        val side = (maxWidth * .36f).coerceIn(300.dp, 420.dp)
                        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp).testTag("play-wide-layout"),
                            horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            Box(Modifier.weight(1f).fillMaxHeight().testTag("play-board-pane"), contentAlignment = Alignment.Center) { board?.invoke(this) }
                            Column(Modifier.width(side).fillMaxHeight().testTag("play-controls-pane"),
                                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                header()
                                status()
                                Spacer(Modifier.weight(1f))
                                actions()
                                footer()
                            }
                        }
                    } else {
                        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 640.dp).fillMaxSize()
                            .padding(horizontal = 16.dp).testTag("play-single-layout"), horizontalAlignment = Alignment.CenterHorizontally) {
                            header()
                            status()
                            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = boardGap).testTag("play-board-pane"),
                                contentAlignment = Alignment.Center) { board?.invoke(this) }
                            actions()
                            footer()
                        }
                    }
                    overlay()
                }
            }
        }
        }
    }
}
