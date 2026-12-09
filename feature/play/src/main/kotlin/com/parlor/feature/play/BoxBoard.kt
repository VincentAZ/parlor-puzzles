package com.parlor.feature.play

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.parlor.core.design.*
import com.parlor.core.game.BoxPusherEngine
import com.parlor.core.model.*
import kotlin.math.abs

/** Swipe to step and push; tap open floor to walk straight there. */
@Composable
internal fun BoxBoardView(board: BoxPusherBoard, enabled: Boolean, onMove: (Move) -> Unit, onIllegal: () -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    val worker = workerPosition(board)
    val boxes = boxPositions(board)
    val legal = remember(board) { BoxPusherEngine.legalMoves(board) }
    val reachable = remember(board) { BoxPusherEngine.walks(board).keys }
    val stuck = remember(board) { BoxPusherEngine.deadSquares(board) }
    val floor = remember(board.floor) { board.floor.toSet() }
    val latestBoard by rememberUpdatedState(board)
    val latestReachable by rememberUpdatedState(reachable)
    val latestMove by rememberUpdatedState(onMove)
    val latestIllegal by rememberUpdatedState(onIllegal)
    // The token looks where it last went.
    var facing by remember { mutableStateOf(Direction.DOWN) }
    var lastCell by remember { mutableIntStateOf(board.worker) }
    if (lastCell != board.worker) {
        val dx = board.worker % board.width - lastCell % board.width
        val dy = board.worker / board.width - lastCell / board.width
        facing = if (abs(dx) >= abs(dy)) (if (dx > 0) Direction.RIGHT else Direction.LEFT) else (if (dy > 0) Direction.DOWN else Direction.UP)
        lastCell = board.worker
    }
    val phase by coachPhase(coach != null)
    val breath by breathing()
    fun act(index: Int) {
        val now = latestBoard
        when {
            index == now.worker || index !in now.floor -> Unit
            index in latestReachable -> latestMove(WalkTo(index))
            index in now.boxes -> {
                val direction = Direction.entries.find { BoxPusherEngine.adjacent(now, now.worker, it) == index }
                if (direction != null) latestMove(WorkerStep(direction)) else latestIllegal()
            }
            else -> latestIllegal()
        }
    }
    TrayBoard(board.width, board.height, maxCell = 76.dp) { cell ->
        val px = with(LocalDensity.current) { cell.toPx() }
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            for (index in 0 until board.width * board.height) {
                val x = index % board.width
                val y = index / board.width
                val origin = Offset(x * px, y * px)
                if (index in floor) {
                    val gap = px * .03f
                    drawRoundRect(if ((x + y) % 2 == 0) colors.boardLight else colors.boardLight.darken(.035f),
                        origin + Offset(gap, gap), Size(px - gap * 2, px - gap * 2), CornerRadius(px * .12f))
                    if (index in board.goals) {
                        val center = origin + Offset(px / 2, px / 2)
                        drawCircle(colors.target.copy(alpha = .16f + .10f * breath), px * .30f, center)
                        drawCircle(colors.target, px * .30f, center, style = Stroke(px * .07f))
                        drawCircle(colors.target, px * .09f, center)
                    }
                } else {
                    // Only walls that border the floor are built; the rest of the tray stays open.
                    val borders = (-1..1).any { dy -> (-1..1).any { dx ->
                        val nx = x + dx; val ny = y + dy
                        nx in 0 until board.width && ny in 0 until board.height && (ny * board.width + nx) in floor
                    } }
                    if (borders) {
                        val gap = px * .03f
                        drawBlock(origin + Offset(gap, gap * .5f), Size(px - gap * 2, px - gap), colors.stone, px * .14f, px * .14f, px * .04f, gloss = .5f)
                    }
                }
            }
        }
        for (index in board.floor) key(index) {
            val kind = when {
                index == board.worker -> R.string.play_worker
                index in board.boxes && index in board.goals -> R.string.play_box_on_goal
                index in board.boxes -> R.string.play_box
                index in board.goals -> R.string.play_floor_goal
                else -> R.string.play_floor
            }
            val description = stringResource(R.string.play_box_cell, stringResource(kind), index / board.width + 1, index % board.width + 1)
            val actions = if (index == board.worker) legal.map { move ->
                CustomAccessibilityAction(moveDescription(board, move)) { if (enabled) { onMove(move); true } else false }
            } else emptyList()
            Box(Modifier.offset(cell * (index % board.width), cell * (index / board.width)).size(cell).testTag("box-cell-$index")
                .semantics {
                    contentDescription = description; customActions = actions
                    if (index != board.worker) onClick { if (enabled) { act(index); true } else false }
                })
        }
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            boxes.forEach { (cellIndex, point) ->
                val home = cellIndex in board.goals
                val trapped = !home && cellIndex in stuck
                val gap = px * .10f
                val origin = point.value * px + Offset(gap, gap * .7f)
                val body = Size(px - gap * 2, px - gap * 1.4f)
                val depth = px * .12f
                val wood = when { home -> colors.good; trapped -> colors.bad.lighten(.18f); else -> colors.gold.darken(.04f) }
                drawBlock(origin, body, wood, px * .13f, depth, px * .07f)
                val face = blockFace(origin, body, depth)
                val mark = Color.White.copy(alpha = .78f)
                val line = Stroke(px * .075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                if (home) drawPath(Path().apply {
                    moveTo(face.center.x - face.width * .22f, face.center.y)
                    lineTo(face.center.x - face.width * .05f, face.center.y + face.height * .18f)
                    lineTo(face.center.x + face.width * .24f, face.center.y - face.height * .18f)
                }, mark, style = line)
                else drawRoundRect(Color.Black.copy(alpha = .13f), face.topLeft + Offset(face.width * .2f, face.height * .2f),
                    Size(face.width * .6f, face.height * .6f), CornerRadius(px * .06f), style = Stroke(px * .05f))
            }
            val center = worker.value * px + Offset(px / 2, px * .47f)
            val radius = px * .33f
            drawToken(center, radius, colors.target, px * .09f, px * .10f)
            val look = Offset(facing.dx * radius * .22f, facing.dy * radius * .20f)
            for (side in listOf(-1f, 1f)) {
                val eye = center + look + Offset(side * radius * .34f, -radius * .06f)
                drawCircle(Color.White, radius * .22f, eye)
                drawCircle(Color(0xFF2B1E17), radius * .11f, eye + look * .45f)
            }
            when (coach) {
                is WalkTo -> drawCoachTap(board.point(coach.cell) * px + Offset(px / 2, px / 2), colors, phase)
                is WorkerStep -> {
                    val from = board.point(board.worker) * px + Offset(px / 2, px / 2)
                    drawCoachDrag(from, from + Offset(coach.direction.dx * px * 1.15f, coach.direction.dy * px * 1.15f), colors, phase)
                }
                else -> Unit
            }
        }
        // One gesture surface for the whole floor: a tap chooses a square, a swipe steps.
        Box(Modifier.matchParentSize().zIndex(5f).pointerInput(enabled, px, board.width, board.height) {
            if (!enabled) return@pointerInput
            var spent = Offset.Zero
            boardDrag(onPress = { spent = Offset.Zero }, preview = { distance ->
                if (distance != null) {
                    val pending = distance - spent
                    val stride = px * .62f
                    val direction = when {
                        abs(pending.x) >= abs(pending.y) && pending.x >= stride -> Direction.RIGHT
                        abs(pending.x) >= abs(pending.y) && pending.x <= -stride -> Direction.LEFT
                        abs(pending.y) > abs(pending.x) && pending.y >= stride -> Direction.DOWN
                        abs(pending.y) > abs(pending.x) && pending.y <= -stride -> Direction.UP
                        else -> null
                    }
                    if (direction != null) {
                        // Re-centre on the finger so a long swipe keeps walking.
                        spent = distance
                        latestMove(WorkerStep(direction))
                    }
                }
            }, drop = {}, tap = { point ->
                val column = (point.x / px).toInt()
                val row = (point.y / px).toInt()
                if (column in 0 until board.width && row in 0 until board.height) act(row * board.width + column)
            })
        })
    }
}
