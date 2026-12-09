package com.parlor.feature.library

import com.parlor.core.design.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.parlor.core.design.rememberDisplayFormats
import com.parlor.core.data.PlayerSummary
import com.parlor.core.model.*
import com.parlor.core.progress.*

@Composable
internal fun displayDate(date: String): String = rememberDisplayFormats().date(date)

@Composable
internal fun puzzleName(puzzle: Puzzle): String = stringResource(when (puzzle) {
    Puzzle.TRAFFIC_JAM -> R.string.library_traffic_jam
    Puzzle.HANOI -> R.string.library_hanoi
    Puzzle.SLIDING_TILES -> R.string.library_sliding_tiles
    Puzzle.BLOCK_ESCAPE -> R.string.library_block_escape
    Puzzle.BOX_PUSHER -> R.string.library_box_pusher
    Puzzle.SWITCH_GRID -> R.string.library_switch_grid
    Puzzle.PEG_SOLITAIRE -> R.string.library_peg_solitaire
    Puzzle.QUEENS -> R.string.library_queens
    Puzzle.KNIGHTS_TOUR -> R.string.library_knights_tour
    Puzzle.WATER_JUGS -> R.string.library_water_jugs
    Puzzle.CROSSINGS -> R.string.library_crossings
    Puzzle.PANCAKE_FLIP -> R.string.library_pancake_flip
})

@Composable
internal fun ColumnScope.DailyContent(entries: List<DailyEntry>, today: String, ledger: RewardLedger, pro: Boolean,
                                     error: Boolean, onPlay: (String) -> Unit, onRetry: () -> Unit,
                                     onReward: ((String) -> Unit)? = null) {
    val colors = LocalGameColors.current
    Text(stringResource(R.string.library_daily_intro), color = colors.muted)
    val current = entries.find { it.record.date == today }
    if (current != null && DailyRules.withinHistory(today, today, ledger.latestResetDate)) {
        DailyCard(current, ledger, true, onPlay)
    } else if (error) {
        Text(stringResource(R.string.library_daily_error), color = MaterialTheme.colorScheme.error)
        GameButton(stringResource(R.string.library_retry), onRetry, Modifier.fillMaxWidth())
    } else CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
    val older = entries.filter { it.record.date != today && DailyRules.withinHistory(it.record.date, today, ledger.latestResetDate) }
    Text(stringResource(R.string.library_daily_history), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    if (older.isEmpty()) Text(stringResource(R.string.library_daily_history_empty), color = colors.muted)
    else Text(stringResource(R.string.library_daily_history_body), color = colors.muted)
    older.forEach { DailyCard(it, ledger, false, onPlay) }
}

/** Today's challenge gets the full card with its artwork; earlier days are compact rows. */
@Composable
private fun DailyCard(entry: DailyEntry, ledger: RewardLedger, featured: Boolean, onPlay: (String) -> Unit) {
    val colors = LocalGameColors.current
    val record = entry.record
    val eligibility = DailyRules.eligibility(ledger.dailyClaims[record.date] ?: DailyClaim(), true)
    val label = when {
        record.activeAttemptId != null -> R.string.library_daily_continue
        eligibility == DailyEligibility.PRACTICE -> R.string.library_daily_practice
        else -> R.string.library_daily_start
    }
    Column(Modifier.fillMaxWidth().testTag("daily-${record.date}").gameCard(colors, 24.dp, 6.dp).padding(bottom = 6.dp)) {
        if (featured) ArtPanel(entry.level.puzzle, 132.dp, 24.dp)
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = if (featured) 10.dp else 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(displayDate(record.date), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.library_daily_puzzle, puzzleName(entry.level.puzzle), tierName(entry.level.tier)), color = colors.muted)
                }
                record.best?.let { best ->
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.semantics(mergeDescendants = true) {}) {
                        StarRow(best.stars, size = 20.dp)
                        Text(stringResource(R.string.library_daily_best, best.stars, best.points), style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    }
                }
            }
            if (record.activeAttemptId == null && eligibility == DailyEligibility.PRACTICE) Text(stringResource(R.string.library_daily_practice_body),
                style = MaterialTheme.typography.bodySmall, color = colors.muted)
            GameButton(stringResource(label), { onPlay(record.date) }, Modifier.fillMaxWidth(), icon = GameIcon.PLAY,
                style = if (featured) GameButtonStyle.PRIMARY else GameButtonStyle.SECONDARY, height = if (featured) 56.dp else 48.dp)
        }
    }
}

@Composable
internal fun achievementText(definition: AchievementDefinition): String = when (definition.kind) {
    AchievementKind.FIRST_THREE_STARS -> stringResource(R.string.library_achievement_three, puzzleName(requireNotNull(definition.puzzle)))
    AchievementKind.PERFECT_TIER -> stringResource(R.string.library_achievement_tier, puzzleName(requireNotNull(definition.puzzle)))
    AchievementKind.STREAK -> stringResource(R.string.library_achievement_streak, definition.target)
    AchievementKind.HANOI_TEN -> stringResource(R.string.library_achievement_hanoi)
    AchievementKind.BOX_NO_UNDO -> stringResource(R.string.library_achievement_box)
    AchievementKind.KNIGHT_CLOSED_EIGHT -> stringResource(R.string.library_achievement_knight)
    AchievementKind.FIRST_SOLUTION -> stringResource(R.string.library_achievement_first)
    AchievementKind.CAMPAIGN_LEVELS -> stringResource(R.string.library_achievement_levels, definition.target)
    AchievementKind.CAMPAIGN_STARS -> stringResource(R.string.library_achievement_stars, definition.target)
    AchievementKind.DAILY_DAYS -> stringResource(R.string.library_achievement_daily, definition.target)
    AchievementKind.ALL_PUZZLES -> stringResource(R.string.library_achievement_all)
}
