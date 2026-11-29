package com.parlor.feature.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import com.parlor.core.design.LocalBoardSkin
import com.parlor.core.model.Viewport
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.min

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

/** Keep the original grab offset, including the distance travelled before touch slop. */
internal suspend fun PointerInputScope.boardDrag(
    orientation: Orientation? = null,
    onPress: (Offset) -> Unit = {},
    preview: (Offset?) -> Unit,
    drop: (Offset) -> Unit,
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

private const val TrailLifetimeMs = 200f

/** Samples use the board's coordinates, so a piece hitting a wall also stops its trail. */
internal class DragTrail {
    private data class Segment(val from: Offset, val to: Offset, val born: Float)
    private val segments = mutableStateListOf<Segment>()
    var active by mutableStateOf(false)
        private set
    private var clock by mutableFloatStateOf(0f)

    fun add(from: Offset, to: Offset) {
        if (from == to) return
        if (segments.size == 32) segments.removeAt(0)
        if (!active) clock = 0f
        segments.add(Segment(from, to, clock))
        active = true
    }

    fun advance(ms: Float) {
        clock += ms
        while (segments.isNotEmpty() && clock - segments.first().born >= TrailLifetimeMs) segments.removeAt(0)
        active = segments.isNotEmpty()
    }

    fun newestFirst(line: (Offset, Offset, Float) -> Unit) {
        for (i in segments.lastIndex downTo 0) {
            val sample = segments[i]
            line(sample.from, sample.to, 1f - (clock - sample.born) / TrailLifetimeMs)
        }
    }
}

@Composable
internal fun rememberDragTrail(enabled: Boolean, viewport: Viewport? = null): DragTrail? {
    val motion = !LocalReducedMotion.current && enabled
    return remember(motion, viewport?.column, viewport?.row, viewport?.zoom) { if (motion) DragTrail() else null }
}

@Composable
internal fun DragTrailLayer(trail: DragTrail?, modifier: Modifier, project: DrawScope.(Offset) -> Offset) {
    if (trail == null) return
    val skin = LocalBoardSkin.current
    LaunchedEffect(trail) {
        while (true) {
            snapshotFlow { trail.active }.first { it }
            var previous = withFrameNanos { it }
            while (trail.active) withFrameNanos { now ->
                trail.advance((now - previous) / 1_000_000f)
                previous = now
            }
        }
    }
    if (!trail.active) return
    Canvas(modifier) {
        val reach = 144.dp.toPx()
        val step = 10.dp.toPx()
        var remaining = reach
        trail.newestFirst { from, to, freshness ->
            if (remaining <= 0f) return@newestFirst
            val start = project(from)
            val head = project(to)
            val length = (head - start).getDistance()
            val visible = min(length, remaining)
            // Taper by physical distance as well as age, even for one widely spaced touch sample.
            var travelled = 0f
            var a = head
            while (travelled < visible) {
                val next = min(travelled + step, visible)
                val b = lerp(head, start, next / length)
                val strength = freshness * ((remaining - (travelled + next) / 2) / reach)
                drawLine(skin.target, a, b, (2f + 6f * strength).dp.toPx(), StrokeCap.Round, alpha = .34f * strength)
                drawLine(skin.onTarget, a, b, (1f + 2f * strength).dp.toPx(), StrokeCap.Round, alpha = .85f * strength)
                a = b
                travelled = next
            }
            remaining -= visible
        }
    }
}
