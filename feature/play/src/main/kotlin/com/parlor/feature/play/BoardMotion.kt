package com.parlor.feature.play

import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import com.parlor.core.design.GameMotion

/** The beat between the last move landing and the results appearing. */
internal const val BoardMotionMillis = 140
internal val LocalReducedMotion = staticCompositionLocalOf { false }
/**
 * Ambient motion (breathing goals, drifting water, marching chevrons) runs while the player
 * is active and rests a few seconds after the last touch, so a board left alone while
 * someone thinks draws nothing and costs no battery.
 */
internal val LocalBoardAwake = compositionLocalOf { true }

/** Presentation values only. Engines, saved history and accessibility descriptions use the committed board. */
@Composable
internal fun boardPoint(target: Offset, immediate: Boolean = false): State<Offset> {
    val reduced = LocalReducedMotion.current || immediate
    val animated = animateOffsetAsState(target, if (reduced) snap() else GameMotion.settle(), label = "board position")
    // A preference change removes movement in this frame, including an already-running transition.
    return if (reduced) rememberUpdatedState(target) else animated
}

/** Keep drawing the release position until the settling animation has adopted it. */
internal class DraggablePoint(initial: Offset, private val immediateTarget: State<Offset?>) : State<Offset> {
    private val animation = Animatable(initial, Offset.VectorConverter)
    private var direct by mutableStateOf<Offset?>(null)
    var held by mutableStateOf(false)
        private set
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
        else if (animation.value != target) animation.animateTo(target, GameMotion.settle())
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
internal fun boardAmount(target: Float, spec: AnimationSpec<Float> = GameMotion.settle()): State<Float> {
    val reduced = LocalReducedMotion.current
    val animated = animateFloatAsState(target, if (reduced) snap() else spec, label = "board amount")
    return if (reduced) rememberUpdatedState(target) else animated
}

/** A value that jumps to 1 whenever [key] changes and relaxes back to 0: pops, bumps and flashes. */
@Composable
internal fun pulseOn(key: Any?, millis: Int = 320): State<Float> {
    val reduced = LocalReducedMotion.current
    val pulse = remember { Animatable(0f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first) { first = false; return@LaunchedEffect }
        if (reduced) return@LaunchedEffect
        pulse.snapTo(1f)
        pulse.animateTo(0f, tween(millis, easing = FastOutSlowInEasing))
    }
    return pulse.asState()
}

/** A slow breathing value in 0..1 for hints and goals. Still under reduced motion. */
@Composable
internal fun breathing(millis: Int = 1100): State<Float> {
    if (LocalReducedMotion.current || !LocalBoardAwake.current) return remember { mutableFloatStateOf(.6f) }
    val transition = rememberInfiniteTransition(label = "breathing")
    return transition.animateFloat(0f, 1f, infiniteRepeatable(tween(millis, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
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
