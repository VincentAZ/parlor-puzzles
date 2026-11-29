package com.parlor.feature.play

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color

internal const val BoardMotionMillis = 140
internal val LocalReducedMotion = staticCompositionLocalOf { false }

/** Presentation values only. Engines, saved history and accessibility descriptions use the committed board. */
@Composable
internal fun boardPoint(target: Offset, immediate: Boolean = false): State<Offset> {
    val reduced = LocalReducedMotion.current || immediate
    val animated = animateOffsetAsState(target, if (reduced) snap() else tween(BoardMotionMillis, easing = FastOutSlowInEasing), label = "board position")
    // A preference change removes movement in this frame, including an already-running transition.
    return if (reduced) rememberUpdatedState(target) else animated
}

/** Keep drawing the release position until the settling animation has adopted it. */
internal class DraggablePoint(initial: Offset, private val immediateTarget: State<Offset?>) : State<Offset> {
    private val animation = Animatable(initial, Offset.VectorConverter)
    private var direct by mutableStateOf<Offset?>(null)
    private var held by mutableStateOf(false)
    var gestureRevision by mutableIntStateOf(0)
        private set

    override val value: Offset
        get() = if (held) requireNotNull(direct) else immediateTarget.value ?: direct ?: animation.value

    fun grab() {
        direct = value
        held = true
        gestureRevision++
    }

    fun place(position: Offset) { direct = position }

    fun release() {
        if (!held) return
        held = false
        gestureRevision++
    }

    suspend fun settle(target: Offset, revision: Int) {
        if (held || revision != gestureRevision) return
        direct?.let { animation.snapTo(it) }
        if (revision != gestureRevision) return
        direct = null
        if (immediateTarget.value != null) animation.snapTo(target)
        else if (animation.value != target) animation.animateTo(target, tween(BoardMotionMillis, easing = FastOutSlowInEasing))
    }
}

@Composable
internal fun draggableBoardPoint(target: Offset): DraggablePoint {
    val reduced = LocalReducedMotion.current
    val immediate = rememberUpdatedState(target.takeIf { reduced })
    val position = remember { DraggablePoint(target, immediate) }
    val revision = position.gestureRevision
    LaunchedEffect(target, revision, reduced) { position.settle(target, revision) }
    return position
}

@Composable
internal fun boardAmount(target: Float): State<Float> {
    val reduced = LocalReducedMotion.current
    val animated = animateFloatAsState(target, if (reduced) snap() else tween(BoardMotionMillis, easing = FastOutSlowInEasing), label = "board amount")
    return if (reduced) rememberUpdatedState(target) else animated
}

@Composable
internal fun boardColor(target: Color): State<Color> {
    val reduced = LocalReducedMotion.current
    val animated = animateColorAsState(target, if (reduced) snap() else tween(BoardMotionMillis, easing = FastOutSlowInEasing), label = "board color")
    return if (reduced) rememberUpdatedState(target) else animated
}

/** Direct manipulation uses only immediate legal moves, never a solver or a reference path. */
internal fun constrainedSlide(distance: Offset, destinations: List<Offset>, previous: Offset = Offset.Zero): Offset {
    var left = 0f
    var right = 0f
    var up = 0f
    var down = 0f
    for (point in destinations) {
        left = minOf(left, point.x)
        right = maxOf(right, point.x)
        up = minOf(up, point.y)
        down = maxOf(down, point.y)
    }
    val x = distance.x.coerceIn(left, right)
    val y = distance.y.coerceIn(up, down)
    val horizontal = when {
        previous.x != 0f && x != 0f -> true
        previous.y != 0f && y != 0f -> false
        else -> kotlin.math.abs(x) >= kotlin.math.abs(y)
    }
    return if (horizontal) Offset(x, 0f) else Offset(0f, y)
}

internal fun nearestDestination(position: Offset, destinations: List<Offset>, previous: Offset): Offset {
    val closest = destinations.minByOrNull { (it - position).getDistanceSquared() } ?: return Offset.Zero
    val fromOrigin = position.getDistance()
    val fromClosest = (closest - position).getDistance()
    // Engage the first stop at 40% travel, then keep it until the player backs up to a third.
    val bias = if (previous == closest) 2f else 1.5f
    if (fromClosest > fromOrigin * bias) return Offset.Zero
    // A narrow dead band between adjacent stops prevents flicker under a stationary finger.
    if (previous != Offset.Zero && previous != closest && (previous - position).getDistance() < fromClosest + .12f)
        return previous
    return closest
}
