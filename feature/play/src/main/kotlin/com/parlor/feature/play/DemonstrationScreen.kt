package com.parlor.feature.play

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.parlor.core.design.*
import com.parlor.core.game.Demonstration
import com.parlor.core.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Plays the verified solution on the real board, with transport controls to step through it. */
@Composable
fun DemonstrationScreen(level: LevelDefinition, settings: PlayerSettings, onBack: () -> Unit) {
    val colors = LocalGameColors.current
    var tape by remember(level.id, level.revision) { mutableStateOf<Demonstration?>(null) }
    var failed by remember { mutableStateOf(false) }
    var step by rememberSaveable(level.id, level.revision) { mutableIntStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(!settings.reduceMotion) }
    var foreground by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(settings.reduceMotion) { if (settings.reduceMotion) playing = false }
    LaunchedEffect(level) {
        try { tape = withContext(Dispatchers.Default) { Demonstration.from(level) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> foreground = lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.lifecycle.addObserver(observer)
        foreground = lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(playing, foreground, tape, step) {
        val last = tape?.states?.lastIndex ?: return@LaunchedEffect
        if (playing && foreground && step < last) { delay(800); step++ }
    }
    BackHandler(onBack = onBack)
    val replay = tape
    val position = replay?.let { step.coerceIn(it.states.indices) } ?: 0
    val last = replay?.states?.lastIndex ?: 0
    PlayScene(header = {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            GameIconButton(GameIcon.BACK, stringResource(R.string.play_return_to_puzzle), onBack, Modifier.testTag("play-back"))
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.play_demonstration), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Text(puzzleTitle(level.puzzle), style = MaterialTheme.typography.labelLarge, color = colors.muted)
            }
            Spacer(Modifier.width(48.dp))
        }
    }, status = {
        if (replay != null) {
            Row(Modifier.padding(top = 10.dp)) {
                StatChip(stringResource(R.string.play_stat_step), "$position/$last",
                    description = stringResource(R.string.play_demonstration_step, position, last), tag = "demo-step")
            }
            Text(stringResource(if (position == last) (if (level.puzzle == Puzzle.TRAFFIC_JAM) R.string.play_demonstration_complete else R.string.play_demonstration_puzzle_complete)
                else R.string.play_demonstration_body), style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, start = 8.dp, end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
    }, board = if (replay != null) { {
        key(level.id, level.revision) {
            PuzzleBoard(replay.states[position], enabled = false, onMove = {}, reduceMotion = settings.reduceMotion || !foreground)
        }
    } } else null, actions = {
        if (replay != null) Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
            GameIconButton(GameIcon.RESTART, stringResource(R.string.play_watch_again), { playing = false; step = 0 }, Modifier.testTag("demo-restart"),
                enabled = position > 0, size = 52.dp, label = stringResource(R.string.play_restart))
            GameIconButton(GameIcon.PREVIOUS_STEP, stringResource(R.string.play_previous_step), { playing = false; step = (position - 1).coerceAtLeast(0) },
                Modifier.testTag("demo-previous"), enabled = position > 0, size = 52.dp, label = stringResource(R.string.play_step_back))
            GameIconButton(if (playing && position < last) GameIcon.PAUSE else GameIcon.PLAY,
                stringResource(if (playing) R.string.play_pause else R.string.play_play_demonstration), { playing = !playing }, Modifier.testTag("demo-play"),
                enabled = position < last, size = 60.dp, style = GameButtonStyle.PRIMARY,
                label = stringResource(if (playing && position < last) R.string.play_pause else R.string.play_play_short))
            GameIconButton(GameIcon.NEXT_STEP, stringResource(R.string.play_next_step), { playing = false; step = (position + 1).coerceAtMost(last) },
                Modifier.testTag("demo-next"), enabled = position < last, size = 52.dp, label = stringResource(R.string.play_step_forward))
        }
    }, overlay = {
        if (replay == null) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (failed) Text(stringResource(R.string.play_demonstration_error), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 32.dp))
            else CircularProgressIndicator()
        }
    })
}
