package com.parlor.feature.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.parlor.core.design.LocalBoardSkin

/** The engine places an escaped piece entirely off-board. The finger only has to cross the opening. */
internal data class SlideExit(val mouth: Offset, val outside: Offset) {
    val orientation = if (outside.x != mouth.x) Orientation.Horizontal else Orientation.Vertical

    fun crossed(position: Offset, returning: Boolean): Boolean {
        val beyond = if (orientation == Orientation.Horizontal) position.x - mouth.x else position.y - mouth.y
        return beyond >= if (returning) .14f else .28f
    }
}

/** Gesture distances and rendered positions are both in physical board cells. */
internal class SlideDrag<T : Any> {
    private var held: T? = null
    private var position: DraggablePoint? = null
    private var base = Offset.Zero
    var piece by mutableStateOf<T?>(null)
        private set
    private var offset = Offset.Zero
    var landing by mutableStateOf(Offset.Zero)
        private set
    private var previousTravel = Offset.Zero

    fun grab(id: T, origin: Offset, point: DraggablePoint) {
        held = id
        base = origin
        position = point
        point.grab()
        offset = point.value - origin
        previousTravel = Offset.Zero
    }

    fun track(
        travel: Offset, stops: List<Offset>,
        center: Offset, trail: DragTrail?, exit: SlideExit? = null,
    ) {
        val from = offset
        val step = travel - previousTravel
        // Discard travel beyond a wall so the first reverse sample moves the piece.
        val to = constrainedSlide(from + step, stops, from)
        previousTravel = travel
        piece = held
        offset = to
        position?.place(base + to)
        landing = if (exit != null && exit.crossed(to, landing == exit.outside)) exit.outside
            else nearestDestination(to, stops, landing)
        trail?.add(center + from, center + to)
    }

    fun clear() {
        position?.release()
        position = null
        held = null
        piece = null
        offset = Offset.Zero
        landing = Offset.Zero
    }
}

/** Four corner marks keep the landing footprint visible around the held piece. */
@Composable
internal fun SlideLandingMarker(topLeft: Offset, width: Int, height: Int, cell: Dp, exit: Orientation? = null) {
    val skin = LocalBoardSkin.current
    Canvas(Modifier.offset(cell * topLeft.x, cell * topLeft.y).size(cell * width, cell * height)
        .zIndex(3f).testTag("slide-landing")) {
        val inset = 3.dp.toPx()
        val arm = cell.toPx() * .19f
        fun cornerMark(corner: Offset, a: Offset, b: Offset) {
            drawLine(skin.ink, corner, a, 4.dp.toPx(), StrokeCap.Round)
            drawLine(skin.ink, corner, b, 4.dp.toPx(), StrokeCap.Round)
            drawLine(skin.empty, corner, a, 1.5.dp.toPx(), StrokeCap.Round)
            drawLine(skin.empty, corner, b, 1.5.dp.toPx(), StrokeCap.Round)
        }
        if (exit == Orientation.Horizontal) {
            val tip = Offset(size.width - inset, size.height / 2)
            cornerMark(tip, tip + Offset(-arm, -arm), tip + Offset(-arm, arm))
        } else if (exit == Orientation.Vertical) {
            val tip = Offset(size.width / 2, size.height - inset)
            cornerMark(tip, tip + Offset(-arm, -arm), tip + Offset(arm, -arm))
        } else {
            for (x in 0..1) for (y in 0..1) {
                val corner = Offset(if (x == 0) inset else size.width - inset, if (y == 0) inset else size.height - inset)
                cornerMark(corner, corner + Offset(if (x == 0) arm else -arm, 0f),
                    corner + Offset(0f, if (y == 0) arm else -arm))
            }
        }
    }
}
