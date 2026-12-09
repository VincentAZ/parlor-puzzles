package com.parlor.feature.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.parlor.core.design.LocalGameColors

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
    /** The piece under the finger from first contact, before it has moved. */
    var touched by mutableStateOf<T?>(null)
        private set
    var piece by mutableStateOf<T?>(null)
        private set
    private var offset = Offset.Zero
    var landing by mutableStateOf(Offset.Zero)
        private set
    private var previousTravel = Offset.Zero

    fun grab(id: T, origin: Offset, point: DraggablePoint) {
        held = id
        touched = id
        base = origin
        position = point
        point.grab()
        offset = point.value - origin
        previousTravel = Offset.Zero
    }

    fun track(travel: Offset, stops: List<Offset>, exit: SlideExit? = null) {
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
    }

    fun clear() {
        position?.release()
        position = null
        held = null
        touched = null
        piece = null
        offset = Offset.Zero
        landing = Offset.Zero
    }
}

/** A soft outline of where the held piece will come to rest. */
@Composable
internal fun SlideLandingMarker(topLeft: Offset, width: Int, height: Int, cell: Dp) {
    val colors = LocalGameColors.current
    Canvas(Modifier.offset(cell * topLeft.x, cell * topLeft.y).size(cell * width, cell * height)
        .zIndex(.5f).testTag("slide-landing")) {
        val inset = 5.dp.toPx()
        val radius = CornerRadius(cell.toPx() * .16f)
        drawRoundRect(Color.White.copy(alpha = if (colors.dark) .10f else .34f), Offset(inset, inset),
            Size(size.width - inset * 2, size.height - inset * 2), radius)
        drawRoundRect(colors.ink.copy(alpha = .28f), Offset(inset, inset),
            Size(size.width - inset * 2, size.height - inset * 2), radius, style = Stroke(2.dp.toPx()))
    }
}
