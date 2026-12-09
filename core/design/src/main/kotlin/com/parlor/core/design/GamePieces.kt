package com.parlor.core.design

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

// Chess pieces shared by the boards and by the menu artwork.

/** A checkerboard in the tray: light and dark squares with softly rounded outer corners. */
fun DrawScope.drawCheckerboard(side: Int, px: Float, colors: GameColors, tint: (Int) -> Color? = { null }) {
    val gap = px * .025f
    for (index in 0 until side * side) {
        val x = index % side
        val y = index / side
        val base = if ((x + y) % 2 == 0) colors.boardLight else colors.boardDark
        drawRoundRect(tint(index) ?: base, Offset(x * px + gap, y * px + gap), Size(px - gap * 2, px - gap * 2), CornerRadius(px * .10f))
    }
}

/** A crowned piece: the token carries the colour, the crown says what it is. */
fun DrawScope.drawQueen(center: Offset, radius: Float, color: Color, scale: Float = 1f, lifted: Float = 0f) {
    val r = radius * scale
    if (r <= 0f) return
    drawToken(center - Offset(0f, r * .12f), r, color, r * .26f, r * (.30f + lifted))
    val c = center - Offset(0f, r * .12f)
    val crown = Path().apply {
        moveTo(c.x - r * .52f, c.y + r * .34f)
        lineTo(c.x - r * .58f, c.y - r * .22f)
        lineTo(c.x - r * .27f, c.y + r * .04f)
        lineTo(c.x, c.y - r * .40f)
        lineTo(c.x + r * .27f, c.y + r * .04f)
        lineTo(c.x + r * .58f, c.y - r * .22f)
        lineTo(c.x + r * .52f, c.y + r * .34f)
        close()
    }
    val ivory = Color(0xFFFFF6E2)
    drawPath(crown, ivory)
    drawPath(crown, ivory, style = Stroke(r * .10f, join = StrokeJoin.Round))
    for (tip in listOf(Offset(-.58f, -.22f), Offset(0f, -.40f), Offset(.58f, -.22f))) drawCircle(ivory, r * .10f, c + tip * r)
}

fun DrawScope.drawKnight(center: Offset, radius: Float, color: Color, lifted: Float = 0f) {
    val c = center - Offset(0f, radius * (.12f + .5f * lifted))
    drawToken(c, radius * (1f + .10f * lifted), color, radius * .26f, radius * (.30f + 1.1f * lifted))
    val s = radius * 1.36f
    val o = c - Offset(s * .46f, s * .50f)
    fun x(v: Float) = o.x + v * s
    fun y(v: Float) = o.y + v * s
    val horse = Path().apply {
        moveTo(x(.26f), y(.88f)); lineTo(x(.78f), y(.88f)); lineTo(x(.74f), y(.70f))
        cubicTo(x(.80f), y(.52f), x(.76f), y(.30f), x(.58f), y(.16f))
        lineTo(x(.54f), y(.05f)); lineTo(x(.44f), y(.17f))
        cubicTo(x(.30f), y(.22f), x(.18f), y(.38f), x(.14f), y(.52f))
        lineTo(x(.22f), y(.62f)); lineTo(x(.38f), y(.52f))
        cubicTo(x(.44f), y(.60f), x(.40f), y(.70f), x(.30f), y(.76f))
        close()
    }
    val ivory = Color(0xFFFFF6E2)
    drawPath(horse, ivory)
    drawPath(horse, ivory, style = Stroke(radius * .08f, join = StrokeJoin.Round))
    drawCircle(color.darken(.2f), radius * .07f, Offset(x(.42f), y(.33f)))
}

