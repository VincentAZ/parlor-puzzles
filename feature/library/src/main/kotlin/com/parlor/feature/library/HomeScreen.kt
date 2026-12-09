package com.parlor.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.core.design.*
import com.parlor.core.model.*

/** Levels of one puzzle in play order; a level's place in this list is its number. */
fun Catalog.campaign(puzzle: Puzzle): List<LevelDefinition> =
    levels.filter { it.puzzle == puzzle }.sortedWith(compareBy({ it.tier }, { it.order }))

fun Catalog.levelNumber(level: LevelDefinition): Int = campaign(level.puzzle).indexOfFirst { it.id == level.id } + 1

/** A soft colour of its own for each puzzle, so the shelf is easy to scan. */
@Composable
internal fun puzzleTint(puzzle: Puzzle): Color {
    val colors = LocalGameColors.current
    val base = if (puzzle == Puzzle.TRAFFIC_JAM) colors.target else colors.pieces[puzzle.ordinal % colors.pieces.size]
    return lerp(base, colors.chip, if (colors.dark) .58f else .66f)
}

/**
 * Home is a title screen, not a document: one big button into the next puzzle, today's
 * challenge, and the whole collection as a shelf of cards.
 */
@Composable
fun HomeContent(catalog: Catalog, bests: List<LevelBest>, resume: Attempt?, dailies: List<DailyEntry>, today: String,
                         simple: Boolean, onPlay: (LevelDefinition) -> Unit, onResumeDaily: (String) -> Unit,
                         onPuzzle: (Puzzle) -> Unit, onDaily: () -> Unit) {
    val colors = LocalGameColors.current
    val solved = remember(bests) { bests.associateBy { it.levelId } }
    val puzzles = remember(catalog) { Puzzle.entries.filter { puzzle -> catalog.levels.any { it.puzzle == puzzle } } }
    val resumeLevel = resume?.let { attempt -> catalog.levels.find { it.id == attempt.levelId } }
    val next = remember(catalog, solved) { puzzles.flatMap { catalog.campaign(it) }.firstOrNull { it.id !in solved } }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        when {
            resume != null && resume.mode == AttemptMode.DAILY -> HeroCard(resumeLevel?.puzzle ?: Puzzle.TRAFFIC_JAM,
                stringResource(R.string.library_resume), stringResource(R.string.library_daily), displayDate(requireNotNull(resume.challengeDate)),
                stringResource(R.string.library_continue_label), simple) { onResumeDaily(requireNotNull(resume.challengeDate)) }
            resume != null && resumeLevel != null -> HeroCard(resumeLevel.puzzle, stringResource(R.string.library_resume), puzzleName(resumeLevel.puzzle),
                stringResource(R.string.library_tier_level, stringResource(R.string.library_level, catalog.levelNumber(resumeLevel)), tierName(resumeLevel.tier)),
                stringResource(R.string.library_continue_label), simple) { onPlay(resumeLevel) }
            next != null -> HeroCard(next.puzzle, stringResource(if (solved.isEmpty()) R.string.library_hero_start else R.string.library_hero_next), puzzleName(next.puzzle),
                stringResource(R.string.library_tier_level, stringResource(R.string.library_level, catalog.levelNumber(next)), tierName(next.tier)),
                stringResource(R.string.library_play), simple) { onPlay(next) }
            else -> HeroCard(Puzzle.TRAFFIC_JAM, stringResource(R.string.library_hero_done), stringResource(R.string.library_daily),
                stringResource(R.string.library_hero_done_body), stringResource(R.string.library_play), simple, onDaily)
        }
        val daily = dailies.find { it.record.date == today }
        val (source, press) = rememberPress()
        Row(Modifier.fillMaxWidth().testTag("home-daily").gameCard(colors, 22.dp, 5.dp, pressed = press)
            .clickable(source, null, role = Role.Button, onClick = onDaily)
            .graphicsLayer { translationY = 5.dp.toPx() * press }
            .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 19.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(46.dp).drawBehind { drawCircle(colors.gold) }, contentAlignment = Alignment.Center) {
                GameIconImage(GameIcon.CALENDAR, Modifier.size(24.dp), Color(0xFF3B2A06))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.library_daily), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold))
                Text(if (daily != null) stringResource(R.string.library_daily_puzzle, puzzleName(daily.level.puzzle), tierName(daily.level.tier))
                    else stringResource(R.string.library_daily_teaser), style = MaterialTheme.typography.bodySmall, color = colors.muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val best = daily?.record?.best
            if (best != null) StarRow(best.stars, size = 18.dp, description = stringResource(R.string.library_level_stars, best.stars, 3))
            GameIconImage(GameIcon.NEXT, Modifier.size(22.dp), colors.muted)
        }
        Text(stringResource(R.string.library_home_collection), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 4.dp).semantics { heading() })
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Two cards across on a phone; one across when the type is large enough to need the width.
            val columns = (maxWidth / (170.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f))).toInt().coerceIn(1, 4)
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                puzzles.chunked(columns).forEach { shelf ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        shelf.forEach { puzzle ->
                            val levels = catalog.campaign(puzzle)
                            PuzzleCard(puzzle, levels.count { it.id in solved }, levels.size, levels.sumOf { solved[it.id]?.stars ?: 0 }, simple,
                                Modifier.weight(1f)) { onPuzzle(puzzle) }
                        }
                        repeat(columns - shelf.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Text(stringResource(R.string.library_prototype_note), style = MaterialTheme.typography.bodySmall, color = colors.muted,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
    }
}

@Composable
private fun HeroCard(puzzle: Puzzle, eyebrow: String, title: String, caption: String, action: String, simple: Boolean, onClick: () -> Unit) {
    val colors = LocalGameColors.current
    Column(Modifier.fillMaxWidth().testTag("home-hero").gameCard(colors, 28.dp, 6.dp).padding(bottom = 6.dp)) {
        if (!simple) ArtPanel(puzzle, 150.dp, 28.dp, Modifier.testTag("home-room-scene"))
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(eyebrow.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = .8.sp), color = colors.target)
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            Text(caption, style = MaterialTheme.typography.bodyLarge, color = colors.muted)
            Spacer(Modifier.height(10.dp))
            GameButton(action, onClick, Modifier.fillMaxWidth().testTag("home-play"), icon = GameIcon.PLAY, height = 58.dp)
        }
    }
}

/** The puzzle's little object on its own colour, rounded to sit in the top of a card. */
@Composable
internal fun ArtPanel(puzzle: Puzzle, height: Dp, radius: Dp, modifier: Modifier = Modifier) {
    val tint = puzzleTint(puzzle)
    Box(modifier.fillMaxWidth().height(height).padding(6.dp)
        .drawBehind { drawRoundRect(tint, cornerRadius = CornerRadius((radius - 6.dp).toPx())) },
        contentAlignment = Alignment.Center) {
        PuzzleObject(puzzle, Modifier.fillMaxSize().padding(top = 10.dp, bottom = 8.dp).testTag("home-object-$puzzle"))
    }
}

@Composable
private fun PuzzleCard(puzzle: Puzzle, done: Int, total: Int, stars: Int, simple: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalGameColors.current
    val (source, press) = rememberPress()
    val name = puzzleName(puzzle)
    val progress = stringResource(R.string.library_home_solved, done.toString(), total.toString())
    Column(modifier.testTag("home-puzzle-$puzzle").gameCard(colors, 22.dp, 5.dp, pressed = press)
        .clickable(source, null, role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = "$name. $progress" }
        .graphicsLayer { translationY = 5.dp.toPx() * press }
        .padding(bottom = 5.dp)) {
        if (!simple) ArtPanel(puzzle, 104.dp, 22.dp)
        Column(Modifier.padding(start = 14.dp, end = 12.dp, top = if (simple) 14.dp else 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics {})
            Row(Modifier.testTag("home-progress-$puzzle"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // A slim bar and a count: how much of this box is solved.
                Box(Modifier.weight(1f).height(8.dp).drawBehind {
                    drawRoundRect(colors.ink.copy(alpha = .12f), cornerRadius = CornerRadius(size.height / 2))
                    if (done > 0) drawRoundRect(if (done == total) colors.good else colors.gold, size = size.copy(width = size.width * done / total),
                        cornerRadius = CornerRadius(size.height / 2))
                })
                Text("$done/$total", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = colors.muted,
                    modifier = Modifier.clearAndSetSemantics {})
                StarRow(1, total = 1, size = 14.dp)
                Text("$stars", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = colors.muted,
                    modifier = Modifier.clearAndSetSemantics {})
            }
        }
    }
}
