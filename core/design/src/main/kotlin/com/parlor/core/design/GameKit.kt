package com.parlor.core.design

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.core.model.RoomTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The tabletop look shared by every board and menu: painted wooden pieces in a tray, with
 * thickness, a soft shadow and a little give when pressed. Colours follow the chosen room.
 */
@Immutable
data class GameColors(
    val dark: Boolean,
    val rim: Color, val rimLight: Color, val rimDark: Color,
    val bed: Color, val bedMark: Color,
    val pieces: List<Color>,
    val target: Color, val onTarget: Color,
    val ink: Color, val muted: Color,
    val gold: Color, val goldDeep: Color,
    val good: Color, val bad: Color,
    val water: Color, val waterDeep: Color, val glass: Color,
    val lampOn: Color, val lampOff: Color,
    val chip: Color, val stone: Color,
    val boardLight: Color, val boardDark: Color,
)

fun Color.darken(amount: Float): Color = lerp(this, Color.Black, amount).copy(alpha = alpha)
fun Color.lighten(amount: Float): Color = lerp(this, Color.White, amount).copy(alpha = alpha)

private fun rgb(value: Long) = Color(0xFF000000 or value)

fun gameColors(skin: BoardSkin): GameColors {
    val dark = skin.dark
    val enamel = listOf(0x4FA6A1L, 0xE5B24AL, 0x6C9FD6L, 0x9C86C8L, 0x8FB466L, 0xEE9C74L, 0x7E90A8L, 0xD8B487L, 0xDB8CA0L, 0x5FB3C7L)
        .map { rgb(it) }.map { if (dark) it.darken(.22f) else it }
    // A touch of the room's own tile colour keeps each palette at home on its wall.
    val pieces = enamel.map { lerp(it, skin.tile, .10f) }
    val wood = lerp(rgb(if (dark) 0x6B4E36 else 0xB98A5C), skin.woodAlternate, .22f)
    return GameColors(
        dark = dark,
        rim = wood, rimLight = wood.lighten(if (dark) .10f else .20f), rimDark = wood.darken(.34f),
        bed = if (dark) lerp(skin.empty, Color.Black, .28f) else lerp(skin.base, rgb(0x6B5742), .16f),
        bedMark = if (dark) Color.White.copy(alpha = .05f) else Color.Black.copy(alpha = .05f),
        pieces = pieces,
        target = rgb(if (dark) 0xE0664B else 0xD34A30), onTarget = Color.White,
        ink = skin.ink, muted = skin.ink.copy(alpha = .62f),
        gold = rgb(if (dark) 0xE9B949 else 0xF2B632), goldDeep = rgb(if (dark) 0xA9781F else 0xC98A12),
        good = rgb(if (dark) 0x7CC08A else 0x4E9F62), bad = rgb(if (dark) 0xF08A78 else 0xC8402E),
        water = rgb(if (dark) 0x4D9CC4 else 0x5BB5E0), waterDeep = rgb(if (dark) 0x2F6F94 else 0x3A8FC0),
        glass = if (dark) Color.White.copy(alpha = .10f) else Color.White.copy(alpha = .55f),
        lampOn = rgb(if (dark) 0xFFD15C else 0xFFC93C), lampOff = if (dark) rgb(0x4A4640) else rgb(0x8C8378),
        chip = if (dark) lerp(skin.base, Color.White, .08f) else lerp(skin.empty, Color.White, .55f),
        stone = if (dark) rgb(0x5B564F) else rgb(0x9A8F82),
        boardLight = if (dark) rgb(0x8A7A66) else rgb(0xF1DFC2), boardDark = if (dark) rgb(0x5E4F40) else rgb(0xC9A57C),
    )
}

val LocalGameColors = staticCompositionLocalOf { gameColors(roomColors(RoomTheme.LINEN, false).board) }

/** Springs tuned for pieces: quick to arrive, with only a hint of overshoot. */
object GameMotion {
    fun <T> settle() = spring<T>(dampingRatio = .82f, stiffness = 520f)
    fun <T> pop() = spring<T>(dampingRatio = .52f, stiffness = 420f)
    fun <T> press() = spring<T>(dampingRatio = .7f, stiffness = Spring.StiffnessHigh)
}

// ---- drawing -------------------------------------------------------------------------------

/**
 * A layered, blur-free shadow. It works on every API level and inside a single Canvas.
 * Many faint layers a hair apart read as one soft edge rather than as rings.
 */
fun DrawScope.softShadow(topLeft: Offset, size: Size, radius: Float, elevation: Float, strength: Float = 1f) {
    if (elevation <= 0f || strength <= 0f) return
    val layers = 7
    for (layer in 0 until layers) {
        val spread = layer / (layers - 1f)
        val grow = elevation * (.04f + .52f * spread)
        drawRoundRect(Color.Black.copy(alpha = .036f * strength),
            topLeft + Offset(-grow, elevation * (.20f + .46f * spread) - grow),
            Size(size.width + grow * 2, size.height + grow * 2), CornerRadius(radius + grow))
    }
}

fun DrawScope.softShadowCircle(center: Offset, radius: Float, elevation: Float, strength: Float = 1f) =
    softShadow(center - Offset(radius, radius), Size(radius * 2, radius * 2), radius, elevation, strength)

/** The top face of a block drawn with [drawBlock]; place glyphs and labels inside it. */
fun blockFace(topLeft: Offset, size: Size, depth: Float, pressed: Float = 0f): Rect {
    val top = topLeft.y + depth * pressed
    return Rect(topLeft.x, top, topLeft.x + size.width, top + size.height - depth)
}

/**
 * A painted block with visible thickness. The whole piece, side included, stays inside
 * [size]; [pressed] sinks the face toward the table.
 */
fun DrawScope.drawBlock(topLeft: Offset, size: Size, color: Color, radius: Float, depth: Float,
                        elevation: Float = depth, pressed: Float = 0f, gloss: Float = 1f, alpha: Float = 1f) {
    if (size.width <= 0f || size.height <= depth) return
    val corner = CornerRadius(min(radius, min(size.width, size.height - depth) / 2))
    softShadow(topLeft, size, corner.x, elevation * (1f - pressed * .7f), alpha)
    drawRoundRect(color.darken(.32f), topLeft + Offset(0f, depth), Size(size.width, size.height - depth), corner, alpha = alpha)
    val face = blockFace(topLeft, size, depth, pressed)
    drawRoundRect(Brush.verticalGradient(listOf(color.lighten(.16f), color, color.darken(.07f)), face.top, face.bottom),
        face.topLeft, face.size, corner, alpha = alpha)
    // Thin on a full-size piece, and thinner still on the miniatures in menu artwork.
    val inset = min(1.2.dp.toPx(), min(face.width, face.height) * .05f)
    if (gloss > 0f && face.width > inset * 4 && face.height > inset * 4) {
        drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .50f * gloss), Color.Transparent),
            face.top, face.top + min(face.height * .55f, corner.x * 2.4f + inset * 6)),
            face.topLeft + Offset(inset, inset), Size(face.width - inset * 2, face.height - inset * 2),
            CornerRadius((corner.x - inset).coerceAtLeast(0f)), alpha = alpha, style = Stroke(inset * 1.3f))
    }
}

/** A round piece with the same thickness language as [drawBlock]. */
fun DrawScope.drawToken(center: Offset, radius: Float, color: Color, depth: Float, elevation: Float = depth,
                        pressed: Float = 0f, alpha: Float = 1f) =
    drawBlock(center - Offset(radius, radius), Size(radius * 2, radius * 2 + depth), color, radius, depth, elevation, pressed, 1f, alpha)

/** A glossy ball: pegs, lamps and markers. */
fun DrawScope.drawOrb(center: Offset, radius: Float, color: Color, elevation: Float = radius * .35f, alpha: Float = 1f) {
    softShadowCircle(center + Offset(0f, radius * .12f), radius * .94f, elevation, alpha)
    drawCircle(Brush.radialGradient(listOf(color.lighten(.34f), color, color.darken(.30f)),
        center + Offset(-radius * .30f, -radius * .36f), radius * 1.55f), radius, center, alpha = alpha)
    drawCircle(Color.White.copy(alpha = .55f * alpha), radius * .20f, center + Offset(-radius * .34f, -radius * .40f))
}

/** A recess cut into the tray. */
fun DrawScope.drawWell(topLeft: Offset, size: Size, radius: Float, color: Color) {
    val corner = CornerRadius(min(radius, min(size.width, size.height) / 2))
    drawRoundRect(color, topLeft, size, corner)
    drawRoundRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .22f), Color.Transparent),
        topLeft.y, topLeft.y + min(size.height * .6f, 10.dp.toPx())), topLeft, size, corner)
    drawRoundRect(Color.White.copy(alpha = .16f), topLeft + Offset(0f, 1.dp.toPx()), size, corner, style = Stroke(1.dp.toPx()))
}

/** Where a piece may leave the tray. Measured in pixels along the bed's edge. */
@Immutable
data class TrayExit(val bottom: Boolean, val start: Float, val length: Float)

fun DrawScope.drawTray(colors: GameColors, rim: Float, corner: Float, lip: Float, exit: TrayExit? = null) {
    val body = Size(size.width, size.height - lip)
    softShadow(Offset.Zero, size, corner, rim * 1.1f)
    drawRoundRect(colors.rimDark, Offset(0f, lip), body, CornerRadius(corner))
    drawRoundRect(Brush.verticalGradient(listOf(colors.rimLight, colors.rim), 0f, body.height), Offset.Zero, body, CornerRadius(corner))
    drawRoundRect(Color.White.copy(alpha = .28f), Offset(1.dp.toPx(), 1.dp.toPx()),
        Size(body.width - 2.dp.toPx(), body.height - 2.dp.toPx()), CornerRadius(corner - 1.dp.toPx()), style = Stroke(1.dp.toPx()))
    val bedOrigin = Offset(rim, rim)
    val bed = Size(body.width - rim * 2, body.height - rim * 2)
    val inner = (corner - rim * .55f).coerceAtLeast(4.dp.toPx())
    drawWell(bedOrigin, bed, inner, colors.bed)
    if (exit != null) {
        // The opening continues the bed through the rim, so the way out reads at a glance.
        val overlap = 2.dp.toPx()
        if (exit.bottom) {
            drawRect(colors.bed, Offset(rim + exit.start, rim + bed.height - overlap), Size(exit.length, rim + lip + overlap))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .16f)),
                rim + bed.height, rim + bed.height + rim + lip), Offset(rim + exit.start, rim + bed.height), Size(exit.length, rim + lip))
        } else {
            drawRect(colors.bed, Offset(rim + bed.width - overlap, rim + exit.start), Size(rim + overlap, exit.length))
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .16f)),
                rim + bed.width, rim + bed.width + rim), Offset(rim + bed.width, rim + exit.start), Size(rim, exit.length))
        }
    }
}

/** Three chevrons pointing along +x; rotate the canvas for other directions. */
fun DrawScope.drawChevrons(center: Offset, height: Float, color: Color, phase: Float = 0f) {
    val gap = height * .62f
    for (index in 0..2) {
        val x = center.x + (index - 1) * gap
        val glow = (.35f + .65f * (1f - ((phase * 3f - index + 3f) % 3f) / 3f)).coerceIn(0f, 1f)
        val path = Path().apply {
            moveTo(x - height * .22f, center.y - height * .5f)
            lineTo(x + height * .22f, center.y)
            lineTo(x - height * .22f, center.y + height * .5f)
        }
        drawPath(path, color.copy(alpha = color.alpha * glow), style = Stroke(height * .22f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

fun starPath(center: Offset, radius: Float, inner: Float = .48f): Path = Path().apply {
    for (point in 0 until 10) {
        val r = if (point % 2 == 0) radius else radius * inner
        val angle = -PI / 2 + point * PI / 5
        val x = center.x + (r * cos(angle)).toFloat()
        val y = center.y + (r * sin(angle)).toFloat()
        if (point == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

fun DrawScope.drawStar(center: Offset, radius: Float, filled: Boolean, colors: GameColors, alpha: Float = 1f) {
    val path = starPath(center, radius * .88f)
    val round = Stroke(radius * .24f, join = StrokeJoin.Round)
    if (filled) {
        translate(0f, radius * .12f) {
            drawPath(path, colors.goldDeep, alpha = alpha, style = round)
            drawPath(path, colors.goldDeep, alpha = alpha, style = Fill)
        }
        drawPath(path, colors.gold, alpha = alpha, style = round)
        drawPath(path, colors.gold, alpha = alpha, style = Fill)
        drawPath(starPath(center + Offset(-radius * .12f, -radius * .14f), radius * .34f), Color.White.copy(alpha = .45f * alpha))
    } else {
        val empty = colors.ink.copy(alpha = .16f * alpha)
        drawPath(path, empty, style = round)
        drawPath(path, empty, style = Fill)
    }
}

@Composable
fun StarRow(stars: Int, modifier: Modifier = Modifier, total: Int = 3, size: Dp = 16.dp, description: String? = null) {
    val colors = LocalGameColors.current
    Canvas(modifier.size(size * total, size).then(
        if (description == null) Modifier.clearAndSetSemantics {} else Modifier.clearAndSetSemantics { contentDescription = description })) {
        val unit = this.size.height
        for (index in 0 until total) drawStar(Offset(unit * (index + .5f), unit / 2), unit * .46f, index < stars, colors)
    }
}

// ---- icons ---------------------------------------------------------------------------------

enum class GameIcon {
    BACK, NEXT, UNDO, REDO, RESTART, PAUSE, PLAY, SOLVE, SETTINGS, STATS, GRID, PHOTO, HELP, EYE,
    CALENDAR, DRAIN, DROP, PREVIOUS_STEP, NEXT_STEP, PALETTE,
}

/** Icons are drawn, not shipped: no extra dependency, and they follow the theme's ink. */
fun DrawScope.drawGameIcon(icon: GameIcon, color: Color, topLeft: Offset? = null, side: Float = min(size.width, size.height)) {
    val unit = side / 24f
    val origin = topLeft ?: Offset((size.width - side) / 2, (size.height - side) / 2)
    translate(origin.x, origin.y) {
        scale(unit, Offset.Zero) {
            val line = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun poly(vararg points: Float, close: Boolean = false) = Path().apply {
                moveTo(points[0], points[1])
                for (index in 2 until points.size step 2) lineTo(points[index], points[index + 1])
                if (close) close()
            }
            fun stroke(path: Path) = drawPath(path, color, style = line)
            fun fill(path: Path) { drawPath(path, color); drawPath(path, color, style = Stroke(1.6f, join = StrokeJoin.Round)) }
            when (icon) {
                GameIcon.BACK -> stroke(poly(14.5f, 5f, 7.5f, 12f, 14.5f, 19f))
                GameIcon.NEXT -> stroke(poly(9.5f, 5f, 16.5f, 12f, 9.5f, 19f))
                GameIcon.UNDO, GameIcon.REDO -> scale(if (icon == GameIcon.REDO) -1f else 1f, 1f, Offset(12f, 12f)) {
                    stroke(Path().apply {
                        moveTo(5f, 9.5f); lineTo(14f, 9.5f)
                        arcTo(Rect(9.5f, 9.5f, 18.5f, 18.5f), -90f, 180f, false)
                        lineTo(9f, 18.5f)
                    })
                    stroke(poly(9f, 5.5f, 5f, 9.5f, 9f, 13.5f))
                }
                GameIcon.RESTART -> {
                    stroke(Path().apply { arcTo(Rect(5f, 5f, 19f, 19f), -50f, 300f, true) })
                    stroke(poly(16.8f, 2.6f, 16.6f, 6.8f, 12.4f, 6.4f))
                }
                GameIcon.PAUSE -> {
                    drawRoundRect(color, Offset(6.5f, 5f), Size(4f, 14f), CornerRadius(1.6f))
                    drawRoundRect(color, Offset(13.5f, 5f), Size(4f, 14f), CornerRadius(1.6f))
                }
                GameIcon.PLAY -> fill(poly(8.5f, 5.5f, 18.5f, 12f, 8.5f, 18.5f, close = true))
                GameIcon.PREVIOUS_STEP, GameIcon.NEXT_STEP -> scale(if (icon == GameIcon.PREVIOUS_STEP) -1f else 1f, 1f, Offset(12f, 12f)) {
                    fill(poly(6.5f, 6f, 15f, 12f, 6.5f, 18f, close = true))
                    drawRoundRect(color, Offset(16f, 6f), Size(2.6f, 12f), CornerRadius(1.2f))
                }
                GameIcon.SOLVE -> {
                    stroke(Path().apply {
                        moveTo(9.5f, 16f)
                        cubicTo(9.5f, 14f, 6.5f, 13f, 6.5f, 9.5f)
                        arcTo(Rect(6.5f, 4f, 17.5f, 15f), 180f, 180f, false)
                        cubicTo(17.5f, 13f, 14.5f, 14f, 14.5f, 16f)
                        close()
                    })
                    stroke(poly(10f, 19f, 14f, 19f))
                    stroke(poly(11f, 21.5f, 13f, 21.5f))
                }
                GameIcon.SETTINGS -> {
                    drawCircle(color, 6.2f, Offset(12f, 12f), style = Stroke(2.4f))
                    drawCircle(color, 2.1f, Offset(12f, 12f))
                    for (tooth in 0 until 8) {
                        val angle = tooth * PI / 4
                        drawLine(color, Offset(12f + (7.6f * cos(angle)).toFloat(), 12f + (7.6f * sin(angle)).toFloat()),
                            Offset(12f + (9.8f * cos(angle)).toFloat(), 12f + (9.8f * sin(angle)).toFloat()), 3f, StrokeCap.Round)
                    }
                }
                GameIcon.STATS -> {
                    drawRoundRect(color, Offset(4.5f, 12f), Size(4f, 8f), CornerRadius(1.4f))
                    drawRoundRect(color, Offset(10f, 4.5f), Size(4f, 15.5f), CornerRadius(1.4f))
                    drawRoundRect(color, Offset(15.5f, 9f), Size(4f, 11f), CornerRadius(1.4f))
                }
                GameIcon.GRID -> for (row in 0..1) for (column in 0..1)
                    drawRoundRect(color, Offset(4.5f + column * 8.5f, 4.5f + row * 8.5f), Size(6.5f, 6.5f), CornerRadius(1.8f))
                GameIcon.PHOTO -> {
                    drawRoundRect(color, Offset(3.5f, 5.5f), Size(17f, 13f), CornerRadius(2.6f), style = Stroke(2.2f))
                    drawCircle(color, 1.7f, Offset(8.3f, 10f))
                    stroke(poly(5.5f, 16.5f, 10f, 12.5f, 12.5f, 15f, 15.5f, 11.5f, 18.5f, 15f))
                }
                GameIcon.HELP -> {
                    stroke(Path().apply {
                        moveTo(8.5f, 9f)
                        arcTo(Rect(8.5f, 5f, 15.5f, 12f), 180f, 235f, false)
                        lineTo(12f, 14.5f)
                    })
                    drawCircle(color, 1.5f, Offset(12f, 18.6f))
                }
                GameIcon.EYE -> {
                    stroke(Path().apply {
                        moveTo(3f, 12f); quadraticTo(12f, 2.5f, 21f, 12f); quadraticTo(12f, 21.5f, 3f, 12f); close()
                    })
                    drawCircle(color, 3f, Offset(12f, 12f))
                }
                GameIcon.CALENDAR -> {
                    drawRoundRect(color, Offset(4.5f, 6f), Size(15f, 14f), CornerRadius(2.6f), style = Stroke(2.2f))
                    stroke(poly(4.5f, 10.5f, 19.5f, 10.5f))
                    stroke(poly(8.5f, 3.5f, 8.5f, 7f)); stroke(poly(15.5f, 3.5f, 15.5f, 7f))
                    drawCircle(color, 1.5f, Offset(12f, 15.2f))
                }
                GameIcon.DRAIN -> {
                    stroke(poly(12f, 4f, 12f, 14.5f)); stroke(poly(7.5f, 10.5f, 12f, 15f, 16.5f, 10.5f))
                    stroke(poly(5.5f, 19.5f, 18.5f, 19.5f))
                }
                GameIcon.DROP -> fill(Path().apply {
                    moveTo(12f, 3.5f)
                    cubicTo(12f, 3.5f, 18.5f, 10.5f, 18.5f, 14.5f)
                    arcTo(Rect(5.5f, 8f, 18.5f, 21f), 0f, 180f, false)
                    cubicTo(5.5f, 10.5f, 12f, 3.5f, 12f, 3.5f)
                    close()
                })
                GameIcon.PALETTE -> {
                    drawCircle(color, 8f, Offset(12f, 12f), style = Stroke(2.2f))
                    drawCircle(color, 1.5f, Offset(8.5f, 10f)); drawCircle(color, 1.5f, Offset(12f, 7.8f)); drawCircle(color, 1.5f, Offset(15.5f, 10f))
                    drawCircle(color, 2.2f, Offset(14.2f, 15f))
                }
            }
        }
    }
}

@Composable
fun GameIconImage(icon: GameIcon, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    Canvas(modifier.clearAndSetSemantics {}) { drawGameIcon(icon, tint) }
}

// ---- controls ------------------------------------------------------------------------------

enum class GameButtonStyle { PRIMARY, SECONDARY, GOLD }

@Composable
private fun pressAmount(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    val amount by animateFloatAsState(if (pressed) 1f else 0f, GameMotion.press(), label = "press")
    return amount
}

/** A round, pressable control. The optional [label] sits beneath it and shares the tap target. */
@Composable
fun GameIconButton(icon: GameIcon, description: String, onClick: () -> Unit, modifier: Modifier = Modifier,
                   enabled: Boolean = true, size: Dp = 48.dp, style: GameButtonStyle = GameButtonStyle.SECONDARY,
                   label: String? = null) {
    val colors = LocalGameColors.current
    val source = remember { MutableInteractionSource() }
    val press = pressAmount(source)
    val fill = when (style) { GameButtonStyle.PRIMARY -> colors.target; GameButtonStyle.GOLD -> colors.gold; GameButtonStyle.SECONDARY -> colors.chip }
    val ink = when (style) { GameButtonStyle.PRIMARY -> colors.onTarget; GameButtonStyle.GOLD -> Color(0xFF3B2A06); GameButtonStyle.SECONDARY -> colors.ink }
    Column(modifier.alpha(if (enabled) 1f else .36f)
        .clickable(source, null, enabled, description, Role.Button, onClick)
        .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Canvas(Modifier.size(size, size + 4.dp)) {
            val depth = 4.dp.toPx()
            val radius = this.size.width / 2
            drawToken(Offset(radius, radius), radius - 1.dp.toPx(), fill, depth, if (enabled) depth else 0f, press)
            val glyph = this.size.width * .46f
            drawGameIcon(icon, ink, Offset((this.size.width - glyph) / 2, (this.size.width - glyph) / 2 + depth * press), glyph)
        }
        if (label != null) Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
            color = colors.muted, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** The main call to action: a wide pill with a lip that sinks under the thumb. */
@Composable
fun GameButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
               style: GameButtonStyle = GameButtonStyle.PRIMARY, icon: GameIcon? = null, height: Dp = 56.dp) {
    val colors = LocalGameColors.current
    val source = remember { MutableInteractionSource() }
    val press = pressAmount(source)
    val fill = when (style) { GameButtonStyle.PRIMARY -> colors.target; GameButtonStyle.GOLD -> colors.gold; GameButtonStyle.SECONDARY -> colors.chip }
    val ink = when (style) { GameButtonStyle.PRIMARY -> colors.onTarget; GameButtonStyle.GOLD -> Color(0xFF3B2A06); GameButtonStyle.SECONDARY -> colors.ink }
    val depth = 5.dp
    Box(modifier.heightIn(min = height + depth).alpha(if (enabled) 1f else .4f)
        .clickable(source, null, enabled, null, Role.Button, onClick)
        .drawBehind {
            drawBlock(Offset.Zero, size, fill, size.height / 2, depth.toPx(), if (enabled) depth.toPx() * 1.2f else 0f, press)
        }.padding(start = 22.dp, end = 22.dp, bottom = depth),
        contentAlignment = Alignment.Center) {
        Row(Modifier.graphicsLayer { translationY = depth.toPx() * press }, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon != null) GameIconImage(icon, Modifier.size(22.dp), ink)
            Text(text, color = ink, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 18.sp),
                textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

/** A raised card for menus: the same block language at a larger scale. */
fun Modifier.gameCard(colors: GameColors, radius: Dp = 22.dp, depth: Dp = 5.dp, color: Color = colors.chip, pressed: Float = 0f): Modifier =
    drawBehind { drawBlock(Offset.Zero, size, color, radius.toPx(), depth.toPx(), depth.toPx() * 1.4f, pressed, .7f) }

/** Press feedback for custom surfaces built on [gameCard]. */
@Composable
fun rememberPress(): Pair<MutableInteractionSource, Float> {
    val source = remember { MutableInteractionSource() }
    return source to pressAmount(source)
}

/** A menu screen's first row: the round back button beside the screen's title. */
@Composable
fun GameBackTitle(title: String, backLabel: String, onBack: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GameIconButton(GameIcon.BACK, backLabel, onBack, Modifier.testTag("menu-back"), enabled = enabled)
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
    }
}
