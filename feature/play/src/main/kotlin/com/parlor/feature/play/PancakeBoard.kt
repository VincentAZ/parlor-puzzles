package com.parlor.feature.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.parlor.core.design.*
import com.parlor.core.model.*
import kotlin.math.roundToInt

/** Tap a pancake: the spatula goes under it and flips it with everything above. */
@Composable
internal fun PancakeBoardView(board: PancakeBoard, enabled: Boolean, onMove: (Move) -> Unit, onIllegal: () -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    val formats = rememberDisplayFormats()
    val count = board.stack.size
    var pressed by remember(board, enabled) { mutableStateOf<Int?>(null) }
    val rows = (1..count).associateWith { size -> key(size) { boardAmount(board.stack.indexOf(size).toFloat()) } }
    val flips = (1..count).associateWith { size -> key(size) { pulseOn(board.stack.indexOf(size), 300) } }
    val phase by coachPhase(coach != null)
    val order = stringResource(R.string.play_stack_order, board.stack.joinToString { formats.integer(it) })
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, 440.dp)
        val plate = if (maxHeight < 260.dp) 16.dp else 30.dp
        val row = minOf(48.dp, (maxHeight - plate - 8.dp) / count).coerceAtLeast(4.dp)
        val rowPx = with(LocalDensity.current) { row.toPx() }
        val batter = if (colors.dark) Color(0xFFC08A45) else Color(0xFFE9B160)
        BoardCoordinates {
            Box(Modifier.size(width, row * count + plate).singlePointerBoard().semantics { contentDescription = order }) {
                Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
                    val top = rowPx * count - 4.dp.toPx()
                    drawBlock(Offset(size.width * .02f, top), Size(size.width * .96f, plate.toPx() * .62f),
                        if (colors.dark) Color(0xFFB9C4C8) else Color(0xFFF7F4EE), plate.toPx() * .3f, 5.dp.toPx(), 10.dp.toPx())
                }
                board.stack.forEachIndexed { index, size ->
                    key(size) {
                        val reach = pressed
                        val lifted = reach != null && reach > 0 && index <= reach
                        val lift by boardAmount(if (lifted) 1f else 0f, GameMotion.press())
                        val label = stringResource(R.string.play_flip_hint, index + 1)
                        val description = stringResource(R.string.play_pancake_cell, size, index + 1)
                        Box(Modifier.align(Alignment.TopCenter)
                            .offset { IntOffset(0, (rows.getValue(size).value * rowPx).roundToInt()) }
                            .size(width * (.24f + .72f * size / count), row)
                            .zIndex(count - index.toFloat())
                            .testTag("flip-${index + 1}")
                            .semantics {
                                role = Role.Button; contentDescription = description
                                onClick(label) { if (enabled && index > 0) { onMove(FlipPrefix(index + 1)); true } else false }
                            }
                            .pointerInput(board, enabled, index) {
                                if (!enabled) return@pointerInput
                                detectTapGestures(onPress = {
                                    pressed = index
                                    tryAwaitRelease()
                                    pressed = null
                                }, onTap = { if (index == 0) onIllegal() else onMove(FlipPrefix(index + 1)) })
                            }
                            .graphicsLayer {
                                // Mid-flip the pancake is seen edge-on.
                                scaleY = 1f - .55f * flips.getValue(size).value
                                translationY = -6.dp.toPx() * lift
                            }
                            .drawBehind {
                                val gap = 1.5.dp.toPx()
                                drawBlock(Offset(0f, gap), Size(this.size.width, this.size.height - gap * 2),
                                    batter.lighten(.10f * lift).darken(if (size % 2 == 0) .05f else 0f), this.size.height / 2,
                                    this.size.height * .24f, this.size.height * (.10f + .25f * lift))
                            }, contentAlignment = Alignment.Center) {
                            if (row >= 15.dp) Text(formats.integer(size), color = Color(0xFF6B4310),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Black, fontSize = (row.value * .36f).coerceIn(11f, 18f).sp),
                                modifier = Modifier.offset(y = -row * .10f).clearAndSetSemantics {})
                        }
                    }
                }
                // The spatula slides in under the pancake being pressed, or the one being taught.
                val under = pressed?.takeIf { it > 0 } ?: (coach as? FlipPrefix)?.let { it.count - 1 }
                if (under != null) Canvas(Modifier.matchParentSize().zIndex(count + 1f).clearAndSetSemantics {}) {
                    val y = (under + 1) * rowPx - 2.dp.toPx()
                    val steel = if (colors.dark) Color(0xFFCBD3D8) else Color(0xFF8E9AA3)
                    drawRoundRect(steel, Offset(size.width * .04f, y - 3.dp.toPx()), Size(size.width * .92f, 6.dp.toPx()), CornerRadius(3.dp.toPx()))
                    drawRoundRect(colors.rimDark, Offset(size.width * .90f, y - 5.dp.toPx()), Size(size.width * .10f, 10.dp.toPx()), CornerRadius(5.dp.toPx()))
                    if (pressed == null) drawCoachTap(Offset(size.width / 2, (under + .5f) * rowPx), colors, phase)
                }
            }
        }
    }
}
