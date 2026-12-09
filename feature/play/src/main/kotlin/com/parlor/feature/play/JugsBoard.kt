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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.parlor.core.design.*
import com.parlor.core.game.JugsEngine
import com.parlor.core.model.*
import kotlin.math.roundToInt

/** Fill from above, empty below, and pour by dragging one jug onto another (or tap one, then the other). */
@Composable
internal fun JugsBoardView(board: JugsBoard, enabled: Boolean, onMove: (Move) -> Unit, onIllegal: () -> Unit,
                           onPickup: () -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    val formats = rememberDisplayFormats()
    var selected by remember(board, enabled) { mutableStateOf<Int?>(null) }
    var dragging by remember(board, enabled) { mutableStateOf<Int?>(null) }
    var dragOffset by remember(board, enabled) { mutableStateOf(Offset.Zero) }
    var over by remember(board, enabled) { mutableStateOf<Int?>(null) }
    val largest = board.capacities.max()
    val legal = remember(board) { JugsEngine.legalMoves(board) }
    val levels = board.amounts.mapIndexed { index, amount -> key(index) { boardAmount(amount.toFloat() / board.capacities[index]) } }
    val latestMove by rememberUpdatedState(onMove)
    val latestPickup by rememberUpdatedState(onPickup)
    val latestIllegal by rememberUpdatedState(onIllegal)
    val phase by coachPhase(coach != null)
    val breath by breathing()
    fun tapJug(index: Int) {
        val from = selected
        when {
            from == null -> if (board.amounts[index] == 0) latestIllegal() else { selected = index; latestPickup() }
            from == index -> selected = null
            else -> { selected = null; latestMove(PourJug(from, index)) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val count = board.capacities.size
        val column = minOf(maxWidth / count, 156.dp)
        val height = minOf(maxHeight, 470.dp)
        // A short pane (a half-folded screen, a split window) drops the captions and tightens
        // the rows so the jugs still get most of the height.
        val compact = maxHeight < 340.dp
        val button = if (compact) 34.dp else 46.dp
        val controls = if (compact) 42.dp else 76.dp
        val labelHeight = if (compact) 22.dp else 34.dp
        val columnPx = with(LocalDensity.current) { column.toPx() }
        BoardCoordinates {
            Box(Modifier.size(column * count, height).singlePointerBoard()) {
                Row(Modifier.fillMaxSize()) {
                    board.capacities.forEachIndexed { index, capacity ->
                        val amount = board.amounts[index]
                        val isTarget = capacity >= board.target && (board.targetJug == null || board.targetJug == index)
                        val reached = isTarget && amount == board.target
                        val description = stringResource(R.string.play_jug_description, index + 1, amount, capacity)
                        val actions = legal.filter { move -> when (move) { is FillJug -> move.jug == index; is EmptyJug -> move.jug == index; is PourJug -> move.from == index; else -> false } }
                            .map { move -> CustomAccessibilityAction(moveDescription(board, move)) { if (enabled) { onMove(move); true } else false } }
                        val held = dragging == index
                        val chosen = selected == index
                        val lift by boardAmount(if (held || chosen) 1f else 0f, GameMotion.press())
                        val receiving = (over == index) || (selected != null && selected != index)
                        Column(Modifier.width(column).fillMaxHeight().zIndex(if (held) 2f else 0f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.height(controls), contentAlignment = Alignment.Center) {
                                GameIconButton(GameIcon.DROP, moveDescription(board, FillJug(index)), { onMove(FillJug(index)) },
                                    Modifier.testTag("jug-fill-$index"), enabled = enabled, size = button, label = if (compact) null else stringResource(R.string.play_fill))
                            }
                            Box(Modifier.weight(1f).fillMaxWidth().testTag("jug-$index")
                                .semantics(mergeDescendants = true) {
                                    contentDescription = description; this.selected = chosen; customActions = actions; role = Role.Button
                                    onClick { if (enabled) { tapJug(index); true } else false }
                                }
                                .pointerInput(board, enabled, columnPx) {
                                    if (!enabled) return@pointerInput
                                    boardDrag(preview = { distance ->
                                        if (distance == null) { dragging = null; dragOffset = Offset.Zero; over = null }
                                        else {
                                            if (dragging == null) { selected = null; latestPickup() }
                                            dragging = index
                                            dragOffset = distance
                                            over = (index + (distance.x / columnPx).roundToInt()).takeIf { it in board.capacities.indices && it != index }
                                        }
                                    }, drop = {
                                        val target = over
                                        if (target != null) latestMove(PourJug(index, target))
                                    }, tap = { tapJug(index) })
                                }
                                .graphicsLayer {
                                    val pull = if (held) dragOffset else Offset.Zero
                                    translationX = pull.x
                                    translationY = pull.y.coerceIn(-60.dp.toPx(), 20.dp.toPx()) - 10.dp.toPx() * lift
                                    // A carried jug leans toward the one it is about to fill.
                                    rotationZ = if (held) (pull.x / columnPx * 22f).coerceIn(-28f, 28f) else 0f
                                }) {
                                Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
                                    val w = size.width * .70f
                                    val h = size.height * (.40f + .58f * capacity / largest)
                                    val left = (size.width - w) / 2
                                    val top = size.height - h - 4.dp.toPx()
                                    val wall = 3.5.dp.toPx()
                                    val radius = CornerRadius(w * .20f)
                                    // The shadow lies on the table under the base; glass lets everything else through.
                                    drawOval(Color.Black.copy(alpha = .10f + .05f * lift), Offset(left - w * .04f, top + h - 5.dp.toPx()), Size(w * 1.08f, 12.dp.toPx() + 6.dp.toPx() * lift))
                                    val body = Path().apply { addRoundRect(RoundRect(Rect(left, top, left + w, top + h), CornerRadius(w * .10f), CornerRadius(w * .10f), radius, radius)) }
                                    drawPath(body, Brush.horizontalGradient(listOf(colors.glass, lerp(colors.glass, colors.water, .10f), colors.glass), left, left + w))
                                    clipPath(body) {
                                        val surface = top + h * (1f - levels[index].value)
                                        drawRect(Brush.verticalGradient(listOf(colors.water, colors.waterDeep), surface, top + h), Offset(left, surface), Size(w, top + h - surface))
                                        if (levels[index].value > .01f) drawRect(Color.White.copy(alpha = .45f), Offset(left, surface), Size(w, 3.dp.toPx()))
                                        drawRect(Color.White.copy(alpha = .22f), Offset(left + w * .12f, top), Size(w * .10f, h))
                                    }
                                    // Unit marks; long jugs are marked in fives.
                                    val every = if (capacity > 12) 5 else 1
                                    for (unit in every until capacity step every) {
                                        val y = top + h * (1f - unit.toFloat() / capacity)
                                        drawLine(colors.ink.copy(alpha = .40f), Offset(left + w - wall - w * .20f, y), Offset(left + w - wall * 1.5f, y), 2.dp.toPx(), StrokeCap.Round)
                                    }
                                    val outline = when { reached -> colors.gold; chosen || receiving -> colors.target; else -> colors.ink.copy(alpha = .55f) }
                                    drawPath(body, outline, style = Stroke(if (reached || chosen) wall * 1.5f else wall))
                                    if (isTarget) {
                                        val y = top + h * (1f - board.target.toFloat() / capacity)
                                        val mark = if (reached) colors.gold else colors.target
                                        drawLine(mark, Offset(left - 6.dp.toPx(), y), Offset(left + w + 2.dp.toPx(), y), 2.5.dp.toPx(), StrokeCap.Round,
                                            PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx())))
                                        drawStar(Offset(left - 10.dp.toPx(), y), 9.dp.toPx() * (1f + .10f * breath), reached, colors)
                                    }
                                    if (receiving && !held) {
                                        val bob = 4.dp.toPx() * breath
                                        drawChevronDown(Offset(size.width / 2, top - 14.dp.toPx() + bob), 9.dp.toPx(), colors.target)
                                    }
                                }
                            }
                            Box(Modifier.height(labelHeight), contentAlignment = Alignment.Center) {
                                Text(buildAnnotatedString {
                                    withStyle(SpanStyle(fontWeight = FontWeight.Black, fontSize = if (compact) 16.sp else 22.sp, color = if (reached) colors.goldDeep else colors.ink)) { append(formats.integer(amount)) }
                                    withStyle(SpanStyle(color = colors.muted)) { append(" / " + formats.integer(capacity)) }
                                }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clearAndSetSemantics {})
                            }
                            Box(Modifier.height(controls), contentAlignment = Alignment.Center) {
                                GameIconButton(GameIcon.DRAIN, moveDescription(board, EmptyJug(index)), { onMove(EmptyJug(index)) },
                                    Modifier.testTag("jug-empty-$index"), enabled = enabled, size = button, label = if (compact) null else stringResource(R.string.play_empty))
                            }
                        }
                    }
                }
                if (coach != null) Canvas(Modifier.matchParentSize().zIndex(3f).clearAndSetSemantics {}) {
                    val jugMiddle = controls.toPx() + (size.height - controls.toPx() * 2 - labelHeight.toPx()) * .62f
                    when (coach) {
                        is FillJug -> drawCoachTap(Offset((coach.jug + .5f) * columnPx, controls.toPx() * .42f), colors, phase)
                        is EmptyJug -> drawCoachTap(Offset((coach.jug + .5f) * columnPx, size.height - controls.toPx() * .58f), colors, phase)
                        is PourJug -> drawCoachDrag(Offset((coach.from + .5f) * columnPx, jugMiddle), Offset((coach.to + .5f) * columnPx, jugMiddle), colors, phase)
                        else -> Unit
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawChevronDown(center: Offset, size: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x - size, center.y - size * .5f)
        lineTo(center.x, center.y + size * .5f)
        lineTo(center.x + size, center.y - size * .5f)
    }
    drawPath(path, color, style = Stroke(size * .45f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}
