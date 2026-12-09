package com.parlor.feature.play

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs

/** Two fingers on separate pieces still belong to the same board gesture. */
internal fun Modifier.singlePointerBoard() = pointerInput(Unit) {
    awaitEachGesture {
        var multiple = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            multiple = multiple || event.changes.size > 1
            if (multiple) event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

/**
 * One finger, one piece. The original grab offset is kept, including the distance travelled
 * before touch slop, so the piece never jumps under the finger. A press that never becomes a
 * drag is reported through [tap].
 */
internal suspend fun PointerInputScope.boardDrag(
    orientation: Orientation? = null,
    onPress: (Offset) -> Unit = {},
    preview: (Offset?) -> Unit,
    drop: (Offset) -> Unit,
    tap: ((Offset) -> Unit)? = null,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    onPress(down.position)
    var distance = Offset.Zero
    var dragging = false
    try {
        while (true) {
            val event = awaitPointerEvent()
            val finger = event.changes.singleOrNull() ?: break
            if (finger.id != down.id || finger.isConsumed) break
            val step = finger.positionChange()
            distance += step
            if (!finger.pressed) {
                if (dragging) {
                    finger.consume()
                    if (step != Offset.Zero) preview(distance)
                    drop(distance)
                } else if (tap != null) {
                    finger.consume()
                    tap(down.position)
                }
                break
            }
            if (!dragging) {
                val travel = when (orientation) {
                    Orientation.Horizontal -> abs(distance.x)
                    Orientation.Vertical -> abs(distance.y)
                    null -> distance.getDistance()
                }
                if (travel <= viewConfiguration.touchSlop) continue
                dragging = true
            }
            finger.consume()
            preview(distance)
        }
    } finally {
        preview(null)
    }
}
