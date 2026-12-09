package com.parlor.feature.library

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.parlor.core.design.*
import com.parlor.core.model.Puzzle

/**
 * A miniature of each puzzle, drawn with the same pieces the player will handle, so the
 * shelf shows what is in the box. Decorative: the card around it carries the semantics.
 */
@Composable
internal fun PuzzleObject(puzzle: Puzzle, modifier: Modifier) {
    val colors = LocalGameColors.current
    Canvas(modifier.clearAndSetSemantics {}) {
        val unit = minOf(size.width / 160f, size.height / 112f)
        translate((size.width - 160f * unit) / 2, (size.height - 112f * unit) / 2) {
            scale(unit, Offset.Zero) { miniature(puzzle, colors) }
        }
    }
}

private fun DrawScope.tray(c: GameColors, x: Float, y: Float, w: Float, h: Float): Offset {
    softShadow(Offset(x, y), Size(w, h + 3f), 10f, 6f)
    drawRoundRect(c.rimDark, Offset(x, y + 3f), Size(w, h), CornerRadius(10f))
    drawRoundRect(Brush.verticalGradient(listOf(c.rimLight, c.rim), y, y + h), Offset(x, y), Size(w, h), CornerRadius(10f))
    drawRoundRect(c.bed, Offset(x + 5f, y + 5f), Size(w - 10f, h - 10f), CornerRadius(6f))
    return Offset(x + 5f, y + 5f)
}

private fun DrawScope.piece(x: Float, y: Float, w: Float, h: Float, color: Color, radius: Float = 3.4f) =
    drawBlock(Offset(x + .8f, y + .8f), Size(w - 1.6f, h - 1.6f), color, radius, 2.6f, 1.8f, gloss = .8f)

private fun DrawScope.miniature(puzzle: Puzzle, c: GameColors) {
    val ivory = if (c.dark) Color(0xFFCFC2AC) else Color(0xFFF6ECD9)
    when (puzzle) {
        Puzzle.TRAFFIC_JAM -> {
            val o = tray(c, 32f, 6f, 96f, 96f)
            val u = 86f / 4
            drawRect(c.bed, Offset(o.x + 84f, o.y + u), Size(8f, u))
            piece(o.x, o.y, u * 2, u, c.pieces[1]); piece(o.x + u * 2, o.y, u, u * 2, c.pieces[2])
            piece(o.x, o.y + u, u * 2, u, c.target); piece(o.x + u * 3, o.y + u * 2, u, u * 2, c.pieces[4])
            piece(o.x, o.y + u * 2, u, u * 2, c.pieces[3]); piece(o.x + u, o.y + u * 3, u * 2, u, c.pieces[0])
            drawChevrons(Offset(o.x + u, o.y + u * 1.46f), 6f, c.onTarget)
            drawChevrons(Offset(o.x + 92f, o.y + u * 1.5f), 6f, c.target)
        }
        Puzzle.HANOI -> {
            for (x in listOf(42f, 80f, 118f)) drawRoundRect(Brush.horizontalGradient(listOf(c.rimLight, c.rimDark), x - 2.5f, x + 2.5f),
                Offset(x - 2.5f, 22f), Size(5f, 70f), CornerRadius(2.5f))
            drawBlock(Offset(14f, 88f), Size(132f, 12f), c.rim, 5f, 4f, 5f, gloss = .6f)
            listOf(Triple(50f, 75f, 2), Triple(38f, 62f, 1), Triple(26f, 49f, 0)).forEach { (w, y, color) ->
                drawBlock(Offset(42f - w / 2, y), Size(w, 13f), c.pieces[color], 6.5f, 3f, 2f, gloss = .8f)
            }
            drawBlock(Offset(118f - 13f, 75f), Size(26f, 13f), c.pieces[5], 6.5f, 3f, 2f, gloss = .8f)
            drawStar(Offset(118f, 14f), 7f, true, c)
        }
        Puzzle.SLIDING_TILES -> {
            val o = tray(c, 32f, 6f, 96f, 96f)
            val u = 86f / 3
            for (index in 0 until 8) {
                val x = o.x + index % 3 * u
                val y = o.y + index / 3 * u
                piece(x, y, u, u, ivory, 4.5f)
                val ink = if (index < 5) c.good else Color(0xFF4A3B2A)
                val pips = index + 1
                for (pip in 0 until pips) drawCircle(ink, 1.7f, Offset(x + u / 2 + (pip % 3 - 1) * 5.4f, y + u * .44f + (pip / 3 - (pips - 1) / 3 / 2f) * 5.4f))
            }
        }
        Puzzle.BLOCK_ESCAPE -> {
            val o = tray(c, 40f, 3f, 80f, 100f)
            val u = 70f / 4
            drawRect(c.bed, Offset(o.x + u, o.y + 88f), Size(u * 2, 10f))
            piece(o.x + u, o.y, u * 2, u * 2, c.target, 4.5f)
            piece(o.x, o.y, u, u * 2, c.pieces[0]); piece(o.x + u * 3, o.y, u, u * 2, c.pieces[0])
            piece(o.x + u, o.y + u * 2, u * 2, u, c.pieces[1])
            piece(o.x, o.y + u * 2, u, u * 2, c.pieces[0]); piece(o.x + u * 3, o.y + u * 3, u, u * 2, c.pieces[0])
            piece(o.x + u, o.y + u * 3, u, u, c.pieces[2]); piece(o.x + u * 2, o.y + u * 3, u, u, c.pieces[2])
            piece(o.x, o.y + u * 4, u, u, c.pieces[2])
            val arrow = Offset(o.x + u * 2, o.y + u * .96f)
            rotate(90f, arrow) { drawChevrons(arrow, 7f, c.onTarget) }
        }
        Puzzle.BOX_PUSHER -> {
            val o = tray(c, 26f, 12f, 108f, 88f)
            val u = 98f / 5
            for (row in 0 until 4) for (column in 0 until 5) {
                val wall = row == 0 || (row == 3 && column != 2) || (row == 1 && column == 4)
                if (wall) drawBlock(Offset(o.x + column * u + .6f, o.y + row * u * .975f + .4f), Size(u - 1.2f, u * .975f - .8f), c.stone, 3f, 2.8f, 1f, gloss = .4f)
                else drawRoundRect(if ((row + column) % 2 == 0) c.boardLight else c.boardLight.darken(.04f),
                    Offset(o.x + column * u + .6f, o.y + row * u * .975f + .6f), Size(u - 1.2f, u * .975f - 1.2f), CornerRadius(2.4f))
            }
            val goal = Offset(o.x + u * 3.5f, o.y + u * .975f * 2.5f)
            drawCircle(c.target, 5.6f, goal, style = Stroke(1.8f)); drawCircle(c.target, 1.8f, goal)
            piece(o.x + u * 2 + 1.5f, o.y + u * .975f * 2 + 1f, u - 3f, u - 3f, c.gold.darken(.04f))
            val worker = Offset(o.x + u * .5f, o.y + u * .975f * 1.5f)
            drawToken(worker, 6.8f, c.target, 2f, 2f)
            for (side in listOf(-1f, 1f)) {
                drawCircle(Color.White, 1.6f, worker + Offset(side * 2.4f + 1.2f, -.4f))
                drawCircle(Color(0xFF2B1E17), .8f, worker + Offset(side * 2.4f + 1.8f, -.4f))
            }
        }
        Puzzle.SWITCH_GRID -> {
            val o = tray(c, 32f, 6f, 96f, 96f)
            val u = 86f / 3
            for (index in 0 until 9) {
                val on = index in setOf(0, 4, 5, 7)
                val x = o.x + index % 3 * u
                val y = o.y + index / 3 * u
                if (on) drawCircle(Brush.radialGradient(listOf(c.lampOn.copy(alpha = .55f), Color.Transparent), Offset(x + u / 2, y + u / 2), u * .8f), u * .8f, Offset(x + u / 2, y + u / 2))
            }
            for (index in 0 until 9) {
                val on = index in setOf(0, 4, 5, 7)
                val x = o.x + index % 3 * u
                val y = o.y + index / 3 * u
                piece(x + 1f, y + 1f, u - 2f, u - 2f, if (on) c.lampOn else c.lampOff, 5.5f)
                drawCircle(if (on) Color.White.copy(alpha = .9f) else Color.Black.copy(alpha = .2f), 3.4f, Offset(x + u / 2, y + u / 2 - 1.3f))
            }
        }
        Puzzle.PEG_SOLITAIRE -> {
            val o = tray(c, 32f, 6f, 96f, 96f)
            val u = 86f / 5
            for (row in 0 until 5) for (column in 0 until 5) if (row in 1..3 || column in 1..3) {
                val at = Offset(o.x + (column + .5f) * u, o.y + (row + .5f) * u)
                drawCircle(Color.Black.copy(alpha = .22f), 5f, at)
                if (row == 2 && column == 2) drawCircle(c.gold, 6.6f, at, style = Stroke(1.5f))
                else drawOrb(at - Offset(0f, 1f), 5.4f, c.target, 1.6f)
            }
        }
        Puzzle.QUEENS -> {
            val o = tray(c, 32f, 6f, 96f, 96f)
            translate(o.x, o.y) {
                drawCheckerboard(4, 21.5f, c)
                drawQueen(Offset(21.5f * 1.5f, 21.5f * .5f), 8.4f, c.target)
                drawQueen(Offset(21.5f * 3.5f, 21.5f * 1.5f), 8.4f, c.target)
                drawQueen(Offset(21.5f * .5f, 21.5f * 2.5f), 8.4f, c.rimDark)
            }
        }
        Puzzle.KNIGHTS_TOUR -> {
            val o = tray(c, 32f, 6f, 96f, 96f)
            translate(o.x, o.y) {
                val visited = setOf(0, 6, 15)
                drawCheckerboard(4, 21.5f, c) { index ->
                    if (index in visited) lerp(if ((index % 4 + index / 4) % 2 == 0) c.boardLight else c.boardDark, c.pieces[0], .62f) else null
                }
                fun at(index: Int) = Offset((index % 4 + .5f) * 21.5f, (index / 4 + .5f) * 21.5f)
                drawPath(Path().apply { moveTo(at(0).x, at(0).y); lineTo(at(6).x, at(6).y); lineTo(at(15).x, at(15).y) },
                    Color.White.copy(alpha = .7f), style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                for (next in listOf(9, 2)) drawCircle(c.target, 2.6f, at(next))
                drawKnight(at(15), 8.4f, c.target)
            }
        }
        Puzzle.WATER_JUGS -> {
            for ((x, top, level) in listOf(Triple(36f, 34f, .45f), Triple(90f, 12f, .72f))) {
                val h = 98f - top
                drawOval(Color.Black.copy(alpha = .10f), Offset(x - 2f, 94f), Size(38f, 8f))
                val body = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(x, top, x + 34f, 98f, CornerRadius(7f))) }
                drawPath(body, c.glass)
                val surface = 98f - h * level
                drawRoundRect(Brush.verticalGradient(listOf(c.water, c.waterDeep), surface, 98f), Offset(x + 1.5f, surface), Size(31f, 98f - surface - 1.5f), CornerRadius(5f))
                drawRect(Color.White.copy(alpha = .5f), Offset(x + 1.5f, surface), Size(31f, 1.6f))
                drawPath(body, c.ink.copy(alpha = .55f), style = Stroke(2.2f))
                for (mark in 1..3) drawLine(c.ink.copy(alpha = .35f), Offset(x + 25f, top + h * mark / 4), Offset(x + 31f, top + h * mark / 4), 1.2f, StrokeCap.Round)
            }
        }
        Puzzle.CROSSINGS -> {
            val grass = if (c.dark) Color(0xFF4F6B48) else Color(0xFFB4D490)
            softShadow(Offset(16f, 8f), Size(128f, 96f), 12f, 6f)
            drawRoundRect(c.water, Offset(16f, 8f), Size(128f, 96f), CornerRadius(12f))
            drawRoundRect(grass, Offset(16f, 8f), Size(128f, 26f), CornerRadius(12f))
            drawRect(grass, Offset(16f, 22f), Size(128f, 12f))
            drawRoundRect(grass.darken(.06f), Offset(16f, 78f), Size(128f, 26f), CornerRadius(12f))
            drawRect(grass.darken(.06f), Offset(16f, 78f), Size(128f, 12f))
            for (row in 0..1) drawLine(Color.White.copy(alpha = .3f), Offset(26f, 44f + row * 24f), Offset(60f + row * 30f, 44f + row * 24f), 1.4f, StrokeCap.Round)
            drawBlock(Offset(54f, 44f), Size(52f, 24f), c.rim, 10f, 4f, 4f, gloss = .7f)
            drawToken(Offset(70f, 53f), 7f, ivory, 2f, 2f); drawToken(Offset(90f, 53f), 7f, c.pieces[5], 2f, 2f)
            drawToken(Offset(40f, 89f), 7f, c.pieces[2], 2f, 2f); drawToken(Offset(118f, 19f), 7f, c.pieces[0], 2f, 2f)
            drawStar(Offset(27f, 18f), 5f, true, c)
        }
        Puzzle.PANCAKE_FLIP -> {
            val batter = if (c.dark) Color(0xFFC08A45) else Color(0xFFE9B160)
            drawBlock(Offset(22f, 92f), Size(116f, 11f), if (c.dark) Color(0xFFB9C4C8) else Color(0xFFF7F4EE), 5f, 3f, 5f, gloss = .5f)
            listOf(66f, 104f, 46f, 86f, 30f).forEachIndexed { index, width ->
                drawBlock(Offset(80f - width / 2, 78f - index * 14.5f), Size(width, 14f), batter.darken(if (index % 2 == 0) 0f else .05f), 7f, 3.4f, 2f, gloss = .8f)
            }
        }
    }
}
