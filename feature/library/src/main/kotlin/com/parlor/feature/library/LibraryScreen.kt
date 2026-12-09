package com.parlor.feature.library

import com.parlor.core.design.FoldAwareAlertDialog

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.font.FontWeight
import com.parlor.core.design.*
import com.parlor.core.data.*
import com.parlor.core.model.*
import com.parlor.core.progress.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow

@Composable
fun LibraryScreen(catalog: Catalog, bests: List<LevelBest>, resume: Attempt?, player: PlayerSummary,
                  settings: PlayerSettings, dailies: List<DailyEntry>, history: (HistoryQuery) -> Flow<HistoryPage>, today: String,
                  pro: Boolean, dailyError: Boolean, onDaily: (String) -> Unit, onDailyRetry: () -> Unit,
                  resetProgress: suspend (Puzzle?) -> Unit, updateSettings: ((PlayerSettings) -> PlayerSettings) -> Unit,
                  onPlay: (LevelDefinition) -> Unit, onTutorial: (Puzzle) -> Unit, onPro: () -> Unit,
                  onLockedLevel: ((LevelDefinition) -> Unit)? = null, onRewardDaily: ((String) -> Unit)? = null,
                  rewardRecovery: @Composable () -> Unit = {}, onBackup: (() -> Unit)? = null,
                  onReminders: (() -> Unit)? = null, onPhotos: (() -> Unit)? = null,
                  onThemes: (() -> Unit)? = null, requestedDestination: String? = null,
                  onDestinationOpened: () -> Unit = {}) {
    var backStack by rememberSaveable { mutableStateOf(listOf("home")) }
    val screen = backStack.last()
    var collection by rememberSaveable { mutableStateOf(Puzzle.TRAFFIC_JAM) }
    LaunchedEffect(requestedDestination) {
        if (requestedDestination == "daily") backStack = listOf("home", "daily")
        else if (requestedDestination?.startsWith("levels/") == true) {
            collection = Puzzle.valueOf(requestedDestination.removePrefix("levels/"))
            backStack = listOf("home", "levels")
        }
        if (requestedDestination != null) onDestinationOpened()
    }
    fun navigate(destination: String) { backStack = backStack + destination }
    fun back() { backStack = backStack.dropLast(1).ifEmpty { listOf("home") } }
    var reset by rememberSaveable { mutableStateOf<String?>(null) }
    var resetting by remember { mutableStateOf(false) }
    var resetError by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val homeScroll = rememberScrollState()
    val otherScroll = rememberScrollState()
    val scroll = if (screen == "home") homeScroll else otherScroll
    LaunchedEffect(screen) { if (screen != "home") otherScroll.scrollTo(0) }
    LaunchedEffect(screen, today) { if (screen == "daily") onDailyRetry() }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = screen != "home") { back() }
    // No reading before playing: the first launch opens straight onto the shelf.
    LaunchedEffect(settings.onboarded) { if (!settings.onboarded) updateSettings { it.copy(onboarded = true) } }
    if (screen == "privacy") {
        PrivacyScreen(onBack = ::back)
        return
    }
    if (screen == "stats") {
        ProgressScreen(catalog, bests, player, true, history, onPro = { notice = Access.PRO.name },
            onBack = ::back)
        return
    }
    if (screen == "levels") {
        key(collection) {
            LevelSelectScreen(catalog, collection, bests, player.ledger.temporaryUnlocks, true,
                onPlay, onTutorial, onPro, ::back, onLockedLevel)
        }
        return
    }
    val colors = LocalGameColors.current
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        when (screen) {
            "home" -> MenuHeader(stringResource(R.string.library_brand), null) {
                val stars = bests.sumOf { it.stars }
                Row(Modifier.testTag("home-progress").semantics(mergeDescendants = true) {
                    contentDescription = "$stars / ${catalog.levels.size * 3}"
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StarRow(1, total = 1, size = 20.dp)
                    Text("$stars", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black), modifier = Modifier.clearAndSetSemantics {})
                }
                Spacer(Modifier.width(2.dp))
                GameIconButton(GameIcon.STATS, stringResource(R.string.library_stats), { navigate("stats") }, Modifier.testTag("home-stats"))
                GameIconButton(GameIcon.SETTINGS, stringResource(R.string.library_settings), { navigate("settings") }, Modifier.testTag("home-settings"))
            }
            "daily" -> MenuHeader(stringResource(R.string.library_daily), ::back)
            else -> MenuHeader(stringResource(R.string.library_settings), ::back)
        }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)
        .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        when (screen) {
            "home" -> {
                rewardRecovery()
                val resumable = resume?.takeIf {
                    it.mode != AttemptMode.DAILY || DailyRules.withinHistory(requireNotNull(it.challengeDate), today, player.ledger.latestResetDate)
                }
                HomeContent(catalog, bests, resumable, dailies, today, settings.accessibleHome, onPlay, onDaily,
                    onPuzzle = { collection = it; navigate("levels") }, onDaily = { navigate("daily") })
            }
            "daily" -> DailyContent(dailies, today, player.ledger, true, dailyError, onDaily, onDailyRetry, onRewardDaily)
            "settings" -> {
                rewardRecovery()
                SettingsGroup {
                    val sfxLabel = stringResource(R.string.library_sfx_volume)
                    Text(sfxLabel, style = MaterialTheme.typography.titleMedium)
                    SettingSlider(sfxLabel, settings.sfxVolume, { value -> updateSettings { it.copy(sfxVolume = value) } })
                    Text(stringResource(R.string.library_silent_mode), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    SettingToggle(stringResource(R.string.library_haptics), stringResource(R.string.library_haptics_detail), settings.haptics) { value -> updateSettings { it.copy(haptics = value) } }
                }
                SettingsGroup {
                    SettingToggle(stringResource(R.string.library_show_timer), stringResource(R.string.library_timer_detail), settings.showTimer) { value -> updateSettings { it.copy(showTimer = value) } }
                    SettingToggle(stringResource(R.string.library_reduce_motion), stringResource(R.string.library_motion_detail), settings.reduceMotion) { value -> updateSettings { it.copy(reduceMotion = value) } }
                    SettingToggle(stringResource(R.string.library_simple_home), stringResource(R.string.library_simple_home_detail), settings.accessibleHome) { value -> updateSettings { it.copy(accessibleHome = value) } }
                }
                onThemes?.let { open -> GameButton(stringResource(R.string.library_themes), open, Modifier.fillMaxWidth().testTag("settings-themes"), style = GameButtonStyle.SECONDARY, icon = GameIcon.PALETTE, height = 52.dp) }
                onReminders?.let { open -> GameButton(stringResource(R.string.library_reminders), open, Modifier.fillMaxWidth().testTag("settings-reminders"), style = GameButtonStyle.SECONDARY, icon = GameIcon.CALENDAR, height = 52.dp) }
                onBackup?.let { open -> GameButton(stringResource(R.string.library_backup), open, Modifier.fillMaxWidth().testTag("settings-backup"), style = GameButtonStyle.SECONDARY, height = 52.dp) }
                onPhotos?.let { open -> GameButton(stringResource(R.string.library_photos), open, Modifier.fillMaxWidth().testTag("settings-photos"), style = GameButtonStyle.SECONDARY, icon = GameIcon.PHOTO, height = 52.dp) }
                GameButton(stringResource(R.string.library_privacy_policy), { navigate("privacy") }, Modifier.fillMaxWidth().testTag("settings-privacy"), style = GameButtonStyle.SECONDARY, height = 52.dp)
                SettingsGroup {
                    Text(stringResource(R.string.library_reset_heading), style = MaterialTheme.typography.titleLarge)
                    catalog.levels.map { it.puzzle }.distinct().forEach { puzzle ->
                        TextButton(onClick = { resetError = false; reset = puzzle.name }) { Text(stringResource(R.string.library_reset_puzzle, puzzleName(puzzle))) }
                    }
                    OutlinedButton(onClick = { resetError = false; reset = "all" }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.library_reset_all)) }
                }
            }
        }
    }
    }
    if (reset != null) {
    val resetScroll = rememberScrollState()
    LaunchedEffect(resetError, resetting) { resetScroll.scrollTo(0) }
    FoldAwareAlertDialog(onDismissRequest = { if (!resetting) reset = null },
        title = { Text(stringResource(R.string.library_reset_title, if (reset == "all") stringResource(R.string.library_all_progress) else puzzleName(Puzzle.valueOf(requireNotNull(reset))))) },
        text = { Column(Modifier.verticalScroll(resetScroll).testTag("progress-reset-explanation"),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (resetError) Text(stringResource(R.string.library_reset_error), color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (resetting) {
                Text(stringResource(R.string.library_reset_busy), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                CircularProgressIndicator()
            }
            Text(stringResource(R.string.library_reset_body))
            Text(stringResource(R.string.library_reset_preserved))
            Text(stringResource(R.string.library_reset_allowances))
        } },
        confirmButton = { TextButton(modifier = Modifier.heightIn(min = 48.dp), enabled = !resetting, onClick = {
            if (resetting) return@TextButton
            val puzzle = reset?.takeIf { it != "all" }?.let(Puzzle::valueOf)
            resetting = true
            resetError = false
            scope.launch {
                try { resetProgress(puzzle); reset = null }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { resetError = true }
                finally { resetting = false }
            }
        }) { Text(stringResource(R.string.library_reset_confirm)) } },
        dismissButton = { TextButton(modifier = Modifier.heightIn(min = 48.dp), enabled = !resetting, onClick = { reset = null }) { Text(stringResource(R.string.library_cancel)) } })
    }

}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SettingSlider(label: String, value: Float, onChange: (Float) -> Unit, unavailable: String? = null) {
    val interaction = remember { MutableInteractionSource() }
    Slider(value = value, onValueChange = onChange, enabled = unavailable == null,
        interactionSource = interaction,
        modifier = Modifier.semantics {
            contentDescription = label
            if (unavailable != null) stateDescription = unavailable
        },
        thumb = { SliderDefaults.Thumb(interactionSource = interaction, enabled = unavailable == null,
            thumbSize = DpSize(4.dp, 48.dp)) })
}

/** Related settings share one raised card. */
@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalGameColors.current
    Column(Modifier.fillMaxWidth().gameCard(colors, 22.dp, 5.dp).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 21.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
}

@Composable
private fun SettingToggle(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(body) }
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = title })
    }
}

@Composable
internal fun tierName(tier: Tier): String = stringResource(when (tier) { Tier.EASY -> R.string.library_easy; Tier.MEDIUM -> R.string.library_medium; Tier.HARD -> R.string.library_hard; Tier.EXPERT -> R.string.library_expert })
