package com.parlor.feature.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.parlor.core.design.*
import com.parlor.core.game.*
import com.parlor.core.model.*

private class PegFlight(val source: Int, val target: Int, start: Offset) {
    val position = Animatable(start, Offset.VectorConverter)
    var landed by mutableStateOf(false)
}

private class PegMemory(var board: PegBoard) { var release: Offset? = null }

/** Drag a peg over its neighbour, or tap a peg and then one of the holes that light up. */
@Composable
internal fun PegBoardView(board: PegBoard, enabled: Boolean, onMove: (Move) -> Unit, onIllegal: () -> Unit,
                          onPickup: () -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    val reduced = LocalReducedMotion.current
    val geometry = remember(board.layout) { pegGeometry(board.layout) }
    val holes = remember(geometry) { geometry.holes.sorted() }
    val legal = remember(board) { PegEngine.legalMoves(board).filterIsInstance<JumpPeg>() }
    val jumps = remember(legal) { legal.groupBy { it.from } }
    var selected by remember(board, enabled) { mutableStateOf<Int?>(null) }
    var dragged by remember(board, enabled) { mutableStateOf<Int?>(null) }
    var displacement by remember(board, enabled) { mutableStateOf(Offset.Zero) }
    var hovered by remember(board, enabled) { mutableStateOf<JumpPeg?>(null) }
    fun center(index: Int): Offset {
        val row = index / geometry.width
        val inset = if (board.layout == PegLayout.TRIANGLE) (geometry.height - 1 - row) / 2f else 0f
        return Offset(index % geometry.width + inset + .5f, row + .5f)
    }
    fun landingAt(index: Int, distance: Offset): JumpPeg? {
        val point = center(index) + distance
        val closest = jumps[index]?.minByOrNull { (center(it.to) - point).getDistanceSquared() }
        return closest?.takeIf { (center(it.to) - point).getDistanceSquared() <= .8f * .8f }
    }
    // Any change of one mover and one captured peg is shown as a flight, whether it came
    // from a tap, a drag, undo or a demonstration.
    val memory = remember { PegMemory(board) }
    val flight = remember(board) {
        val before = memory.board.pegs.toSet()
        val after = board.pegs.toSet()
        val added = after - before
        val removed = before - after
        val route = when {
            added.size == 1 && removed.size == 2 -> removed.maxBy { (center(it) - center(added.single())).getDistanceSquared() } to added.single()
            added.size == 2 && removed.size == 1 -> removed.single() to added.maxBy { (center(it) - center(removed.single())).getDistanceSquared() }
            else -> null
        }
        val start = memory.release
        memory.board = board
        memory.release = null
        if (route == null || reduced) null else PegFlight(route.first, route.second, start ?: center(route.first))
    }
    LaunchedEffect(flight) { flight?.run { position.animateTo(center(target), GameMotion.settle()); landed = true } }
    val occupancy = holes.associateWith { index -> key(index) { boardAmount(if (index in board.pegs) 1f else 0f, GameMotion.pop()) } }
    val latestMove by rememberUpdatedState(onMove)
    val latestPickup by rememberUpdatedState(onPickup)
    val latestIllegal by rememberUpdatedState(onIllegal)
    val phase by coachPhase(coach != null)
    val breath by breathing()
    fun tapHole(index: Int?) {
        val from = selected
        when {
            index == null -> selected = null
            index in board.pegs -> when {
                from == index -> selected = null
                jumps[index].isNullOrEmpty() -> { selected = null; latestIllegal() }
                else -> { selected = index; latestPickup() }
            }
            from != null -> { selected = null; if (JumpPeg(from, index) in legal) latestMove(JumpPeg(from, index)) else latestIllegal() }
            else -> latestIllegal()
        }
    }
    TrayBoard(geometry.width, geometry.height, maxCell = 76.dp) { cell ->
        val px = with(LocalDensity.current) { cell.toPx() }
        for (index in holes) key(index) {
            val occupied = index in board.pegs
            val state = stringResource(if (occupied) R.string.play_peg_occupied else R.string.play_peg_empty)
            val description = stringResource(R.string.play_peg_cell, state, index / geometry.width + 1, index % geometry.width + 1) +
                if (index == board.goal) " " + stringResource(R.string.play_peg_goal_hole) else ""
            val actions = jumps[index].orEmpty().map { move ->
                CustomAccessibilityAction(moveDescription(board, move)) { if (enabled) { onMove(move); true } else false }
            }
            val at = center(index)
            Box(Modifier.offset(cell * (at.x - .5f), cell * (at.y - .5f)).size(cell).testTag("peg-$index")
                .semantics {
                    contentDescription = description; this.selected = selected == index; customActions = actions
                    onClick { if (enabled) { tapHole(index); true } else false }
                })
        }
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            val radius = px * .30f
            val targets = (selected ?: dragged)?.let { jumps[it].orEmpty().map { move -> move.to } }.orEmpty()
            for (index in holes) {
                val at = center(index) * px
                // On a dark tray the holes are picked out in a lighter tone, or they vanish.
                drawCircle(if (colors.dark) Color.White.copy(alpha = .10f) else Color.Black.copy(alpha = .20f), radius * .92f, at)
                drawCircle(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .22f), Color.Transparent), at.y - radius, at.y + radius * .3f), radius * .92f, at)
                drawCircle(Color.White.copy(alpha = .14f), radius * .92f, at + Offset(0f, 1.dp.toPx()), style = Stroke(1.dp.toPx()))
                if (index == board.goal) drawCircle(colors.gold, radius * 1.22f, at, style = Stroke(px * .06f))
                if (index in targets) {
                    val strong = hovered?.to == index
                    drawCircle(colors.target.copy(alpha = if (strong) 1f else .55f + .35f * breath), radius * (if (strong) 1.12f else .62f + .12f * breath), at,
                        style = Stroke(px * if (strong) .09f else .07f))
                }
            }
            for (index in holes) {
                if (index == dragged) continue
                if (flight != null && !flight.landed && (index == flight.target || index == flight.source)) continue
                val amount = occupancy.getValue(index).value
                if (amount <= .02f) continue
                val chosen = index == selected
                val at = center(index) * px - Offset(0f, radius * (.16f + if (chosen) .22f + .06f * breath else 0f))
                drawOrb(at, radius * amount.coerceAtMost(1.15f), if (chosen) colors.target.lighten(.12f) else colors.target,
                    radius * (if (chosen) .9f else .35f), amount.coerceIn(0f, 1f))
            }
            if (flight != null && !flight.landed) {
                val at = flight.position.value * px
                val total = (center(flight.target) - center(flight.source)).getDistance().coerceAtLeast(.01f)
                val along = 1f - ((center(flight.target) - flight.position.value).getDistance() / total).coerceIn(0f, 1f)
                val arc = 4f * along * (1f - along)
                drawOrb(at - Offset(0f, radius * (.16f + .9f * arc)), radius * (1f + .18f * arc), colors.target, radius * (.35f + arc))
            }
            dragged?.let { index ->
                drawOrb((center(index) + displacement) * px - Offset(0f, radius * .55f), radius * 1.16f, colors.target.lighten(.10f), radius * 1.1f)
            }
            (coach as? JumpPeg)?.let { drawCoachDrag(center(it.from) * px, center(it.to) * px, colors, phase) }
        }
        Box(Modifier.matchParentSize().zIndex(5f).pointerInput(board, enabled, px) {
            if (!enabled) return@pointerInput
            fun holeAt(point: Offset): Int? = holes.minByOrNull { (center(it) * px - point).getDistanceSquared() }
                ?.takeIf { (center(it) * px - point).getDistance() <= px * .62f }
            var pressed: Int? = null
            boardDrag(onPress = { point -> pressed = holeAt(point)?.takeIf { it in board.pegs } }, preview = { distance ->
                val index = pressed
                if (distance == null) { dragged = null; displacement = Offset.Zero; hovered = null }
                else if (index != null) {
                    if (dragged == null) { selected = null; latestPickup() }
                    dragged = index
                    displacement = distance / px
                    hovered = landingAt(index, distance / px)
                }
            }, drop = { distance ->
                val index = pressed
                if (index != null) {
                    val move = landingAt(index, distance / px)
                    if (move != null) { memory.release = center(index) + distance / px; latestMove(move) }
                    else if (distance.getDistance() >= px * .75f) latestIllegal()
                }
            }, tap = { point -> tapHole(holeAt(point)) })
        })
    }
}
