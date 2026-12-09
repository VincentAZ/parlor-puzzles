package com.parlor.feature.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.parlor.core.design.*
import com.parlor.core.game.HanoiEngine
import com.parlor.core.model.*
import kotlin.math.floor

/** Drag the top disc to another peg, or tap a peg to lift its disc and tap where it should go. */
@Composable
internal fun HanoiBoardView(board: HanoiBoard, enabled: Boolean, onMove: (Move) -> Unit, onIllegal: () -> Unit,
                            onPickup: () -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    val formats = rememberDisplayFormats()
    val disks = board.pegs.sumOf { it.size }
    val legal = remember(board) { HanoiEngine.legalMoves(board).filterIsInstance<TransferDisk>() }
    var picked by remember(board, enabled) { mutableStateOf<Int?>(null) }
    var hovered by remember(board, enabled) { mutableStateOf<Int?>(null) }
    var dragged by remember(board, enabled) { mutableStateOf<Int?>(null) }
    val liftLevel = disks + 1.15f
    val targets = (1..disks).associateWith { disk ->
        val peg = board.pegs.indexOfFirst { disk in it }
        val level = board.pegs[peg].indexOf(disk)
        Offset(peg.toFloat(), if (picked == peg && level == board.pegs[peg].lastIndex) liftLevel else level.toFloat())
    }
    val positions = targets.mapValues { (disk, point) -> key(disk) { draggableBoardPoint(point) } }
    val latestMove by rememberUpdatedState(onMove)
    val latestPickup by rememberUpdatedState(onPickup)
    val latestIllegal by rememberUpdatedState(onIllegal)
    val phase by coachPhase(coach != null)
    val breath by breathing()
    val draggedDisk = dragged?.let { board.pegs[it].lastOrNull() }
    fun tapPeg(index: Int) {
        val from = picked
        when {
            from == null -> if (board.pegs[index].isEmpty()) latestIllegal() else { picked = index; latestPickup() }
            from == index -> picked = null
            else -> { picked = null; latestMove(TransferDisk(from, index)) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val pegCount = board.pegs.size
        val width = minOf(maxWidth, 600.dp)
        val column = width / pegCount
        val baseHeight = 20.dp
        val labelHeight = 30.dp
        val levels = disks + 2.3f
        val diskHeight = minOf(46.dp, column * .36f, (maxHeight - baseHeight - labelHeight) / levels).coerceAtLeast(10.dp)
        val stage = diskHeight * levels
        val density = LocalDensity.current
        val columnPx = with(density) { column.toPx() }
        val diskPx = with(density) { diskHeight.toPx() }
        BoardCoordinates {
            Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(width, stage + baseHeight).singlePointerBoard()) {
                    Row(Modifier.fillMaxSize()) {
                        board.pegs.forEachIndexed { index, peg ->
                            val contents = if (peg.isEmpty()) stringResource(R.string.play_empty_peg) else peg.reversed().joinToString { formats.integer(it) }
                            val description = stringResource(R.string.play_peg_description, index + 1, contents)
                            val actions = legal.filter { it.from == index }
                                .map { move -> CustomAccessibilityAction(moveDescription(board, move)) { if (enabled) { onMove(move); true } else false } }
                            val selection = picked == index
                            val tapLabel = stringResource(R.string.play_select_top_disk)
                            Box(Modifier.weight(1f).fillMaxHeight().testTag("hanoi-peg-$index")
                                .semantics {
                                    contentDescription = description; selected = selection; customActions = actions
                                    role = Role.Button
                                    onClick(tapLabel) { if (enabled) { tapPeg(index); true } else false }
                                }
                                .pointerInput(board, enabled, columnPx, diskPx) {
                                    if (!enabled) return@pointerInput
                                    val disk = peg.lastOrNull()
                                    val position = disk?.let(positions::getValue)
                                    val base = Offset(index.toFloat(), peg.lastIndex.toFloat())
                                    var grabX = 0f
                                    var previousTravel = Offset.Zero
                                    boardDrag(onPress = { contact ->
                                        grabX = contact.x
                                        previousTravel = Offset.Zero
                                    }, preview = { distance ->
                                        if (position == null) return@boardDrag
                                        if (distance == null) {
                                            if (dragged != null) { dragged = null; picked = null }
                                            position.release()
                                            hovered = null
                                        } else {
                                            if (dragged == null) { position.grab(); latestPickup() }
                                            val offset = position.value - base
                                            val step = distance - previousTravel
                                            previousTravel = distance
                                            val next = Offset(
                                                (offset.x + step.x / columnPx).coerceIn(-base.x, pegCount - 1 - base.x),
                                                (offset.y - step.y / diskPx).coerceIn(-base.y, levels - 1f - base.y))
                                            dragged = index
                                            position.place(base + next)
                                            val over = index + floor((grabX + distance.x) / columnPx).toInt()
                                            hovered = over.takeIf { TransferDisk(index, it) in legal }
                                        }
                                    }, drop = {
                                        val target = hovered
                                        if (target != null) latestMove(TransferDisk(index, target))
                                        else if (position != null && (position.value.x - base.x).let { it > .5f || it < -.5f }) latestIllegal()
                                    }, tap = { tapPeg(index) })
                                })
                        }
                    }
                    // One drawing plane lets a disc travel between pegs without clipping at each column.
                    Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
                        val baseTop = stage.toPx()
                        val post = 10.dp.toPx()
                        val postTop = baseTop - diskPx * (disks + .75f)
                        fun diskWidth(disk: Int) = columnPx * (.30f + .62f * disk / disks)
                        hovered?.let { peg ->
                            drawRoundRect(Color.White.copy(alpha = if (colors.dark) .07f else .30f),
                                Offset(peg * columnPx + 4.dp.toPx(), postTop - diskPx * .9f),
                                Size(columnPx - 8.dp.toPx(), baseTop - postTop + diskPx * .9f), CornerRadius(18.dp.toPx()))
                        }
                        board.pegs.indices.forEach { index ->
                            val x = (index + .5f) * columnPx
                            softShadow(Offset(x - post / 2, postTop), Size(post, baseTop - postTop), post / 2, 4.dp.toPx())
                            drawRoundRect(Brush.horizontalGradient(listOf(colors.rimLight, colors.rim, colors.rimDark), x - post / 2, x + post / 2),
                                Offset(x - post / 2, postTop), Size(post, baseTop - postTop + 4.dp.toPx()), CornerRadius(post / 2))
                            if (index == board.goalPeg) drawStar(Offset(x, postTop - 11.dp.toPx()), 11.dp.toPx() * (1f + .08f * breath), true, colors)
                        }
                        drawBlock(Offset(0f, baseTop), Size(size.width, baseHeight.toPx()), colors.rim, 9.dp.toPx(), 6.dp.toPx(), 8.dp.toPx())
                        val hover = hovered
                        if (hover != null && draggedDisk != null) {
                            val w = diskWidth(draggedDisk)
                            drawRoundRect(colors.ink.copy(alpha = .45f),
                                Offset((hover + .5f) * columnPx - w / 2, baseTop - (board.pegs[hover].size + 1) * diskPx + 2.dp.toPx()),
                                Size(w, diskPx - 4.dp.toPx()), CornerRadius(diskPx / 2), style = Stroke(2.dp.toPx()))
                        }
                        positions.entries.sortedBy { (disk, point) -> if (point.held || point.value != targets.getValue(disk)) 1 else 0 }.forEach { (disk, point) ->
                            val place = point.value
                            val w = diskWidth(disk)
                            val raised = point.held || place.y > board.pegs.maxOf { it.size }
                            drawBlock(Offset((place.x + .5f) * columnPx - w / 2, baseTop - (place.y + 1f) * diskPx + 1.dp.toPx()),
                                Size(w, diskPx - 1.dp.toPx()), colors.pieces[(disk - 1) % colors.pieces.size], diskPx / 2,
                                diskPx * .22f, if (raised) diskPx * .7f else diskPx * .18f)
                        }
                        (coach as? TransferDisk)?.let { move ->
                            val from = Offset((move.from + .5f) * columnPx, baseTop - (board.pegs[move.from].size - .5f) * diskPx)
                            val to = Offset((move.to + .5f) * columnPx, baseTop - (board.pegs[move.to].size + .5f) * diskPx)
                            drawCoachDrag(from, to, colors, phase)
                        }
                    }
                }
                Row(Modifier.width(width).height(labelHeight)) {
                    board.pegs.indices.forEach { index ->
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            if (index == board.goalPeg) Text(stringResource(R.string.play_goal_peg).uppercase(),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = colors.goldDeep, modifier = Modifier.clearAndSetSemantics {})
                        }
                    }
                }
            }
        }
    }
}
