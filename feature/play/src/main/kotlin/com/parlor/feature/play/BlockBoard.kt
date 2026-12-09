package com.parlor.feature.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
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
import com.parlor.core.game.BlockEscapeEngine
import com.parlor.core.model.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Drag any block into free space. The big red one leaves through the gap at the bottom. */
@Composable
internal fun BlockBoardView(board: BlockEscapeBoard, enabled: Boolean, onMove: (Move) -> Unit, onIllegal: () -> Unit,
                            onPickup: () -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    val legal = remember(board) { BlockEscapeEngine.legalMoves(board).filterIsInstance<SlideBlock>() }
    val slide = remember(board, enabled) { SlideDrag<String>() }
    val target = board.blocks.first { it.id == board.targetId }
    val exit = remember(board) {
        legal.find { it.y == board.height }?.let { move ->
            val block = board.blocks.first { it.id == move.id }
            val outside = Offset(0f, (move.y - block.y).toFloat())
            SlideExit(outside - Offset(0f, block.height.toFloat()), outside)
        }
    }
    val stops = remember(board) {
        board.blocks.associate { block -> block.id to legal.filter { it.id == block.id }
            .map { Offset((it.x - block.x).toFloat(), (it.y - block.y).toFloat()) } }
    }
    val targets = board.blocks.associate { it.id to Offset(it.x.toFloat(), it.y.toFloat()) }
    val positions = targets.mapValues { (id, point) -> key(id) { draggableBoardPoint(point) } }
    val latestMove by rememberUpdatedState(onMove)
    val latestPickup by rememberUpdatedState(onPickup)
    val latestIllegal by rememberUpdatedState(onIllegal)
    val phase by coachPhase(coach != null, ambient = true)
    val scope = rememberCoroutineScope()
    TrayBoard(board.width, board.height, maxCell = 96.dp,
        exit = { cell -> TrayExit(true, board.exitColumn * cell, target.width * cell) }) { cell ->
        val px = with(LocalDensity.current) { cell.toPx() }
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            drawSeats(board.width, board.height, px, colors)
            val mouth = Offset((board.exitColumn + target.width / 2f) * px, board.height * px + TrayRim.toPx() * .55f)
            rotate(90f, mouth) { drawChevrons(mouth, px * .15f, colors.target.copy(alpha = .9f), phase) }
        }
        slide.piece?.takeIf { slide.landing != Offset.Zero }?.let { id ->
            val block = board.blocks.first { it.id == id }
            if (!(id == board.targetId && slide.landing == exit?.outside))
                SlideLandingMarker(targets.getValue(id) + slide.landing, block.width, block.height, cell)
        }
        board.blocks.forEach { block ->
            key(block.id) {
                val position = positions.getValue(block.id)
                val isTarget = block.id == board.targetId
                val moves = stops.getValue(block.id)
                val lift by animateFloatAsState(if (slide.touched == block.id) 1f else 0f, GameMotion.press(), label = "lift")
                val wobble = remember { Animatable(0f) }
                val color = when {
                    isTarget -> colors.target
                    block.width == 1 && block.height == 1 -> colors.pieces[2]
                    block.width == 1 -> colors.pieces[0]
                    block.height == 1 -> colors.pieces[1]
                    else -> colors.pieces[3]
                }
                val description = stringResource(R.string.play_block_cell, block.id, block.y + 1, block.x + 1, block.width, block.height)
                val actions = legal.filter { it.id == block.id }.map { move ->
                    CustomAccessibilityAction(moveDescription(board, move)) { if (enabled) { onMove(move); true } else false }
                }
                Box(Modifier.offset { IntOffset((position.value.x * px).roundToInt(), (position.value.y * px).roundToInt()) }
                    .size(cell * block.width, cell * block.height)
                    .zIndex(if (slide.touched == block.id) 2f else 1f)
                    .testTag("block-${block.id}")
                    .semantics { contentDescription = description; customActions = actions }
                    .pointerInput(board, enabled, px) {
                        if (!enabled) return@pointerInput
                        boardDrag(onPress = { slide.grab(block.id, targets.getValue(block.id), position) },
                            preview = { distance ->
                                if (distance == null) slide.clear()
                                else {
                                    if (slide.piece == null && moves.isNotEmpty()) latestPickup()
                                    slide.track(distance / px, moves, exit.takeIf { isTarget })
                                }
                            },
                            drop = {
                                val end = slide.landing
                                if (end != Offset.Zero) latestMove(SlideBlock(block.id, block.x + end.x.roundToInt(), block.y + end.y.roundToInt()))
                            },
                            tap = {
                                if (moves.isEmpty()) latestIllegal()
                                scope.launch { wobble.snapTo(0f); wobble.animateTo(0f, keyframes { durationMillis = 260; 1f at 60; -1f at 150; .4f at 210 }) }
                            })
                    }
                    .graphicsLayer {
                        val grow = 1f + .025f * lift
                        scaleX = grow; scaleY = grow
                        translationX = wobble.value * 3.dp.toPx()
                        val out = (position.value.y - (board.height - block.height)) / block.height
                        alpha = if (isTarget) (1f - out.coerceIn(0f, 1f) * out.coerceIn(0f, 1f)).coerceIn(0f, 1f) else 1f
                    }
                    .drawBehind {
                        val gap = px * .04f
                        val depth = px * .10f
                        val origin = Offset(gap, gap)
                        val body = Size(size.width - gap * 2, size.height - gap * 2)
                        drawBlock(origin, body, color, px * .16f, depth, px * (.06f + .12f * lift))
                        val face = blockFace(origin, body, depth)
                        if (isTarget) rotate(90f, face.center) { drawChevrons(face.center, px * .24f, colors.onTarget.copy(alpha = .92f), phase) }
                        else drawCircle(Color.White.copy(alpha = .28f), px * .05f, face.center)
                    })
            }
        }
        (coach as? SlideBlock)?.let { move ->
            val block = board.blocks.firstOrNull { it.id == move.id } ?: return@let
            Canvas(Modifier.matchParentSize().zIndex(3f).clearAndSetSemantics {}) {
                val half = Offset(block.width / 2f, block.height / 2f)
                val from = (Offset(block.x.toFloat(), block.y.toFloat()) + half) * px
                val to = (Offset(move.x.toFloat(), move.y.toFloat().coerceAtMost(board.height - block.height + .6f)) + half) * px
                drawCoachDrag(from, to, colors, phase)
            }
        }
    }
}
