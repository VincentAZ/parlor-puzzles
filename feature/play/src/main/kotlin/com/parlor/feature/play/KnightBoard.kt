package com.parlor.feature.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.parlor.core.design.*
import com.parlor.core.game.KnightEngine
import com.parlor.core.model.*

/** The knight's next squares are marked; tap one and it hops there, leaving a numbered trail. */
@Composable
internal fun KnightBoardView(board: KnightBoard, enabled: Boolean, onMove: (Move) -> Unit, onIllegal: () -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    val formats = rememberDisplayFormats()
    val legal = remember(board) { KnightEngine.legalMoves(board).filterIsInstance<KnightStep>().map { it.cell } }
    val here = board.path.last()
    val knight = boardPoint(Offset((here % board.side).toFloat(), (here / board.side).toFloat()))
    val hop by pulseOn(here, 300)
    val breath by breathing()
    val phase by coachPhase(coach != null)
    val steps = remember(board.path) { board.path.withIndex().associate { (step, cell) -> cell to step } }
    TrayBoard(board.side, board.side, maxCell = 84.dp) { cell ->
        val px = with(LocalDensity.current) { cell.toPx() }
        fun at(index: Int) = Offset((index % board.side + .5f) * px, (index / board.side + .5f) * px)
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            drawCheckerboard(board.side, px, colors) { index ->
                if (index in steps) lerp(if ((index % board.side + index / board.side) % 2 == 0) colors.boardLight else colors.boardDark, colors.pieces[0], .62f) else null
            }
            if (board.path.size > 1) {
                val trail = Path().apply {
                    board.path.forEachIndexed { step, index -> at(index).let { if (step == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                }
                drawPath(trail, Color.White.copy(alpha = .55f), style = Stroke(px * .07f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            val start = at(board.path.first())
            drawCircle(colors.gold, px * .36f, start, style = Stroke(px * .06f))
            if (board.closed) drawStar(start, px * .16f, true, colors)
            for (index in legal) {
                drawCircle(colors.target.copy(alpha = .22f + .16f * breath), px * (.22f + .04f * breath), at(index))
                drawCircle(colors.target, px * .11f, at(index))
            }
        }
        Column {
            for (y in 0 until board.side) Row {
                for (x in 0 until board.side) {
                    val index = y * board.side + x
                    val step = steps[index]
                    val description = stringResource(R.string.play_knight_cell, y + 1, x + 1,
                        if (step != null) stringResource(R.string.play_knight_visited, step + 1) else stringResource(R.string.play_knight_unvisited)) +
                        if (index == here) " " + stringResource(R.string.play_knight_here) else ""
                    val actions = if (index == here) legal.map { target ->
                        CustomAccessibilityAction(moveDescription(board, KnightStep(target))) { if (enabled) { onMove(KnightStep(target)); true } else false }
                    } else emptyList()
                    Box(Modifier.size(cell).testTag("knight-$index")
                        .semantics { contentDescription = description; selected = index == here; customActions = actions }
                        .clickable(remember { MutableInteractionSource() }, null, enabled, role = Role.Button) {
                            if (index in legal) onMove(KnightStep(index)) else if (index != here) onIllegal()
                        }, contentAlignment = Alignment.TopStart) {
                        if (step != null && index != here) Text(formats.integer(step + 1), color = Color.White.copy(alpha = .95f),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Black, fontSize = (cell.value * .26f).coerceIn(10f, 18f).sp),
                            modifier = Modifier.align(Alignment.Center).clearAndSetSemantics {})
                    }
                }
            }
        }
        Canvas(Modifier.matchParentSize().zIndex(2f).clearAndSetSemantics {}) {
            val arc = 4f * hop * (1f - hop)
            drawKnight((knight.value + Offset(.5f, .5f)) * px, px * .34f, colors.target, arc)
            (coach as? KnightStep)?.let { drawCoachTap(at(it.cell), colors, phase) }
        }
    }
}
