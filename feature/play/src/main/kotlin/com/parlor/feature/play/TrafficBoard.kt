package com.parlor.feature.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.parlor.core.design.*
import com.parlor.core.game.TrafficJamEngine
import com.parlor.core.model.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Blocks slide along their length. Drag one; it stops where the board says it must. */
@Composable
internal fun TrafficBoardView(board: TrafficJamBoard, enabled: Boolean, onMove: (Move) -> Unit,
                              onPickup: () -> Unit, onIllegal: () -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    val legal = remember(board) { TrafficJamEngine.legalMoves(board).filterIsInstance<Translate>() }
    val exit = remember(board) {
        legal.find { it.to == board.width }?.let { move ->
            val car = board.pieces.first { it.id == move.pieceId }
            val outside = Offset((move.to - car.x).toFloat(), 0f)
            SlideExit(outside - Offset(car.length.toFloat(), 0f), outside)
        }
    }
    val slide = remember(board, enabled) { SlideDrag<String>() }
    val positions = board.pieces.associate { piece ->
        piece.id to key(piece.id) { draggableBoardPoint(Offset(piece.x.toFloat(), piece.y.toFloat())) }
    }
    val latestMove by rememberUpdatedState(onMove)
    val latestPickup by rememberUpdatedState(onPickup)
    val latestIllegal by rememberUpdatedState(onIllegal)
    val description = stringResource(R.string.play_board_description)
    val phase by coachPhase(coach != null, ambient = true)
    val scope = rememberCoroutineScope()
    TrayBoard(board.width, board.height, exit = { cell -> TrayExit(false, board.exitRow * cell, cell) }, description = description) { cell ->
        val px = with(LocalDensity.current) { cell.toPx() }
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            drawSeats(board.width, board.height, px, colors)
            // The way out, just beyond the opening in the rim.
            drawChevrons(Offset(board.width * px + TrayRim.toPx() * .5f, (board.exitRow + .5f) * px), px * .16f,
                colors.target.copy(alpha = .9f), phase)
        }
        slide.piece?.takeIf { slide.landing != Offset.Zero }?.let { id ->
            val piece = board.pieces.first { it.id == id }
            val leaving = exit?.takeIf { id == board.targetId && slide.landing == it.outside }
            if (leaving == null) {
                val horizontal = piece.axis == Axis.HORIZONTAL
                SlideLandingMarker(Offset(piece.x.toFloat(), piece.y.toFloat()) + slide.landing,
                    if (horizontal) piece.length else 1, if (horizontal) 1 else piece.length, cell)
            }
        }
        board.pieces.forEachIndexed { index, piece ->
            key(piece.id) {
                val position = positions.getValue(piece.id)
                val horizontal = piece.axis == Axis.HORIZONTAL
                val width = if (horizontal) piece.length else 1
                val height = if (horizontal) 1 else piece.length
                val isTarget = piece.id == board.targetId
                val moves = legal.filter { it.pieceId == piece.id }
                val lift by animateFloatAsState(if (slide.touched == piece.id) 1f else 0f, GameMotion.press(), label = "lift")
                val wobble = remember { Animatable(0f) }
                val color = if (isTarget) colors.target else colors.pieces[index % colors.pieces.size]
                val pieceDescription = stringResource(R.string.play_piece_description, piece.id,
                    stringResource(if (horizontal) R.string.play_horizontal else R.string.play_vertical), piece.y + 1, piece.x + 1, piece.length)
                val actions = moves.map { move ->
                    val label = if (move.to == board.width) stringResource(R.string.play_exit_description, piece.id) else
                        stringResource(R.string.play_destination_description, piece.id,
                            stringResource(if (horizontal) R.string.play_column else R.string.play_row), move.to + 1)
                    CustomAccessibilityAction(label) { if (enabled) { onMove(move); true } else false }
                }
                Box(Modifier.offset { IntOffset((position.value.x * px).roundToInt(), (position.value.y * px).roundToInt()) }
                    .size(cell * width, cell * height)
                    .zIndex(if (slide.touched == piece.id) 2f else 1f)
                    .testTag("piece-${piece.id}")
                    .semantics { contentDescription = pieceDescription; customActions = actions }
                    .pointerInput(board, piece, enabled, px) {
                        if (!enabled) return@pointerInput
                        val offsets = moves.map { if (horizontal) Offset((it.to - piece.position).toFloat(), 0f) else Offset(0f, (it.to - piece.position).toFloat()) }
                        boardDrag(if (horizontal) Orientation.Horizontal else Orientation.Vertical,
                            onPress = { slide.grab(piece.id, Offset(piece.x.toFloat(), piece.y.toFloat()), position) },
                            preview = { distance ->
                                if (distance == null) slide.clear()
                                else {
                                    if (slide.piece == null && moves.isNotEmpty()) latestPickup()
                                    slide.track(distance / px, offsets, exit.takeIf { isTarget })
                                }
                            },
                            drop = {
                                val end = slide.landing
                                val to = piece.position + (if (horizontal) end.x else end.y).roundToInt()
                                moves.find { it.to == to && end != Offset.Zero }?.let(latestMove)
                            },
                            tap = {
                                // A tap shows which way this block can go; a boxed-in block shrugs.
                                if (moves.isEmpty()) latestIllegal()
                                scope.launch {
                                    wobble.snapTo(0f)
                                    wobble.animateTo(0f, keyframes { durationMillis = 260; 1f at 60; -1f at 150; .4f at 210 })
                                }
                            })
                    }
                    .graphicsLayer {
                        val grow = 1f + .03f * lift
                        scaleX = grow; scaleY = grow
                        val nudge = wobble.value * (if (moves.isEmpty()) 2.dp else 5.dp).toPx()
                        if (horizontal) translationX = nudge else translationY = nudge
                        // Past the opening the block is on its way off the table.
                        val out = (position.value.x - (board.width - piece.length)) / piece.length
                        alpha = if (isTarget) (1f - out.coerceIn(0f, 1f) * out.coerceIn(0f, 1f)).coerceIn(0f, 1f) else 1f
                    }
                    .drawBehind {
                        val gap = px * .045f
                        val depth = px * .11f
                        val origin = Offset(gap, gap)
                        val body = Size(size.width - gap * 2, size.height - gap * 2)
                        drawBlock(origin, body, color, px * .17f, depth, px * (.07f + .12f * lift))
                        val face = blockFace(origin, body, depth)
                        if (isTarget) drawChevrons(face.center, px * .20f, colors.onTarget.copy(alpha = .92f), phase)
                        else {
                            // Grip dots run along the direction of travel.
                            val dot = Color.White.copy(alpha = .30f)
                            for (step in -1..1) drawCircle(dot, px * .035f,
                                face.center + if (horizontal) Offset(step * px * .13f, 0f) else Offset(0f, step * px * .13f))
                        }
                    })
            }
        }
        (coach as? Translate)?.let { move ->
            val piece = board.pieces.firstOrNull { it.id == move.pieceId } ?: return@let
            val horizontal = piece.axis == Axis.HORIZONTAL
            Canvas(Modifier.matchParentSize().zIndex(3f).clearAndSetSemantics {}) {
                val half = Offset((if (horizontal) piece.length else 1) / 2f, (if (horizontal) 1 else piece.length) / 2f)
                val from = (Offset(piece.x.toFloat(), piece.y.toFloat()) + half) * px
                val shift = (move.to - piece.position).toFloat().coerceAtMost(board.width - piece.position - .2f)
                val to = from + (if (horizontal) Offset(shift, 0f) else Offset(0f, shift)) * px
                drawCoachDrag(from, to, colors, phase)
            }
        }
    }
}
