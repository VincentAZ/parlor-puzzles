package com.parlor.feature.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.parlor.core.design.*
import com.parlor.core.game.QueensEngine
import com.parlor.core.model.*

/** Tap a square to set a queen down; tap her again to pick her up. */
@Composable
internal fun QueensBoardView(board: QueensBoard, enabled: Boolean, onMove: (Move) -> Unit, onIllegal: () -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    // When a square is refused, show the line of attack that rules it out.
    var clash by remember(board) { mutableStateOf<Pair<Int, List<Int>>?>(null) }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(clash) {
        if (clash != null) { flash.snapTo(1f); flash.animateTo(0f, tween(900)); clash = null }
    }
    val presence = (0 until board.side * board.side).map { index -> key(index) { boardAmount(if (index in board.queens) 1f else 0f, GameMotion.pop()) } }
    val phase by coachPhase(coach != null)
    TrayBoard(board.side, board.side, maxCell = 84.dp) { cell ->
        val px = with(LocalDensity.current) { cell.toPx() }
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            drawCheckerboard(board.side, px, colors)
            for (index in board.blocked) {
                val gap = px * .12f
                drawBlock(Offset(index % board.side * px + gap, index / board.side * px + gap), Size(px - gap * 2, px - gap * 2),
                    colors.stone, px * .14f, px * .10f, px * .04f, gloss = .4f)
            }
        }
        Column {
            for (y in 0 until board.side) Row {
                for (x in 0 until board.side) {
                    val index = y * board.side + x
                    val fixed = index in board.fixed
                    val occupied = index in board.queens
                    val blocked = index in board.blocked
                    val kind = stringResource(when { fixed -> R.string.play_fixed_queen; occupied -> R.string.play_queen; blocked -> R.string.play_blocked_square; else -> R.string.play_empty_square })
                    val description = stringResource(R.string.play_chess_cell, kind, y + 1, x + 1)
                    val move = if (occupied) RemoveQueen(index) else PlaceQueen(index)
                    val actions = if (!fixed && QueensEngine.apply(board, move) != null)
                        listOf(CustomAccessibilityAction(moveDescription(board, move)) { if (enabled) { onMove(move); true } else false }) else emptyList()
                    Box(Modifier.size(cell).testTag("queen-$index")
                        .semantics { contentDescription = description; customActions = actions }
                        .clickable(remember { MutableInteractionSource() }, null, enabled, role = Role.Button) {
                            val attackers = if (occupied) emptyList() else board.queens.filter { QueensEngine.attacks(board.side, it, index) }
                            when {
                                fixed || blocked -> onIllegal()
                                attackers.isNotEmpty() -> { clash = index to attackers; onIllegal() }
                                else -> onMove(move)
                            }
                        })
                }
            }
        }
        Canvas(Modifier.matchParentSize().zIndex(1f).clearAndSetSemantics {}) {
            fun at(index: Int) = Offset((index % board.side + .5f) * px, (index / board.side + .5f) * px)
            for (index in 0 until board.side * board.side) {
                val amount = presence[index].value
                if (amount > .02f) drawQueen(at(index), px * .34f, if (index in board.fixed) colors.rimDark else colors.target, amount.coerceAtMost(1.12f))
            }
            for (index in board.fixed) {
                // A brass stud marks the queens that came with the board.
                drawCircle(colors.gold, px * .07f, at(index) + Offset(px * .27f, px * .27f))
            }
            clash?.let { (cell, attackers) ->
                val strength = flash.value
                for (attacker in attackers) drawLine(colors.bad.copy(alpha = .85f * strength), at(attacker), at(cell), px * .10f, StrokeCap.Round)
                val reach = px * .20f
                val mark = colors.bad.copy(alpha = strength)
                drawLine(mark, at(cell) - Offset(reach, reach), at(cell) + Offset(reach, reach), px * .11f, StrokeCap.Round)
                drawLine(mark, at(cell) + Offset(-reach, reach), at(cell) + Offset(reach, -reach), px * .11f, StrokeCap.Round)
            }
            when (coach) {
                is PlaceQueen -> drawCoachTap(at(coach.cell), colors, phase)
                is RemoveQueen -> drawCoachTap(at(coach.cell), colors, phase)
                else -> Unit
            }
        }
    }
}
