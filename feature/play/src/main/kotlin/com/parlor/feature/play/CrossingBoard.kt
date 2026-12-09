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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.parlor.core.design.*
import com.parlor.core.model.*
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sin

private class CrossingMemory(var board: CrossingBoard)

/**
 * Everyone starts on the near bank and must reach the far one. Tap travellers to seat them,
 * then tap the boat to send it across.
 */
@Composable
internal fun CrossingBoardView(board: CrossingBoard, enabled: Boolean, onMove: (Move) -> Unit, onIllegal: () -> Unit,
                               onPickup: () -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    val formats = rememberDisplayFormats()
    val reduced = LocalReducedMotion.current
    var aboard by remember(board, enabled) { mutableStateOf(listOf<String>()) }
    val memory = remember { CrossingMemory(board) }
    // The party that has just crossed rides the boat before stepping ashore.
    val riders = remember(board) {
        val before = memory.board
        memory.board = board
        if (before.boatRight != board.boatRight) board.actors.map { it.id }.filter { (it in before.right) != (it in board.right) }.sorted() else emptyList()
    }
    var riding by remember(board) { mutableStateOf(riders.isNotEmpty() && !reduced) }
    LaunchedEffect(board) { if (riding) { delay(430); riding = false } }
    val bridge = board.scenario == CrossingScenario.BRIDGE
    val pilot = board.scenario == CrossingScenario.FOOD_FERRY || bridge
    val seats = board.capacity + if (pilot) 1 else 0
    val canInteract = enabled && !riding
    val phase by coachPhase(coach != null, ambient = true)
    val breath by breathing()
    val ready = aboard.isNotEmpty() || board.scenario == CrossingScenario.FOOD_FERRY
    fun toggle(id: String) {
        val here = (id in board.right) == board.boatRight
        when {
            !here -> onIllegal()
            id in aboard -> aboard = aboard - id
            aboard.size >= board.capacity -> onIllegal()
            else -> { aboard = (aboard + id).sorted(); onPickup() }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, 520.dp)
        val height = minOf(maxHeight, 500.dp)
        val count = board.actors.size
        // Two banks and a river with room for the boat must fit the height as well as the width.
        val tight = height < 330.dp
        val bankPad = if (tight) 10.dp else 34.dp
        val dock = if (tight) 14.dp else 10.dp
        val hull = if (tight) 12.dp else 22.dp
        val token = minOf(60.dp, (width - 12.dp) / maxOf(count, seats + 1) - 6.dp, (height - bankPad * 2 - hull - dock * 2 - 8.dp) / 3).coerceAtLeast(14.dp)
        val bank = token + bankPad
        val spacing = token + 8.dp
        val boatWidth = spacing * seats + 16.dp
        val boatHeight = token + hull
        val boatY = if (board.boatRight) bank + dock + boatHeight / 2 else height - bank - dock - boatHeight / 2
        val boat = boardPoint(Offset(width.value / 2, boatY.value))
        fun seat(index: Int): Offset = Offset(width.value / 2 + (index - (seats - 1) / 2f) * spacing.value, boatY.value - 3f)
        val pilotSeat = if (pilot) 1 else 0
        val targets = board.actors.mapIndexed { index, actor ->
            val ride = if (riding) riders.indexOf(actor.id) else -1
            val seated = aboard.indexOf(actor.id)
            actor.id to when {
                ride >= 0 -> seat(ride + pilotSeat)
                seated >= 0 -> seat(seated + pilotSeat)
                else -> Offset(width.value * (index + .5f) / count, if (actor.id in board.right) bank.value / 2 else height.value - bank.value / 2)
            }
        }.toMap()
        val positions = targets.mapValues { (id, point) -> key(id) { boardPoint(point) } }
        val density = LocalDensity.current
        val grass = if (colors.dark) Color(0xFF4F6B48) else Color(0xFFB4D490)
        BoardCoordinates {
            Box(Modifier.size(width, height).singlePointerBoard()) {
                Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
                    val corner = 26.dp.toPx()
                    softShadow(Offset.Zero, size, corner, 10.dp.toPx())
                    val scene = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(corner))) }
                    clipPath(scene) {
                        val shore = bank.toPx()
                        drawRect(Brush.verticalGradient(listOf(colors.waterDeep, colors.water, colors.waterDeep), shore, size.height - shore),
                            Offset(0f, shore), Size(size.width, size.height - shore * 2))
                        // Slow ripples keep the water alive without stealing attention.
                        for (row in 1..5) {
                            val y = shore + (size.height - shore * 2) * row / 6f
                            val wave = Path().apply {
                                moveTo(0f, y)
                                var x = 0f
                                while (x <= size.width) { lineTo(x, y + 3.dp.toPx() * sin(x / 22.dp.toPx() + phase * 6.283f + row)); x += 6.dp.toPx() }
                            }
                            drawPath(wave, Color.White.copy(alpha = .16f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
                        }
                        if (bridge) {
                            val plank = (boatWidth + 20.dp).toPx()
                            val left = (size.width - plank) / 2
                            drawRect(colors.rimDark, Offset(left, shore - 4.dp.toPx()), Size(plank, size.height - shore * 2 + 8.dp.toPx()))
                            drawRect(colors.rim, Offset(left + 4.dp.toPx(), shore - 4.dp.toPx()), Size(plank - 8.dp.toPx(), size.height - shore * 2 + 8.dp.toPx()))
                            var y = shore + 6.dp.toPx()
                            while (y < size.height - shore) { drawLine(colors.rimDark.copy(alpha = .5f), Offset(left + 4.dp.toPx(), y), Offset(left + plank - 4.dp.toPx(), y), 1.5.dp.toPx()); y += 14.dp.toPx() }
                        }
                        drawRect(grass, Offset.Zero, Size(size.width, shore))
                        drawRect(grass.darken(.06f), Offset(0f, size.height - shore), Size(size.width, shore))
                        val sand = if (colors.dark) Color(0xFF8C7A5C) else Color(0xFFE9D9B0)
                        drawRect(sand, Offset(0f, shore - 5.dp.toPx()), Size(size.width, 5.dp.toPx()))
                        drawRect(sand, Offset(0f, size.height - shore), Size(size.width, 5.dp.toPx()))
                    }
                    // The far bank is home.
                    drawStar(Offset(18.dp.toPx(), 18.dp.toPx()), 10.dp.toPx() * (1f + .08f * breath), true, colors)
                }
                val goLabel = stringResource(if (board.boatRight) R.string.play_cross_left else R.string.play_cross_right)
                Box(Modifier.offset { with(density) { IntOffset((boat.value.x.dp - boatWidth / 2).roundToPx(), (boat.value.y.dp - boatHeight / 2 - 24.dp).roundToPx()) } }
                    .size(boatWidth, boatHeight + 48.dp).zIndex(1f).testTag("cross-confirm")
                    .semantics { contentDescription = goLabel }
                    .clickable(remember { MutableInteractionSource() }, null, canInteract, role = Role.Button) { onMove(CrossRiver(aboard)) }
                    .drawBehind {
                        val top = 24.dp.toPx()
                        val hull = Size(size.width, boatHeight.toPx())
                        if (bridge) drawRoundRect(colors.gold.copy(alpha = .26f + .10f * breath), Offset(0f, top), hull, CornerRadius(hull.height / 2))
                        else {
                            drawBlock(Offset(0f, top), hull, colors.rim, hull.height * .42f, 7.dp.toPx(), 9.dp.toPx())
                            val inset = 7.dp.toPx()
                            drawRoundRect(colors.rimDark.copy(alpha = .55f), Offset(inset, top + inset), Size(hull.width - inset * 2, hull.height - inset * 2 - 7.dp.toPx()),
                                CornerRadius(hull.height * .34f))
                        }
                        // The arrow ahead of the bow is the "go" button. It sits clear of the seats, so a
                        // tap meant for it never lands on a passenger, and it brightens when a party is ready.
                        val leading = if (board.boatRight) top + hull.height + 11.dp.toPx() else top - 11.dp.toPx()
                        val badge = Offset(size.width / 2, leading)
                        val radius = 18.dp.toPx() * (1f + if (ready) .08f * breath else 0f)
                        softShadowCircle(badge, radius, 4.dp.toPx())
                        drawCircle(if (ready) colors.target else lerp(colors.target, colors.chip, .6f), radius, badge)
                        val reach = 6.dp.toPx() * if (board.boatRight) 1f else -1f
                        drawPath(Path().apply {
                            moveTo(badge.x - 6.dp.toPx(), badge.y - reach * .4f)
                            lineTo(badge.x, badge.y + reach * .6f)
                            lineTo(badge.x + 6.dp.toPx(), badge.y - reach * .4f)
                        }, colors.onTarget, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }) {
                    if (pilot) Text(if (bridge) "🔦" else "🧑‍🌾", fontSize = (token.value * .52f).sp,
                        modifier = Modifier.align(Alignment.Center).offset(x = -spacing * (seats - 1) / 2f, y = (-3).dp).clearAndSetSemantics {})
                }
                for (actor in board.actors) key(actor.id) {
                    val far = actor.id in board.right
                    val chosen = actor.id in aboard
                    val position = positions.getValue(actor.id)
                    val description = stringResource(R.string.play_crossing_actor, crossingActorName(actor),
                        stringResource(if (far) R.string.play_right_bank else R.string.play_left_bank))
                    val pair = colors.pieces[((actor.pair ?: 1) * 3) % colors.pieces.size]
                    val (fill, ink) = when (actor.role) {
                        CrossingRole.MISSIONARY -> colors.pieces[2] to Color.White
                        CrossingRole.CANNIBAL -> colors.pieces[5] to Color.White
                        CrossingRole.PARTNER_A -> pair to Color.White
                        CrossingRole.PARTNER_B -> lerp(pair, Color.White, .72f) to pair.darken(.35f)
                        else -> (if (colors.dark) Color(0xFFD9CFBE) else Color(0xFFFFFBF2)) to Color(0xFF2E261D)
                    }
                    Box(Modifier.offset { with(density) { IntOffset((position.value.x.dp - token / 2).roundToPx(), (position.value.y.dp - token / 2).roundToPx()) } }
                        .size(token).zIndex(if (chosen || riding) 3f else 2f).testTag("actor-${actor.id}")
                        .semantics(mergeDescendants = true) { contentDescription = description; selected = chosen }
                        .clickable(remember { MutableInteractionSource() }, null, canInteract, role = Role.Checkbox) { toggle(actor.id) }
                        .drawBehind {
                            val radius = size.width / 2 - 2.dp.toPx()
                            drawToken(Offset(size.width / 2, size.height / 2 - 2.dp.toPx()), radius, fill, 5.dp.toPx(), if (chosen) 8.dp.toPx() else 5.dp.toPx())
                            if (actor.role == CrossingRole.PARTNER_B) drawCircle(pair, radius - 3.dp.toPx(), Offset(size.width / 2, size.height / 2 - 2.dp.toPx()), style = Stroke(3.dp.toPx()))
                        }, contentAlignment = Alignment.Center) {
                        ActorFace(actor, token, ink, formats)
                    }
                }
                (coach as? CrossRiver)?.let { move ->
                    Canvas(Modifier.matchParentSize().zIndex(4f).clearAndSetSemantics {}) {
                        val waiting = move.passengers.firstOrNull { it !in aboard }
                        // Once everyone is seated the fingertip points at the arrow, not at a passenger.
                        val bow = boatHeight.value / 2 + 11f
                        val point = if (waiting != null) targets.getValue(waiting)
                            else Offset(boat.value.x, boat.value.y + if (board.boatRight) bow else -bow)
                        if (!riding) drawCoachTap(Offset(point.x.dp.toPx(), point.y.dp.toPx()), colors, phase)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActorFace(actor: CrossingActor, token: Dp, ink: Color, formats: DisplayFormats) {
    val emoji = when (actor.role) {
        CrossingRole.WOLF -> "🐺"
        CrossingRole.GOAT -> "🐐"
        CrossingRole.CABBAGE -> "🥬"
        CrossingRole.MISSIONARY -> "😇"
        CrossingRole.CANNIBAL -> "👹"
        else -> null
    }
    val modifier = Modifier.offset(y = (-3).dp).clearAndSetSemantics {}
    when {
        emoji != null -> Text(emoji, fontSize = (token.value * .50f).sp, modifier = modifier)
        actor.role == CrossingRole.WALKER -> Text(formats.integer(actor.minutes), color = ink,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black, fontSize = (token.value * .40f).sp), modifier = modifier)
        else -> Text(if (actor.role == CrossingRole.PARTNER_A) "A" else "B", color = ink,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black, fontSize = (token.value * .42f).sp), modifier = modifier)
    }
}

@Composable
internal fun crossingActorName(actor: CrossingActor): String = when (actor.role) {
    CrossingRole.WOLF -> stringResource(R.string.play_wolf)
    CrossingRole.GOAT -> stringResource(R.string.play_goat)
    CrossingRole.CABBAGE -> stringResource(R.string.play_cabbage)
    CrossingRole.MISSIONARY -> stringResource(R.string.play_missionary, actor.id)
    CrossingRole.CANNIBAL -> stringResource(R.string.play_cannibal, actor.id)
    CrossingRole.PARTNER_A, CrossingRole.PARTNER_B -> stringResource(R.string.play_partner, actor.id)
    CrossingRole.WALKER -> stringResource(R.string.play_walker, actor.id, actor.minutes)
}
