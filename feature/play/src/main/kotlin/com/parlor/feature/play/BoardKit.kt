package com.parlor.feature.play

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.core.design.GameColors
import com.parlor.core.design.LocalGameColors
import com.parlor.core.design.TrayExit
import com.parlor.core.design.drawTray
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal val TrayRim = 12.dp
internal val TrayLip = 5.dp

/**
 * Sizes a [columns] by [rows] grid to the space on offer and sets it in a wooden tray.
 * The whole board is always visible: no panning, no magnifier.
 */
@Composable
internal fun TrayBoard(columns: Int, rows: Int, modifier: Modifier = Modifier, maxCell: Dp = 104.dp,
                       exit: ((cell: Float) -> TrayExit)? = null, description: String? = null,
                       content: @Composable BoxScope.(cell: Dp) -> Unit) {
    val colors = LocalGameColors.current
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val widthLimit = (maxWidth - TrayRim * 2) / columns
        val heightLimit = if (constraints.hasBoundedHeight) (maxHeight - TrayRim * 2 - TrayLip) / rows else widthLimit
        // Never larger than the space on offer: a board must not spill over the controls beside it.
        val cell = minOf(widthLimit, heightLimit, maxCell).coerceAtLeast(4.dp)
        Box(Modifier.size(cell * columns + TrayRim * 2, cell * rows + TrayRim * 2 + TrayLip).drawBehind {
            drawTray(colors, TrayRim.toPx(), 24.dp.toPx(), TrayLip.toPx(), exit?.invoke(cell.toPx()))
        }.padding(start = TrayRim, top = TrayRim, end = TrayRim, bottom = TrayRim + TrayLip)) {
            BoardCoordinates {
                Box(Modifier.size(cell * columns, cell * rows).singlePointerBoard()
                    .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)) {
                    content(cell)
                }
            }
        }
    }
}

/** Faint seats, so empty space still reads as a grid without ruling lines across it. */
internal fun DrawScope.drawSeats(columns: Int, rows: Int, cell: Float, colors: GameColors) {
    val inset = cell * .10f
    for (row in 0 until rows) for (column in 0 until columns) {
        drawRoundRect(colors.bedMark, Offset(column * cell + inset, row * cell + inset),
            Size(cell - inset * 2, cell - inset * 2), CornerRadius(cell * .16f))
    }
}

/**
 * A looping 0..1 ramp. A [lesson]'s fingertip always moves; [ambient] decoration moves only
 * while the board is awake. Parked mid-way otherwise, and under reduced motion.
 */
@Composable
internal fun coachPhase(lesson: Boolean, ambient: Boolean = false): State<Float> {
    val running = !LocalReducedMotion.current && (lesson || (ambient && LocalBoardAwake.current))
    if (!running) return remember { mutableFloatStateOf(.5f) }
    val transition = rememberInfiniteTransition(label = "coach")
    return transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "coach phase")
}

private fun ease(t: Float) = t * t * (3f - 2f * t)

/** A ghost fingertip travelling [from] to [to]: "drag this there", with no words needed. */
internal fun DrawScope.drawCoachDrag(from: Offset, to: Offset, colors: GameColors, phase: Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 9.dp.toPx()))
    drawLine(Color.White.copy(alpha = .9f), from, to, 5.dp.toPx(), StrokeCap.Round, dash)
    val angle = atan2(to.y - from.y, to.x - from.x)
    val head = 10.dp.toPx()
    val arrow = Path().apply {
        moveTo(to.x - head * cos(angle - .6f), to.y - head * sin(angle - .6f))
        lineTo(to.x, to.y)
        lineTo(to.x - head * cos(angle + .6f), to.y - head * sin(angle + .6f))
    }
    drawPath(arrow, Color.White.copy(alpha = .9f), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    val travel = ease(((phase - .12f) / .62f).coerceIn(0f, 1f))
    val fade = (phase / .12f).coerceIn(0f, 1f) * ((1f - phase) / .2f).coerceIn(0f, 1f)
    drawFingertip(lerp(from, to, travel), colors, fade, pressed = true)
}

/** A ghost fingertip tapping at [center]. */
internal fun DrawScope.drawCoachTap(center: Offset, colors: GameColors, phase: Float) {
    val ripple = ((phase - .3f) / .5f).coerceIn(0f, 1f)
    if (ripple > 0f && ripple < 1f) drawCircle(Color.White.copy(alpha = (1f - ripple) * .9f),
        14.dp.toPx() + 18.dp.toPx() * ripple, center, style = Stroke(3.dp.toPx()))
    val down = phase in .25f..0.55f
    val rest = Offset(13.dp.toPx(), 15.dp.toPx())
    drawFingertip(center + if (down) rest * .55f else rest, colors, (phase / .15f).coerceIn(0f, 1f) * ((1f - phase) / .2f).coerceIn(0f, 1f), down)
}

private fun DrawScope.drawFingertip(center: Offset, colors: GameColors, alpha: Float, pressed: Boolean) {
    if (alpha <= 0f) return
    val radius = (if (pressed) 12.dp else 14.dp).toPx()
    drawCircle(Color.Black.copy(alpha = .18f * alpha), radius, center + Offset(0f, 3.dp.toPx()))
    drawCircle(Color.White.copy(alpha = .95f * alpha), radius, center)
    drawCircle(colors.gold.copy(alpha = alpha), radius, center, style = Stroke(3.5.dp.toPx()))
}
