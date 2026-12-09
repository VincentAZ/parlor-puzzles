package com.parlor.feature.play

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.parlor.core.game.*
import com.parlor.core.model.*

/**
 * Every puzzle is played by touching the thing itself: drag a block, tap a lamp, lift a disc.
 * The board fills whatever space it is given and never needs panning.
 *
 * [refusals] counts rejected attempts; each one gives the board a short shake. [coach] marks
 * the move a tutorial is teaching.
 */
@Composable
fun PuzzleBoard(board: BoardState, enabled: Boolean, onMove: (Move) -> Unit, modifier: Modifier = Modifier,
                onIllegal: () -> Unit = {}, onPickup: () -> Unit = {}, photo: ImageBitmap? = null,
                reduceMotion: Boolean = false, coach: Move? = null, showLabels: Boolean = true,
                peek: Boolean = false, refusals: Int = 0) {
    val shake = remember { Animatable(0f) }
    // Awake while the player is doing something; resting a few seconds after the last touch.
    var touches by remember { mutableIntStateOf(0) }
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(board, refusals, touches) {
        awake = true
        delay(5_000)
        awake = false
    }
    LaunchedEffect(refusals) {
        if (refusals > 0 && !reduceMotion) {
            shake.snapTo(0f)
            shake.animateTo(0f, keyframes { durationMillis = 300; -1f at 45; 1f at 115; -.6f at 185; .3f at 245 })
        }
    }
    CompositionLocalProvider(LocalReducedMotion provides reduceMotion, LocalBoardAwake provides awake) {
        Box(modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touches++
            }
        }.graphicsLayer { translationX = shake.value * 7.dp.toPx() }) {
            when (board) {
                is TrafficJamBoard -> TrafficBoardView(board, enabled, onMove, onPickup, onIllegal, coach)
                is HanoiBoard -> HanoiBoardView(board, enabled, onMove, onIllegal, onPickup, coach)
                is SwitchBoard -> SwitchBoardView(board, enabled, onMove, coach)
                is JugsBoard -> JugsBoardView(board, enabled, onMove, onIllegal, onPickup, coach)
                is PancakeBoard -> PancakeBoardView(board, enabled, onMove, onIllegal, coach)
                is TilesBoard -> TilesBoardView(board, enabled, onMove, onIllegal, onPickup, photo, showLabels, peek, coach)
                is BlockEscapeBoard -> BlockBoardView(board, enabled, onMove, onIllegal, onPickup, coach)
                is BoxPusherBoard -> BoxBoardView(board, enabled, onMove, onIllegal, coach)
                is PegBoard -> PegBoardView(board, enabled, onMove, onIllegal, onPickup, coach)
                is QueensBoard -> QueensBoardView(board, enabled, onMove, onIllegal, coach)
                is KnightBoard -> KnightBoardView(board, enabled, onMove, onIllegal, coach)
                is CrossingBoard -> CrossingBoardView(board, enabled, onMove, onIllegal, onPickup, coach)
            }
        }
    }
}

/** No move can make progress from here; the player needs Undo or Restart. */
internal fun boardStuck(board: BoardState): Boolean = when (board) {
    is PegBoard -> !PegEngine.isGoal(board) && PegEngine.legalMoves(board).isEmpty()
    is KnightBoard -> !KnightEngine.isGoal(board) && KnightEngine.legalMoves(board).isEmpty()
    is BoxPusherBoard -> !BoxPusherEngine.isGoal(board) && BoxPusherEngine.deadlocked(board)
    else -> false
}
