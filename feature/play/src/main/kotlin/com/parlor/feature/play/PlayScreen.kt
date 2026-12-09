package com.parlor.feature.play

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.parlor.core.design.*
import com.parlor.core.game.*
import com.parlor.core.model.*
import com.parlor.core.platform.*
import com.parlor.core.progress.Scoring
import kotlinx.coroutines.delay

@Composable
fun PlayScreen(viewModel: PlayViewModel, settings: PlayerSettings, previouslyCompleted: Boolean,
               feedback: Feedback, onLeave: () -> Unit, onNext: (() -> Unit)?, pro: Boolean = true,
               onDemonstrate: (() -> Unit)? = null,
               banner: @Composable () -> Unit = {}, externalPause: Boolean = false,
               onLevelStarted: (String) -> Unit = {}, onCompleted: () -> Unit = {},
               onResultsLeave: (Attempt, () -> Unit) -> Unit = { _, navigate -> navigate() },
               onPhotoPro: (() -> Unit)? = null,
               onResultsBack: () -> Unit = onLeave,
               levelLabel: String? = null, onHowToPlay: (() -> Unit)? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val photoEdit by viewModel.photoEdit.collectAsStateWithLifecycle()
    val attempt = state.attempt
    val photo = savedPhoto(viewModel, attempt?.photoId, true)
    val level = viewModel.level
    val puzzle = level.puzzle
    val colors = LocalGameColors.current
    val formats = rememberDisplayFormats()
    var refusals by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var foreground by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val view = LocalView.current
    var pauseOpen by rememberSaveable { mutableStateOf(false) }
    var photoOpen by rememberSaveable { mutableStateOf(false) }
    var peek by remember { mutableStateOf(false) }
    val reducedMotion = settings.reduceMotion || !foreground || state.paused || externalPause || pauseOpen || photoEdit.pausesPlay
    val presentation = completionPresentation(attempt?.id, attempt?.completed == true, reducedMotion, loaded = attempt != null)
    val showResults = presentation.resultsVisible
    var completionAnnounced by rememberSaveable(attempt?.id) { mutableStateOf(false) }
    var celebration by remember(attempt?.id) { mutableStateOf(false) }
    LaunchedEffect(reducedMotion) { if (reducedMotion) celebration = false }
    val currentPauseOpen by rememberUpdatedState(pauseOpen)
    val currentExternalPause by rememberUpdatedState(externalPause || photoEdit.pausesPlay)
    LaunchedEffect(attempt?.id, attempt?.completed, showResults) {
        attempt?.let {
            if (showResults) onCompleted()
            else if (!it.completed) onLevelStarted(it.id)
        }
    }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> { foreground = true; viewModel.lifecycle(true); viewModel.pause(currentPauseOpen || currentExternalPause) }
                Lifecycle.Event.ON_PAUSE -> { foreground = false; viewModel.lifecycle(false) }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        foreground = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        viewModel.lifecycle(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose { viewModel.lifecycle(false); lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // A fast photo write can start and finish between frames; its revision still releases its pause.
    LaunchedEffect(pauseOpen, externalPause, photoEdit.revision) { viewModel.pause(pauseOpen || externalPause || photoEdit.pausesPlay) }
    fun back() {
        if (state.unavailable) onLeave()
        else if (attempt?.completed == true) onResultsLeave(attempt, onResultsBack)
        else viewModel.leave(onLeave)
    }
    BackHandler {
        when {
            photoOpen && !photoEdit.pausesPlay -> photoOpen = false
            pauseOpen -> pauseOpen = false
            else -> back()
        }
    }
    LaunchedEffect(attempt?.id, showResults, foreground) {
        if (attempt != null && showResults && presentation.fromActiveBoard && !completionAnnounced) {
            completionAnnounced = true
            if (!foreground) return@LaunchedEffect
            celebration = !reducedMotion && Scoring.result(level, attempt) != null
            feedback.play(Cue.COMPLETE, settings, view, puzzle)
            repeat(Scoring.result(level, attempt)?.stars ?: 0) { delay(220); feedback.play(Cue.STAR, settings, view, puzzle) }
        }
    }
    val playing = attempt != null && !attempt.completed && !state.unavailable
    val timed = level.scoringUnit == ScoringUnit.TIME || level.scoringUnit == ScoringUnit.TIME_AND_BACKTRACKS
    fun clock(ms: Long) = "${formats.integer(ms / 60_000)}:${(ms / 1000 % 60).toString().padStart(2, '0')}"

    PlayScene(header = {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            GameIconButton(GameIcon.BACK, stringResource(R.string.play_back), ::back, Modifier.testTag("play-back"))
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(puzzleTitle(puzzle), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() })
                val caption = when {
                    attempt?.mode == AttemptMode.DAILY -> stringResource(R.string.play_daily_date, formats.date(requireNotNull(attempt.challengeDate)))
                    else -> levelLabel
                }
                if (caption != null) Text(caption, style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp), color = colors.muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            GameIconButton(GameIcon.PAUSE, stringResource(R.string.play_pause), { pauseOpen = true }, Modifier.testTag("play-pause"), enabled = playing)
        }
    }, status = {
        if (attempt != null && !state.unavailable) {
            FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (timed) StatChip(stringResource(R.string.play_stat_time), clock(attempt.activeTimeMs), tag = "stat-time")
                else StatChip(stringResource(when (level.scoringUnit) {
                    ScoringUnit.PUSHES -> R.string.play_stat_pushes
                    ScoringUnit.SCENARIO_MINUTES -> R.string.play_stat_minutes
                    else -> R.string.play_stat_moves
                }), formats.integer(attempt.scoredMoves), description = scoredCount(level, attempt.scoredMoves), tag = "stat-moves")
                StatChip(stringResource(R.string.play_stat_target), if (timed) clock(level.targetTimeMs) else formats.integer(level.par),
                    description = parCount(level), star = true, tag = "stat-target")
                if (puzzle == Puzzle.KNIGHTS_TOUR && attempt.backtracks > 0) StatChip(stringResource(R.string.play_stat_undos), formats.integer(attempt.backtracks),
                    description = stringResource(R.string.play_backtracks, attempt.backtracks))
                boardProgress(attempt.board)?.let { (label, value) -> StatChip(label, value) }
                if (settings.showTimer && !timed) StatChip(stringResource(R.string.play_stat_time), clock(attempt.activeTimeMs), tag = "stat-time")
            }
            if (attempt.mode == AttemptMode.DAILY && attempt.dailyEligibility == DailyEligibility.PRACTICE)
                Text(stringResource(R.string.play_daily_practice), style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    color = colors.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            Text(puzzleGoal(attempt.board), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .82f), textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 8.dp, end = 8.dp).testTag("play-goal"))
        }
    }, board = if (attempt != null && !state.unavailable) { {
        val actualBoard = state.landingBoard ?: attempt.board
        val displayBoard = if (actualBoard is TilesBoard && attempt.photoId != null && photo.bitmap == null)
            actualBoard.copy(art = TileArt.NUMBERS) else actualBoard
        key(attempt.id) {
            PuzzleBoard(displayBoard, playing && !pauseOpen && !externalPause && !photoEdit.pausesPlay && !state.paused && !state.checkingAccess,
                onMove = { move ->
                    val legal = engineFor(puzzle).apply(actualBoard, move) != null
                    feedback.play(if (legal) moveCue(move) else Cue.ILLEGAL, settings, view, puzzle)
                    if (!legal) refusals++
                    viewModel.move(move)
                }, onIllegal = { refusals++; feedback.play(Cue.ILLEGAL, settings, view, puzzle) },
                onPickup = { feedback.play(Cue.PICKUP, settings, view, puzzle) }, photo = photo.bitmap,
                reduceMotion = reducedMotion, showLabels = attempt.viewport.showLabels, peek = peek, refusals = refusals)
        }
        // Rare messages float over the foot of the board, so no space is held back for them.
        val stuck = playing && boardStuck(actualBoard)
        when {
            state.error -> Notice(stringResource(R.string.play_save_error), colors.bad, Modifier.align(Alignment.BottomCenter).testTag("play-save-error")
                .clickable(onClickLabel = stringResource(R.string.play_retry)) { viewModel.checkpoint() })
            stuck -> Notice(stringResource(R.string.play_stuck), colors.goldDeep, Modifier.align(Alignment.BottomCenter).testTag("play-stuck")
                .semantics { liveRegion = LiveRegionMode.Polite })
        }
    } } else null, actions = {
        if (attempt != null && !state.unavailable) {
            val stuck = playing && boardStuck(state.landingBoard ?: attempt.board)
            Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
                GameIconButton(GameIcon.UNDO, stringResource(R.string.play_undo), { feedback.play(Cue.UNDO, settings, view, puzzle); viewModel.undo() },
                    Modifier.weight(1f, fill = false).testTag("play-undo"), enabled = playing && !state.busy && attempt.history.isNotEmpty(), size = 52.dp,
                    style = if (stuck) GameButtonStyle.GOLD else GameButtonStyle.SECONDARY, label = stringResource(R.string.play_undo))
                GameIconButton(GameIcon.REDO, stringResource(R.string.play_redo), { feedback.play(Cue.PLACE, settings, view, puzzle); viewModel.redo() },
                    Modifier.weight(1f, fill = false).testTag("play-redo"), enabled = playing && !state.busy && attempt.redo.isNotEmpty(), size = 52.dp, label = stringResource(R.string.play_redo))
                GameIconButton(GameIcon.RESTART, stringResource(R.string.play_restart), { viewModel.restart() },
                    Modifier.weight(1f, fill = false).testTag("play-restart"), enabled = playing && !state.checkingAccess && !state.paused && attempt.history.isNotEmpty(), size = 52.dp,
                    label = stringResource(R.string.play_restart))
                val pictured = attempt.board is TilesBoard && (attempt.photoId != null || (attempt.board as TilesBoard).art == TileArt.GARDEN)
                if (pictured) GameIconButton(GameIcon.EYE, stringResource(if (peek) R.string.play_hide_picture else R.string.play_show_picture), { peek = !peek },
                    Modifier.weight(1f, fill = false).testTag("play-peek"), enabled = playing, size = 52.dp,
                    style = if (peek) GameButtonStyle.GOLD else GameButtonStyle.SECONDARY, label = stringResource(R.string.play_peek))
                if (attempt.board is TilesBoard && attempt.mode == AttemptMode.CAMPAIGN) GameIconButton(GameIcon.PHOTO, stringResource(R.string.play_photo_heading),
                    { photoOpen = true }, Modifier.weight(1f, fill = false).testTag("play-photo"), enabled = playing && !state.busy, size = 52.dp, label = stringResource(R.string.play_photo_short))
                if (onDemonstrate != null) GameIconButton(GameIcon.SOLVE, stringResource(R.string.play_solve_for_me), { viewModel.leave(onDemonstrate) },
                    Modifier.weight(1f, fill = false).testTag("play-solve"), enabled = playing && !state.busy, size = 52.dp, label = stringResource(R.string.play_solution))
            }
        }
    }, footer = { if (showResults) banner() }, overlay = {
        when {
            state.unavailable -> TableOverlay("play-unavailable") {
                Text(stringResource(R.string.play_access_unavailable), textAlign = TextAlign.Center)
                GameButton(stringResource(R.string.play_back), onLeave, Modifier.fillMaxWidth())
            }
            attempt == null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (state.error) {
                    Text(stringResource(R.string.play_open_error), textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
                    GameButton(stringResource(R.string.play_retry), { viewModel.open() })
                } else {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.play_loading), color = colors.muted)
                }
            }
            showResults -> ResultsCard(level, attempt, settings, celebration && !reducedMotion, state.error, onNext?.let { next -> { onResultsLeave(attempt, next) } },
                onReplay = { viewModel.restart() }, onBack = { onResultsLeave(attempt, onResultsBack) })
        }
        if (attempt != null && photoOpen) CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
            TableOverlay("play-photo-sheet", onDismiss = { if (!photoEdit.pausesPlay) photoOpen = false }) {
                // The sheet scrolls inside the card, so Done stays in reach however tall its contents grow.
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PhotoControls(attempt, photoEdit, viewModel, true,
                        !state.busy && !state.checkingAccess && !externalPause && !state.unavailable && !photoEdit.pausesPlay && !attempt.completed,
                        photo.failed, onPhotoPro)
                    val pictured = attempt.photoId != null || (attempt.board as? TilesBoard)?.art == TileArt.GARDEN
                    if (pictured) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.play_show_numbers), style = MaterialTheme.typography.titleMedium)
                        Switch(attempt.viewport.showLabels, { viewModel.viewport(attempt.viewport.copy(showLabels = it)) }, Modifier.testTag("play-numbers"))
                    }
                }
                GameButton(stringResource(R.string.play_done), { photoOpen = false }, Modifier.fillMaxWidth(), style = GameButtonStyle.SECONDARY)
            }
        }
        if (pauseOpen) CompositionLocalProvider(LocalReducedMotion provides settings.reduceMotion) {
            TableOverlay("pause-menu", onDismiss = { pauseOpen = false }) {
                OverlayTitle(stringResource(R.string.play_pause_title))
                Text(stringResource(R.string.play_paused_body), textAlign = TextAlign.Center, color = colors.muted)
                GameButton(stringResource(R.string.play_resume), { pauseOpen = false }, Modifier.fillMaxWidth().testTag("pause-resume"), icon = GameIcon.PLAY)
                GameButton(stringResource(R.string.play_restart), { pauseOpen = false; viewModel.pause(false); viewModel.restart() },
                    Modifier.fillMaxWidth().testTag("pause-restart"), style = GameButtonStyle.SECONDARY, icon = GameIcon.RESTART)
                if (onHowToPlay != null) GameButton(stringResource(R.string.play_how_to_play), { pauseOpen = false; viewModel.leave(onHowToPlay) },
                    Modifier.fillMaxWidth().testTag("pause-help"), style = GameButtonStyle.SECONDARY, icon = GameIcon.HELP)
                GameButton(stringResource(R.string.play_leave), { pauseOpen = false; back() },
                    Modifier.fillMaxWidth().testTag("pause-leave"), style = GameButtonStyle.SECONDARY, icon = GameIcon.GRID)
            }
        }
    })
}

/** One number the player is watching, with a small caption above it. */
@Composable
internal fun StatChip(label: String, value: String, description: String? = null, star: Boolean = false, tag: String? = null) {
    val colors = LocalGameColors.current
    Row(Modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier)
        .semantics(mergeDescendants = true) { contentDescription = description ?: "$label: $value" }
        .drawBehind { drawRoundRect(colors.chip, cornerRadius = CornerRadius(size.height / 2)) }
        .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (star) StarRow(1, total = 1, size = 18.dp)
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, letterSpacing = .6.sp),
            color = colors.muted, modifier = Modifier.clearAndSetSemantics {})
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black, fontSize = 18.sp),
            color = colors.ink, modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable
private fun Notice(text: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val colors = LocalGameColors.current
    Text(text, color = color, style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp), textAlign = TextAlign.Center,
        modifier = modifier.padding(bottom = 6.dp).zIndex(6f).drawBehind {
            softShadow(androidx.compose.ui.geometry.Offset.Zero, size, size.height / 2, 5.dp.toPx())
            drawRoundRect(colors.chip, cornerRadius = CornerRadius(size.height / 2))
        }.padding(horizontal = 16.dp, vertical = 8.dp))
}

/** A short "how far along" readout for boards where counting by eye is a chore. */
@Composable
internal fun boardProgress(board: BoardState): Pair<String, String>? {
    val formats = rememberDisplayFormats()
    fun of(done: Int, total: Int) = "${formats.integer(done)}/${formats.integer(total)}"
    return when (board) {
        is QueensBoard -> stringResource(R.string.play_stat_queens) to of(board.queens.size, board.side)
        is KnightBoard -> stringResource(R.string.play_stat_squares) to of(board.path.size, board.side * board.side)
        is PegBoard -> stringResource(R.string.play_stat_pegs) to formats.integer(board.pegs.size)
        is SwitchBoard -> stringResource(R.string.play_stat_lights) to formats.integer(board.lights.count { it })
        is BoxPusherBoard -> stringResource(R.string.play_stat_boxes) to of(board.boxes.count { it in board.goals }, board.goals.size)
        else -> null
    }
}

@Composable
private fun BoxScope.ResultsCard(level: LevelDefinition, attempt: Attempt, settings: PlayerSettings, celebrate: Boolean, error: Boolean,
                                 onNext: (() -> Unit)?, onReplay: () -> Unit, onBack: () -> Unit) {
    val colors = LocalGameColors.current
    val formats = rememberDisplayFormats()
    val result = Scoring.result(level, attempt)
    val timed = level.scoringUnit == ScoringUnit.TIME || level.scoringUnit == ScoringUnit.TIME_AND_BACKTRACKS
    val daily = attempt.mode == AttemptMode.DAILY
    CompositionLocalProvider(LocalReducedMotion provides !celebrate) {
        TableOverlay("play-results") {
            OverlayTitle(stringResource(when (result?.stars) { 3 -> R.string.play_result_perfect; 2 -> R.string.play_result_great; else -> R.string.play_result_solved }))
            if (result != null) {
                AnimatedStars(result.stars, celebrate, stringResource(R.string.play_stars_description, result.stars, 3), modifier = Modifier.testTag("play-stars"))
                Text(stringResource(R.string.play_points_count, result.points), style = MaterialTheme.typography.titleLarge, color = colors.goldDeep)
            } else Text(stringResource(R.string.play_practice_complete), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            val summary = (if (timed) stringResource(R.string.play_result_seconds, attempt.activeTimeMs / 1000) else scoredCount(level, attempt.scoredMoves)) +
                " · " + goalShort(level)
            Text(summary, color = colors.muted, textAlign = TextAlign.Center)
            if (level.puzzle == Puzzle.KNIGHTS_TOUR) Text(stringResource(R.string.play_backtracks, attempt.backtracks), color = colors.muted)
            if (level.puzzle == Puzzle.BOX_PUSHER) Text(pluralStringResource(R.plurals.play_walking_count, attempt.walkingSteps, attempt.walkingSteps), color = colors.muted)
            if (settings.showTimer && !timed) Text(stringResource(R.string.play_time_count, attempt.activeTimeMs / 60_000, attempt.activeTimeMs / 1000 % 60), color = colors.muted)
            if (attempt.hintsUsed) Text(stringResource(R.string.play_hint_cap), color = colors.muted, textAlign = TextAlign.Center)
            if (error) Text(stringResource(R.string.play_save_error), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            Spacer(Modifier.height(2.dp))
            val backLabel = stringResource(if (daily) R.string.play_back_to_daily else R.string.play_back_to_levels)
            if (onNext != null) GameButton(stringResource(R.string.play_next_level), onNext, Modifier.fillMaxWidth().testTag("results-next"), icon = GameIcon.NEXT)
            else GameButton(backLabel, onBack, Modifier.fillMaxWidth().testTag("results-back"), icon = if (daily) GameIcon.CALENDAR else GameIcon.GRID)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GameButton(stringResource(R.string.play_play_again), onReplay, Modifier.weight(1f).testTag("results-replay"),
                    style = GameButtonStyle.SECONDARY, icon = GameIcon.RESTART, height = 50.dp)
                if (onNext != null) GameButton(stringResource(if (daily) R.string.play_daily_short else R.string.play_levels_short), onBack,
                    Modifier.weight(1f).testTag("results-back"), style = GameButtonStyle.SECONDARY, icon = if (daily) GameIcon.CALENDAR else GameIcon.GRID, height = 50.dp)
            }
        }
        CompletionConfetti(celebrate, Modifier.matchParentSize())
    }
}
