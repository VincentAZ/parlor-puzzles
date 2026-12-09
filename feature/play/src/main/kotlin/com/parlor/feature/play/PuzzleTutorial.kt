package com.parlor.feature.play

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.core.design.*
import com.parlor.core.game.*
import com.parlor.core.model.*
import com.parlor.core.platform.*

private class Lesson(val initial: BoardState, val actions: List<Move>, val prompts: List<Int>)

private fun lessonFor(puzzle: Puzzle): Lesson = when (puzzle) {
    Puzzle.TRAFFIC_JAM -> Lesson(TrafficJamBoard(pieces = listOf(
        TrafficPiece("A", 0, 2, 2, Axis.HORIZONTAL), TrafficPiece("B", 2, 0, 3, Axis.VERTICAL))),
        listOf(Translate("B", 3), Translate("A", 6)), listOf(R.string.play_coach_traffic_1, R.string.play_coach_traffic_2))
    Puzzle.PEG_SOLITAIRE -> Lesson(PegBoard(PegLayout.TRIANGLE, listOf(0, 11, 12, 15), 10), listOf(JumpPeg(12, 10), JumpPeg(15, 5), JumpPeg(0, 10)),
        listOf(R.string.play_coach_pegs_1, R.string.play_coach_pegs_2, R.string.play_coach_pegs_3))
    Puzzle.QUEENS -> Lesson(QueensBoard(4, listOf(1), listOf(1), listOf(0)), listOf(PlaceQueen(7), PlaceQueen(8), PlaceQueen(14)),
        listOf(R.string.play_coach_queens_1, R.string.play_coach_queens_2, R.string.play_coach_queens_3))
    Puzzle.KNIGHTS_TOUR -> Lesson(KnightBoard(5, listOf(0)), listOf(KnightStep(7), KnightStep(4), KnightStep(13)),
        listOf(R.string.play_coach_knight_1, R.string.play_coach_knight_2, R.string.play_coach_knight_3))
    Puzzle.CROSSINGS -> Lesson(CrossingBoard(CrossingScenario.FOOD_FERRY, listOf(CrossingActor("W", CrossingRole.WOLF), CrossingActor("G", CrossingRole.GOAT), CrossingActor("C", CrossingRole.CABBAGE)), 1),
        listOf(CrossRiver(listOf("G")), CrossRiver(emptyList()), CrossRiver(listOf("C"))),
        listOf(R.string.play_coach_cross_1, R.string.play_coach_cross_2, R.string.play_coach_cross_3))
    Puzzle.SLIDING_TILES -> Lesson(TilesBoard(3, listOf(1, 2, 3, 0, 4, 6, 7, 5, 8)), listOf(SlideTile(4), SlideTile(5), SlideTile(8)),
        listOf(R.string.play_coach_tiles_1, R.string.play_coach_tiles_2, R.string.play_coach_tiles_3))
    Puzzle.BLOCK_ESCAPE -> Lesson(BlockEscapeBoard(blocks = listOf(EscapeBlock("A", 0, 0, 2, 2), EscapeBlock("B", 2, 2, 1, 2))),
        listOf(SlideBlock("B", 0, 2), SlideBlock("A", 1, 0), SlideBlock("A", 1, 5)),
        listOf(R.string.play_coach_blocks_1, R.string.play_coach_blocks_2, R.string.play_coach_blocks_3))
    Puzzle.BOX_PUSHER -> Lesson(BoxPusherBoard(6, 5, (1..3).flatMap { y -> (1..4).map { x -> y * 6 + x } }, listOf(16), listOf(14), 7),
        listOf(WalkTo(13), WorkerStep(Direction.RIGHT), WorkerStep(Direction.RIGHT)),
        listOf(R.string.play_coach_boxes_1, R.string.play_coach_boxes_2, R.string.play_coach_boxes_3))
    Puzzle.HANOI -> Lesson(HanoiBoard(listOf(listOf(3, 2, 1), emptyList(), emptyList())), listOf(TransferDisk(0, 2), TransferDisk(0, 1), TransferDisk(2, 1)),
        listOf(R.string.play_coach_hanoi_1, R.string.play_coach_hanoi_2, R.string.play_coach_hanoi_3))
    Puzzle.SWITCH_GRID -> {
        val lights = MutableList(9) { false }
        listOf(0, 4, 8).forEach { i -> SwitchEngine.affected(3, i).forEach { lights[it] = !lights[it] } }
        Lesson(SwitchBoard(3, lights), listOf(Toggle(0), Toggle(4), Toggle(8)),
            listOf(R.string.play_coach_switch_1, R.string.play_coach_switch_2, R.string.play_coach_switch_3))
    }
    Puzzle.WATER_JUGS -> Lesson(JugsBoard(listOf(3, 2), listOf(0, 0), 1), listOf(FillJug(0), PourJug(0, 1)),
        listOf(R.string.play_coach_jugs_1, R.string.play_coach_jugs_2))
    Puzzle.PANCAKE_FLIP -> Lesson(PancakeBoard(listOf(1, 3, 4, 2)), listOf(FlipPrefix(3), FlipPrefix(4), FlipPrefix(2)),
        listOf(R.string.play_coach_pancake_1, R.string.play_coach_pancake_2, R.string.play_coach_pancake_3))
}

/**
 * A few guided moves on a tiny board. A ghost fingertip shows each one; the player performs it.
 * Nothing here touches saved progress, and it can be skipped at any time.
 */
@Composable
fun PuzzleTutorial(puzzle: Puzzle, settings: PlayerSettings, feedback: Feedback, onDone: () -> Unit, onBack: () -> Unit) {
    val lesson = remember(puzzle) { lessonFor(puzzle) }
    val colors = LocalGameColors.current
    var step by rememberSaveable(puzzle) { mutableIntStateOf(0) }
    var refusals by remember { mutableIntStateOf(0) }
    val total = lesson.actions.size
    val complete = step >= total
    val presentation = completionPresentation("tutorial-${puzzle.name}", complete, settings.reduceMotion)
    val board = remember(step, lesson) {
        lesson.actions.take(step).fold(lesson.initial) { state, move -> requireNotNull(engineFor(puzzle).apply(state, move)) }
    }
    val view = LocalView.current
    fun reject() { refusals++; feedback.play(Cue.ILLEGAL, settings, view, puzzle) }
    BackHandler(onBack = onBack)
    PlayScene(header = {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            GameIconButton(GameIcon.BACK, stringResource(R.string.play_back), onBack, Modifier.testTag("play-back"))
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(puzzleTitle(puzzle), style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.play_how_to_play), style = MaterialTheme.typography.labelLarge, color = colors.muted)
            }
            TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp).testTag("tutorial-skip")) {
                Text(stringResource(R.string.play_skip), fontWeight = FontWeight.ExtraBold)
            }
        }
    }, status = {
        val shown = step.coerceAtMost(total - 1)
        val progress = stringResource(R.string.play_lesson_step, shown + 1, total)
        Canvas(Modifier.padding(top = 14.dp).size(width = 18.dp * total, height = 8.dp).semantics { contentDescription = progress }) {
            for (index in 0 until total) drawRoundRect(if (index < step) colors.gold else if (index == step) colors.target else colors.ink.copy(alpha = .18f),
                androidx.compose.ui.geometry.Offset(index * 18.dp.toPx() + 2.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(14.dp.toPx(), size.height),
                androidx.compose.ui.geometry.CornerRadius(size.height / 2))
        }
        Text(stringResource(lesson.prompts[shown]), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, start = 8.dp, end = 8.dp).testTag("tutorial-prompt")
                .semantics { liveRegion = LiveRegionMode.Polite })
    }, board = {
        PuzzleBoard(board, !complete, onMove = { move ->
            if (!complete && move == lesson.actions[step]) {
                step++
                feedback.play(if (step == total) Cue.COMPLETE else moveCue(move), settings, view, puzzle)
            } else reject()
        }, onIllegal = ::reject, onPickup = { feedback.play(Cue.PICKUP, settings, view, puzzle) },
            reduceMotion = settings.reduceMotion, coach = lesson.actions.getOrNull(step), refusals = refusals)
    }, actions = { Spacer(Modifier.height(72.dp)) }, overlay = {
        if (presentation.resultsVisible) CompositionLocalProvider(LocalReducedMotion provides settings.reduceMotion) {
            TableOverlay("tutorial-complete") {
                OverlayTitle(stringResource(R.string.play_tutorial_ready))
                Text(stringResource(R.string.play_lesson_complete), textAlign = TextAlign.Center, color = colors.muted)
                GameButton(stringResource(R.string.play_tutorial_begin), onDone, Modifier.fillMaxWidth().testTag("tutorial-begin"), icon = GameIcon.PLAY)
            }
        }
    })
}
