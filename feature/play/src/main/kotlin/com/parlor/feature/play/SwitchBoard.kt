package com.parlor.feature.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.parlor.core.design.*
import com.parlor.core.model.*

/** Every tile is a lamp and a switch: tap one and it flips with its four neighbours. */
@Composable
internal fun SwitchBoardView(board: SwitchBoard, enabled: Boolean, onMove: (Move) -> Unit, coach: Move?) {
    val colors = LocalGameColors.current
    val glows = board.lights.mapIndexed { index, on -> key(index) { boardAmount(if (on) 1f else 0f) } }
    val phase by coachPhase(coach != null)
    val toggle = stringResource(R.string.play_toggle)
    TrayBoard(board.side, board.side, maxCell = 92.dp) { cell ->
        val px = with(LocalDensity.current) { cell.toPx() }
        // Light spills onto the tray beneath the tiles.
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            glows.forEachIndexed { index, glow ->
                if (glow.value > 0.01f) {
                    val center = Offset((index % board.side + .5f) * px, (index / board.side + .5f) * px)
                    drawCircle(Brush.radialGradient(listOf(colors.lampOn.copy(alpha = .55f * glow.value), Color.Transparent), center, px * .78f), px * .78f, center)
                }
            }
        }
        Column {
            for (y in 0 until board.side) Row {
                for (x in 0 until board.side) {
                    val index = y * board.side + x
                    key(index) {
                        val on = board.lights[index]
                        val pop by pulseOn(on, 280)
                        val (source, press) = rememberPress()
                        val label = stringResource(R.string.play_switch_cell, y + 1, x + 1)
                        val status = stringResource(if (on) R.string.play_light_on else R.string.play_light_off)
                        Box(Modifier.size(cell).testTag("switch-cell-$index")
                            .semantics { contentDescription = label; stateDescription = status }
                            .clickable(source, null, enabled, toggle, Role.Button) { onMove(Toggle(index)) }
                            .graphicsLayer { val squash = 1f - .10f * pop; scaleX = squash; scaleY = squash }
                            .drawBehind {
                                val glow = glows[index].value
                                val gap = px * .07f
                                val depth = px * .10f
                                val origin = Offset(gap, gap)
                                val body = Size(size.width - gap * 2, size.height - gap * 2)
                                drawBlock(origin, body, lerp(colors.lampOff, colors.lampOn, glow), px * .22f, depth, px * .06f, press)
                                val face = blockFace(origin, body, depth, press)
                                drawCircle(lerp(Color.Black.copy(alpha = .20f), Color.White.copy(alpha = .9f), glow), px * .13f, face.center)
                                if (glow > .01f) drawCircle(Color.White.copy(alpha = .35f * glow), px * .22f, face.center)
                            })
                    }
                }
            }
        }
        (coach as? Toggle)?.let { move ->
            Canvas(Modifier.matchParentSize().zIndex(3f).clearAndSetSemantics {}) {
                drawCoachTap(Offset((move.index % board.side + .5f) * px, (move.index / board.side + .5f) * px), colors, phase)
            }
        }
    }
}
