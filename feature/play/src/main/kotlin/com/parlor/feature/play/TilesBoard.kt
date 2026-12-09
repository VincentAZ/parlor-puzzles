package com.parlor.feature.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.parlor.core.design.*
import com.parlor.core.game.TilesEngine
import com.parlor.core.model.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Tap a tile beside the gap and it slides in. Dragging works too. */
@Composable
internal fun TilesBoardView(board: TilesBoard, enabled: Boolean, onMove: (Move) -> Unit, onIllegal: () -> Unit, onPickup: () -> Unit,
                            photo: ImageBitmap?, showLabels: Boolean, peek: Boolean, coach: Move?) {
    val colors = LocalGameColors.current
    val formats = rememberDisplayFormats()
    val legal = remember(board) { TilesEngine.legalMoves(board).filterIsInstance<SlideTile>().map { it.tile } }
    val targets = (1 until board.tiles.size).associateWith { tile ->
        val index = board.tiles.indexOf(tile)
        Offset((index % board.side).toFloat(), (index / board.side).toFloat())
    }
    val slide = remember(board, enabled) { SlideDrag<Int>() }
    val empty = board.tiles.indexOf(0)
    val gap = Offset((empty % board.side).toFloat(), (empty / board.side).toFloat())
    val positions = targets.mapValues { (tile, point) -> key(tile) { draggableBoardPoint(point) } }
    val picture = photo != null || board.art == TileArt.GARDEN
    val latestMove by rememberUpdatedState(onMove)
    val latestPickup by rememberUpdatedState(onPickup)
    val latestIllegal by rememberUpdatedState(onIllegal)
    val phase by coachPhase(coach != null)
    val scope = rememberCoroutineScope()
    val ivory = if (colors.dark) Color(0xFFCFC2AC) else Color(0xFFF6ECD9)
    val reveal by boardAmount(if (peek && picture) 1f else 0f)
    TrayBoard(board.side, board.side, maxCell = 128.dp) { cell ->
        val px = with(LocalDensity.current) { cell.toPx() }
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) { drawSeats(board.side, board.side, px, colors) }
        for (tile in 1 until board.tiles.size) key(tile) {
            val position = positions.getValue(tile)
            val base = targets.getValue(tile)
            val movable = tile in legal
            val index = board.tiles.indexOf(tile)
            val home = index == tile - 1
            val wobble = remember { Animatable(0f) }
            val description = stringResource(R.string.play_tiles_cell, tile, index / board.side + 1, index % board.side + 1)
            val slideLabel = stringResource(R.string.play_slide_tile, tile)
            Box(Modifier.offset { IntOffset((position.value.x * px).roundToInt(), (position.value.y * px).roundToInt()) }
                .size(cell).zIndex(if (slide.touched == tile) 2f else 1f).testTag("tile-$tile")
                .semantics {
                    contentDescription = description
                    if (movable) { role = Role.Button; onClick(slideLabel) { if (enabled) { onMove(SlideTile(tile)); true } else false } }
                }
                .pointerInput(board, enabled, px) {
                    if (!enabled) return@pointerInput
                    val stops = listOf(gap - base)
                    boardDrag(onPress = { if (movable) slide.grab(tile, base, position) },
                        preview = { distance ->
                            if (distance == null) slide.clear()
                            else if (movable) {
                                if (slide.piece == null) latestPickup()
                                slide.track(distance / px, stops)
                            }
                        },
                        drop = { if (movable && slide.landing != Offset.Zero) latestMove(SlideTile(tile)) },
                        tap = {
                            if (movable) latestMove(SlideTile(tile))
                            else {
                                latestIllegal()
                                scope.launch { wobble.snapTo(0f); wobble.animateTo(0f, keyframes { durationMillis = 240; 1f at 50; -1f at 130; .4f at 190 }) }
                            }
                        })
                }
                .graphicsLayer { translationX = wobble.value * 3.dp.toPx() }
                .drawBehind {
                    val inset = px * .035f
                    val depth = px * .09f
                    val origin = Offset(inset, inset)
                    val body = Size(size.width - inset * 2, size.height - inset * 2)
                    val radius = px * .14f
                    drawBlock(origin, body, ivory, radius, depth, px * .05f, gloss = if (picture) 0f else 1f)
                    if (picture) {
                        val face = blockFace(origin, body, depth)
                        val clip = Path().apply { addRoundRect(RoundRect(face, CornerRadius(radius))) }
                        clipPath(clip) {
                            translate(face.left - (tile - 1) % board.side * face.width, face.top - (tile - 1) / board.side * face.height) {
                                if (photo != null) drawImage(photo, dstSize = IntSize((face.width * board.side).roundToInt(), (face.height * board.side).roundToInt()))
                                else scale(1f, face.height / face.width, Offset.Zero) { garden(face.width * board.side) }
                            }
                        }
                        drawRoundRect(Color.White.copy(alpha = .35f), face.topLeft, face.size, CornerRadius(radius), style = Stroke(1.2.dp.toPx()))
                    }
                }, contentAlignment = Alignment.Center) {
                if (!picture) Text(formats.integer(tile), color = if (home) colors.good.darken(.15f) else Color(0xFF4A3B2A),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black, fontSize = (cell.value * .40f).sp),
                    modifier = Modifier.offset(y = -cell * .05f).clearAndSetSemantics {})
                else if (showLabels) Text(formats.integer(tile), color = Color(0xFF2B241C),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Black, fontSize = (cell.value * .20f).coerceAtLeast(11f).sp),
                    modifier = Modifier.align(Alignment.TopStart).padding(cell * .10f)
                        .drawBehind { drawRoundRect(Color.White.copy(alpha = .82f), Offset(-4.dp.toPx(), -1.dp.toPx()), Size(size.width + 8.dp.toPx(), size.height + 2.dp.toPx()), CornerRadius(size.height / 2)) }
                        .clearAndSetSemantics {})
            }
        }
        slide.piece?.takeIf { slide.landing != Offset.Zero }?.let { tile -> SlideLandingMarker(targets.getValue(tile) + slide.landing, 1, 1, cell) }
        if (picture && reveal > .01f) {
            // The finished picture, laid over the tray while the player holds the eye.
            val pictureDescription = stringResource(if (photo != null) R.string.play_photo_description else R.string.play_garden_description)
            Canvas(Modifier.matchParentSize().zIndex(4f).graphicsLayer { alpha = reveal }.testTag("tile-picture")
                .semantics { contentDescription = pictureDescription }) {
                val clip = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(px * .14f))) }
                clipPath(clip) {
                    if (photo != null) drawImage(photo, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) else garden(size.width)
                }
            }
        }
        (coach as? SlideTile)?.let { move ->
            Canvas(Modifier.matchParentSize().zIndex(3f).clearAndSetSemantics {}) {
                targets[move.tile]?.let { drawCoachTap((it + Offset(.5f, .5f)) * px, colors, phase) }
            }
        }
    }
}

/** Original bundled vector illustration. Tile crops preserve the same coordinates at every board size. */
private fun DrawScope.garden(w: Float) {
    drawRect(Color(0xFFEFE2C8), size = Size(w, w))
    drawRect(Color(0xFFB4CFD2), Offset(.08f * w, .05f * w), Size(.84f * w, .60f * w))
    drawCircle(Color(0xFFECCB79), .12f * w, Offset(.68f * w, .22f * w))
    drawRect(Color(0xFF587664), Offset(.08f * w, .48f * w), Size(.84f * w, .17f * w))
    for (x in listOf(.08f, .5f, .92f)) drawLine(Color(0xFF9A714E), Offset(x * w, .05f * w), Offset(x * w, .68f * w), .025f * w)
    drawLine(Color(0xFF9A714E), Offset(.07f * w, .35f * w), Offset(.93f * w, .35f * w), .025f * w)
    drawRect(Color(0xFFD4AF7F), Offset(0f, .68f * w), Size(w, .32f * w))
    for ((x, h) in listOf(.24f to .34f, .7f to .47f)) {
        drawRect(Color(0xFFAA6346), Offset((x - .10f) * w, .75f * w), Size(.20f * w, .20f * w))
        drawLine(Color(0xFF425C40), Offset(x * w, .78f * w), Offset(x * w, h * w), .02f * w)
        drawOval(Color(0xFF6F8D54), Offset((x - .18f) * w, (h + .04f) * w), Size(.18f * w, .10f * w))
        drawOval(Color(0xFF486C4A), Offset(x * w, (h + .13f) * w), Size(.18f * w, .10f * w))
    }
}
