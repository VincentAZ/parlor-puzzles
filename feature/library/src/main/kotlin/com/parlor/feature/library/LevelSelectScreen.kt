package com.parlor.feature.library

import com.parlor.core.design.FoldAwareAlertDialog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.core.design.*
import com.parlor.core.model.*
import com.parlor.core.progress.*

/** Every level of one puzzle as a grid of numbered tiles: pick one and play. */
@Composable
fun LevelSelectScreen(catalog: Catalog, puzzle: Puzzle, bests: List<LevelBest>,
                      temporaryUnlocks: Map<String, Long>, pro: Boolean,
                      onPlay: (LevelDefinition) -> Unit, onTutorial: (Puzzle) -> Unit,
                      onPro: () -> Unit, onBack: () -> Unit,
                      onLockedLevel: ((LevelDefinition) -> Unit)? = null,
                      banner: @Composable () -> Unit = {},
                      wallTime: () -> Long = System::currentTimeMillis) {
    val colors = LocalGameColors.current
    val levels = remember(catalog, puzzle) { catalog.campaign(puzzle) }
    val bestById = remember(bests) { bests.associateBy { it.levelId } }
    val upNext = levels.firstOrNull { it.id !in bestById }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    fun open(level: LevelDefinition) {
        when (val access = Progression.access(level, catalog.levels, bests, true, temporaryUnlocks[level.id], wallTime())) {
            Access.AVAILABLE -> onPlay(level)
            Access.PRO -> onLockedLevel?.invoke(level) ?: onPro()
            else -> notice = access.name
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        MenuHeader(puzzleName(puzzle), onBack) {
            GameIconButton(GameIcon.HELP, stringResource(R.string.library_how_to_play_puzzle, puzzleName(puzzle)), { onTutorial(puzzle) },
                Modifier.testTag("level-tutorial"))
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).testTag("level-list")
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.fillMaxWidth().gameCard(colors, 26.dp, 6.dp).padding(bottom = 6.dp)) {
                ArtPanel(puzzle, 132.dp, 26.dp)
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(puzzleDescription(puzzle)), style = MaterialTheme.typography.bodyMedium, color = colors.muted, modifier = Modifier.weight(1f))
                    val stars = levels.sumOf { bestById[it.id]?.stars ?: 0 }
                    StarRow(1, total = 1, size = 20.dp)
                    Text("$stars/${levels.size * 3}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                        modifier = Modifier.semantics { contentDescription = "$stars / ${levels.size * 3}" })
                }
            }
            // One grid for the whole puzzle; each tile carries its difficulty, so nothing is hidden under headings.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Large type gets fewer, wider tiles rather than clipped labels.
                val columns = (maxWidth / (84.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f))).toInt().coerceIn(2, 6)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    levels.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { level -> LevelTile(levels.indexOf(level) + 1, level, bestById[level.id], level.id == upNext?.id, Modifier.weight(1f).fillMaxHeight()) { open(level) } }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        banner()
    }
    if (notice != null) FoldAwareAlertDialog(onDismissRequest = { notice = null },
        title = { Text(stringResource(R.string.library_level_locked)) },
        text = { Text(stringResource(if (notice == Access.PREVIOUS_TIER.name) R.string.library_previous_tier else R.string.library_previous_level),
            modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { notice = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.library_close)) } })
}

@Composable
private fun LevelTile(number: Int, level: LevelDefinition, best: LevelBest?, upNext: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalGameColors.current
    val (source, press) = rememberPress()
    val stars = best?.stars ?: 0
    val label = stringResource(R.string.library_tier_level, tierName(level.tier), stringResource(R.string.library_level, number))
    val state = when {
        best != null -> stringResource(R.string.library_level_stars, stars, 3) + ". " + when (level.scoringUnit) {
            ScoringUnit.TIME, ScoringUnit.TIME_AND_BACKTRACKS -> stringResource(R.string.library_best_seconds, best.timeMs / 1000)
            ScoringUnit.SCENARIO_MINUTES -> stringResource(R.string.library_best_minutes, best.moves)
            ScoringUnit.PUSHES -> stringResource(R.string.library_best_pushes, best.moves)
            ScoringUnit.MOVES -> stringResource(R.string.library_best_moves, best.moves)
        }
        else -> stringResource(R.string.library_new_level)
    }
    val fill = if (upNext) colors.target else colors.chip
    val ink = if (upNext) colors.onTarget else colors.ink
    val tierInk = when {
        upNext -> colors.onTarget.copy(alpha = .9f)
        level.tier == Tier.EASY -> colors.good.darken(.12f)
        level.tier == Tier.MEDIUM -> colors.goldDeep
        level.tier == Tier.HARD -> colors.pieces[5].darken(.28f)
        else -> colors.pieces[3].darken(.22f)
    }
    Column(modifier.defaultMinSize(minHeight = 104.dp).testTag("level-${level.id}").gameCard(colors, 20.dp, 5.dp, fill, press)
        .clickable(source, null, role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = label; stateDescription = state }
        .graphicsLayer { translationY = 5.dp.toPx() * press }
        .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 15.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(tierName(level.tier).uppercase(), color = tierInk, maxLines = 1,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black, fontSize = 10.sp, letterSpacing = .7.sp),
            modifier = Modifier.clearAndSetSemantics {})
        Text("$number", color = ink, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black, fontSize = 30.sp),
            modifier = Modifier.clearAndSetSemantics {})
        Spacer(Modifier.height(2.dp))
        if (upNext) Text(stringResource(R.string.library_play).uppercase(), color = ink, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black, letterSpacing = .8.sp),
            modifier = Modifier.clearAndSetSemantics {})
        else StarRow(stars, size = 16.dp)
    }
}

internal fun puzzleDescription(puzzle: Puzzle) = when (puzzle) {
    Puzzle.TRAFFIC_JAM -> R.string.library_traffic_description
    Puzzle.SLIDING_TILES -> R.string.library_tiles_description
    Puzzle.BLOCK_ESCAPE -> R.string.library_blocks_description
    Puzzle.BOX_PUSHER -> R.string.library_boxes_description
    Puzzle.PEG_SOLITAIRE -> R.string.library_pegs_description
    Puzzle.QUEENS -> R.string.library_queens_description
    Puzzle.KNIGHTS_TOUR -> R.string.library_knight_description
    Puzzle.CROSSINGS -> R.string.library_crossings_description
    Puzzle.HANOI -> R.string.library_hanoi_description
    Puzzle.SWITCH_GRID -> R.string.library_switch_description
    Puzzle.WATER_JUGS -> R.string.library_jugs_description
    Puzzle.PANCAKE_FLIP -> R.string.library_pancake_description
}
