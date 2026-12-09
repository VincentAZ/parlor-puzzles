package com.parlor.feature.play

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.core.design.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Long enough to watch the last piece land before the results arrive. */
internal const val WinBeatMillis = 520

internal data class CompletionPresentation(val resultsVisible: Boolean, val fromActiveBoard: Boolean)

/** Completion is already durable. Only the presentation waits for the last board movement. */
@Composable
internal fun completionPresentation(session: String?, complete: Boolean, reduced: Boolean, loaded: Boolean = true): CompletionPresentation {
    var observedUnfinished by rememberSaveable(session) { mutableStateOf(false) }
    var ready by rememberSaveable(session) { mutableStateOf(complete) }
    if (loaded && !complete) SideEffect { observedUnfinished = true }
    // Restart reuses the session: a fresh board must earn its results again.
    if (!complete && ready) SideEffect { ready = false }
    LaunchedEffect(session, complete, reduced) {
        if (complete && !ready) {
            if (observedUnfinished && !reduced) {
                // Uses Compose's animation clock and the system duration scale, including scale zero.
                animate(0f, 1f, animationSpec = tween<Float>(WinBeatMillis)) { _, _ -> }
            }
            ready = true
        }
    }
    return CompletionPresentation(complete && (ready || reduced || !observedUnfinished), observedUnfinished)
}

/** A burst of paper from above the card. Decorative: no input, no semantics, no loop. */
@Composable
internal fun CompletionConfetti(play: Boolean, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(1f) }
    val colors = LocalGameColors.current
    val palette = remember(colors) { colors.pieces + colors.gold + colors.target }
    LaunchedEffect(play) {
        if (play) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(1700, easing = LinearEasing))
        } else progress.snapTo(1f)
    }
    if (play && progress.value < 1f) Canvas(modifier.testTag("completion-confetti").clearAndSetSemantics {}) {
        val time = progress.value
        repeat(96) { index ->
            // Stable pseudo-random scatter, so the burst needs no state and no allocation per frame.
            val a = index * 0.6180339f % 1f
            val b = index * 0.3819660f % 1f
            val c = index * 0.7548777f % 1f
            // Pieces leave from across the top of the card at very different speeds, so they
            // fill the air instead of travelling together as a ring.
            val origin = Offset(size.width * (.30f + .40f * c), size.height * .30f)
            val angle = (-PI / 2 + (a - .5f) * PI * 1.5).toFloat()
            val speed = size.width * (.12f + 1.05f * b * b + .25f * c)
            val x = origin.x + cos(angle) * speed * time
            val y = origin.y + sin(angle) * speed * time + size.height * (.85f + .5f * c) * time * time
            val alpha = ((1f - time) / .30f).coerceIn(0f, 1f)
            val piece = Size((5 + index % 4 * 2).dp.toPx(), (4 + index % 3 * 2).dp.toPx())
            rotate(index * 47f + time * (260f + b * 620f), Offset(x, y)) {
                drawRoundRect(palette[index % palette.size], Offset(x - piece.width / 2, y - piece.height / 2), piece,
                    CornerRadius(1.5.dp.toPx()), alpha = alpha)
            }
        }
    }
}

/** Stars land one at a time, in step with the chime the screen plays for each. */
@Composable
internal fun AnimatedStars(stars: Int, animate: Boolean, description: String, size: Dp = 64.dp, modifier: Modifier = Modifier) {
    val colors = LocalGameColors.current
    var shown by remember(stars, animate) { mutableIntStateOf(if (animate) 0 else stars) }
    LaunchedEffect(stars, animate) {
        if (animate) repeat(stars) { delay(220); shown = it + 1 }
        shown = stars
    }
    Row(modifier.semantics { contentDescription = description }, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        repeat(3) { index ->
            val pop by animateFloatAsState(if (index < shown) 1f else 0f, if (animate) GameMotion.pop() else snap(), label = "star")
            // The middle star stands a little taller, like a medal.
            val side = if (index == 1) size * 1.18f else size
            Canvas(Modifier.size(side).offset(y = if (index == 1) (-8).dp else 0.dp).clearAndSetSemantics {}) {
                val center = Offset(this.size.width / 2, this.size.height / 2)
                drawStar(center, this.size.width * .46f, false, colors)
                if (pop > 0.01f) drawStar(center, this.size.width * .46f * pop.coerceAtMost(1.25f), true, colors, pop.coerceIn(0f, 1f))
            }
        }
    }
}

/** Dims the table and centres a card on it. Tapping outside calls [onDismiss] when given. */
@Composable
internal fun BoxScope.TableOverlay(tag: String, onDismiss: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalGameColors.current
    val reduced = LocalReducedMotion.current
    // The card is readable at once (a quick fade) while its size settles with a little bounce.
    val fade = remember { Animatable(if (reduced) 1f else 0f) }
    val grow = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            launch { fade.animateTo(1f, tween(130)) }
            grow.animateTo(1f, GameMotion.pop())
        }
    }
    Box(Modifier.matchParentSize().graphicsLayer { alpha = fade.value }
        .background(Color.Black.copy(alpha = if (colors.dark) .62f else .46f))
        .pointerInput(onDismiss) { detectTapGestures { onDismiss?.invoke() } })
    Column(Modifier.align(Alignment.Center).padding(horizontal = 24.dp, vertical = 24.dp).widthIn(max = 400.dp).fillMaxWidth()
        .graphicsLayer { val size = .88f + .12f * grow.value; scaleX = size; scaleY = size; alpha = fade.value }
        .gameCard(colors, 28.dp, 7.dp, MaterialTheme.colorScheme.surface)
        // Touches stop at the card, but it stays a plain container: a screen reader reads its
        // title, text and buttons one by one rather than as a single item.
        .pointerInput(Unit) { detectTapGestures { } }
        .padding(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 29.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
}

@Composable
internal fun OverlayTitle(text: String) {
    Text(text, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface)
}
