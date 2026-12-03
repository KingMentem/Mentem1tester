package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import com.example.model.BuzzAttempt
import com.example.model.BuzzerGateMode
import com.example.model.ConnectedDeviceInfo
import com.example.model.ExpiryLockScope
import com.example.model.FairnessConfig
import com.example.model.GameMode
import com.example.model.MatchPhase
import com.example.model.PlayerInfo
import com.example.model.QuestionCategory
import com.example.model.ResponderOutcome
import com.example.model.ResponderRecord
import com.example.model.RoomConnectionMode
import com.example.model.ScoreMath
import com.example.model.TeamSide
import com.example.model.TieResolutionAction
import com.example.network.RelayHostStatus
import com.example.ui.components.AutoFitText
import com.example.ui.components.CollapsibleArenaSection
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.FloatingSpaceCard
import com.example.ui.components.GameOverBannerCard
import com.example.ui.components.MatchHistoryDialog
import com.example.ui.components.NoAnimationsToggleChip
import com.example.ui.components.QrCodeImage
import com.example.ui.components.ScoreProgressMeter
import com.example.ui.components.SpaceCosmosBackground
import com.example.ui.components.formatCountdownSeconds
import com.example.ui.components.formatScoreUnits
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ArenaBg
import com.example.ui.theme.ArenaBorder
import com.example.ui.theme.ArenaCard
import com.example.ui.theme.ArenaCardElevated
import com.example.ui.theme.ArenaSurface
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.BuzzerRedGlow
import com.example.ui.theme.BuzzerRedLight
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeamBlue
import com.example.ui.theme.TeamPalette
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.ltr
import com.example.viewmodel.QuizViewModel

private sealed interface RosterFilter {
    data object ALL : RosterFilter
    data class Team(val side: TeamSide) : RosterFilter
}

private enum class RefereeTab {
    GAME,
    QUESTIONS
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RefereeScreen(
    viewModel: QuizViewModel,
    onCloseRoom: () -> Unit
) {
    val state by viewModel.hostGameState.collectAsStateWithLifecycle()
    val localIp by viewModel.hostLocalIp.collectAsStateWithLifecycle()
    val port by viewModel.hostPort.collectAsStateWithLifecycle()
    val roomCode by viewModel.hostCode.collectAsStateWithLifecycle()
    val webPort by viewModel.hostWebPort.collectAsStateWithLifecycle()
    val connectionMode by viewModel.hostConnectionMode.collectAsStateWithLifecycle()
    val relayStatus by viewModel.hostRelayStatus.collectAsStateWithLifecycle()
    val relayStatusMessage by viewModel.hostRelayStatusMessage.collectAsStateWithLifecycle()
    val noAnimations by viewModel.noAnimations.collectAsStateWithLifecycle()
    val refereeAudioEnabled by viewModel.refereeAudioEnabled.collectAsStateWithLifecycle()
    val refereeAudioMuted by viewModel.refereeAudioMuted.collectAsStateWithLifecycle()
    val matchHistory by viewModel.matchHistory.collectAsStateWithLifecycle()
    val connectedDevices by viewModel.hostConnectedDevices.collectAsStateWithLifecycle()

    var rosterFilter by remember { mutableStateOf<RosterFilter>(RosterFilter.ALL) }
    var sortByContribution by remember { mutableStateOf(true) }
    var activeTab by remember { mutableStateOf(RefereeTab.GAME) }
    var hasOpenedQuestionsTab by remember { mutableStateOf(false) }
    var showControlOverlay by remember { mutableStateOf(false) }
    var showAddPlayerDialog by remember { mutableStateOf(false) }
    var showSplitPointsDialog by remember { mutableStateOf(false) }
    var showSwapTwoPlayersDialog by remember { mutableStateOf(false) }
    var showLiveRulesDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var pendingNextConfirmResponder by remember { mutableStateOf<ResponderRecord?>(null) }
    var showHudSection by remember { mutableStateOf(true) }
    var showScoreboardsSection by remember { mutableStateOf(true) }
    var showGateSection by remember { mutableStateOf(true) }
    var showSpotlightSection by remember { mutableStateOf(true) }
    var showPlayersSection by remember { mutableStateOf(true) }
    var customPointsPlayer by remember { mutableStateOf<PlayerInfo?>(null) }
    var customTeamOnly by remember { mutableStateOf<TeamSide?>(null) }

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lobbyListState = rememberLazyListState()
    val matchListState = rememberLazyListState()

    var aiQueryText by remember { mutableStateOf("") }
    var aiLoadProgress by remember { mutableIntStateOf(100) }

    val persistentAiWebView = if (hasOpenedQuestionsTab) {
        rememberPersistentAiWebView(
            initialUrl = viewModel.savedAiUrl,
            isTabVisible = activeTab == RefereeTab.QUESTIONS,
            onUrlUpdated = { url -> viewModel.saveAiUrl(url) },
            onProgressChanged = { newProgress ->
                if (newProgress == 100 || newProgress == 0 ||
                    kotlin.math.abs(newProgress - aiLoadProgress) >= 10
                ) {
                    aiLoadProgress = newProgress
                }
            }
        )
    } else null

    BackHandler {
        when {
            showControlOverlay -> showControlOverlay = false
            activeTab == RefereeTab.QUESTIONS -> activeTab = RefereeTab.GAME
            else -> showExitDialog = true
        }
    }

    val responderId = state.activeResponderId ?: state.lastResponderId
    val spotlightPlayer = state.players.find { it.id == responderId }
    val activeAnsweringPlayer = remember(state.players, state.activeResponderId) {
        state.activeResponderId?.let { id -> state.players.find { it.id == id } }
    }
    val expiredResponders = remember(state.responders) { state.expiredUnjudgedResponders() }
    var nowElapsedMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(expiredResponders.isNotEmpty()) {
        while (expiredResponders.isNotEmpty()) {
            nowElapsedMs = SystemClock.elapsedRealtime()
            delay(250L)
        }
    }

    val isSolo = state.mode == GameMode.SOLO
    val activeTeams = remember(state.teamCount, state.mode) { state.activeTeams() }
    val effectiveFilter = remember(rosterFilter, activeTeams, isSolo) {
        if (isSolo || (rosterFilter as? RosterFilter.Team)?.side?.let { it !in activeTeams } == true) {
            RosterFilter.ALL
        } else {
            rosterFilter
        }
    }

    val filteredPlayers = remember(state.players, effectiveFilter, sortByContribution) {
        val base = when (effectiveFilter) {
            RosterFilter.ALL -> state.players
            is RosterFilter.Team -> state.players.filter { it.team == effectiveFilter.side }
        }
        if (sortByContribution) {
            base.sortedWith(
                compareByDescending<PlayerInfo> { it.contributionUnits }
                    .thenByDescending { it.correctCount }
                    .thenByDescending { it.contributionCount }
            )
        } else {
            base
        }
    }

    fun copyTextToClipboard(label: String, text: String, toastMsg: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        SpaceCosmosBackground {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val isWideScoreboards = maxWidth >= 600.dp
                val isCompactWidth = maxWidth < 360.dp
                val baseSidePadding = if (isCompactWidth) 8.dp else 12.dp
                val consoleListTopPadding = 6.dp

                // Main Body: Lobby OR Active Match Console (rendered ONLY inside "اللعبة" tab)
                val mainConsoleContent: @Composable (Modifier) -> Unit = { bodyMod ->
                    if (state.matchPhase == MatchPhase.LOBBY) {
                        RefereeLobbyContent(
                            state = state,
                            roomCode = roomCode,
                            localIp = localIp,
                            port = port,
                            onCopyRoomCode = { code ->
                                copyTextToClipboard("Room Code", code, "تم نسخ كود الغرفة: ${ltr(code)}")
                            },
                            onRefreshIp = { viewModel.refreshHostIp() },
                            onStartMatch = { viewModel.startMatch() },
                            onOpenAddPlayer = { showAddPlayerDialog = true },
                            onOpenSwapTwoPlayers = { showSwapTwoPlayersDialog = true },
                            onShuffleTeams = { viewModel.shuffleBalanceTeams() },
                            onMovePlayerTeam = { pid, team -> viewModel.movePlayerTeam(pid, team) },
                            onRemovePlayer = { pid -> viewModel.removePlayer(pid) },
                            modifier = bodyMod,
                            listState = lobbyListState,
                            contentPadding = PaddingValues(top = consoleListTopPadding, bottom = 12.dp),
                            connectionMode = connectionMode,
                            relayStatus = relayStatus,
                            relayStatusMessage = relayStatusMessage,
                            accessItem = {
                                RoomAccessCard(
                                    roomCode = roomCode,
                                    shareLink = viewModel.currentHostShareLink(),
                                    connectionMode = connectionMode,
                                    localIp = localIp,
                                    webPort = webPort,
                                    allowTeamSwitch = state.allowTeamSwitch,
                                    onRegenerateCode = { viewModel.regenerateRoomCode() },
                                    onToggleAllowTeamSwitch = { viewModel.setAllowTeamSwitch(it) },
                                    onCopyText = { label, text, toast -> copyTextToClipboard(label, text, toast) }
                                )
                            }
                        )
                    } else {
                        val gateAccent = when (state.gateMode) {
                            BuzzerGateMode.OPEN_ALL -> BuzzerGreenLight
                            BuzzerGateMode.LOCKED_ALL -> BuzzerRedGlow
                            BuzzerGateMode.TEAMS_ONLY -> state.gateAllowedTeams.firstOrNull { it in activeTeams }?.let {
                                TeamPalette.colorFor(it)
                            } ?: GoldAccent
                        }
                        val gateSummary = when (state.gateMode) {
                            BuzzerGateMode.OPEN_ALL -> "مفتوح للجميع"
                            BuzzerGateMode.LOCKED_ALL -> "مقفل على الجميع"
                            BuzzerGateMode.TEAMS_ONLY -> {
                                val names = activeTeams.filter { it in state.gateAllowedTeams }
                                    .joinToString(" و ") { state.teamName(it) }
                                if (names.isBlank()) "مقفل على الجميع" else "مفتوح لـ $names"
                            }
                        }
                        val leaderSummary = if (isSolo) {
                            state.rankedPlayers().firstOrNull()?.let { "#1 ${it.name}" } ?: "بانتظار اللاعبين"
                        } else {
                            state.leadingTeam()?.let { "المتقدم: ${state.teamName(it)}" } ?: "تعادل"
                        }
                        val mvpSummary = state.mvpPlayer()?.let { " • MVP: ${it.name}" } ?: ""

                        LazyColumn(
                            state = matchListState,
                            modifier = bodyMod.fillMaxWidth(),
                            contentPadding = PaddingValues(top = consoleListTopPadding, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                                item(key = "match_question_tracker") {
                                    QuestionTrackerBar(
                                        questionNumber = state.questionNumber,
                                        category = state.questionCategory(),
                                        isFinalRound = state.isFinalRound(),
                                        onDecrement = {
                                            viewModel.setQuestionNumber((state.questionNumber - 1).coerceAtLeast(1))
                                        },
                                        onIncrement = {
                                            viewModel.setQuestionNumber(state.questionNumber + 1)
                                        }
                                    )
                                }

                                item(key = "match_hud_section") {
                                    CollapsibleArenaSection(
                                        title = "ملخص التفوق و MVP",
                                        accentColor = GoldAccent,
                                        expanded = showHudSection,
                                        onToggle = { showHudSection = !showHudSection },
                                        summaryText = "$leaderSummary$mvpSummary"
                                    ) {
                                        LiveAnalyticsHudCard(
                                            state = state,
                                            roomCode = roomCode,
                                            localIp = localIp,
                                            port = port,
                                            onCopyRoomCode = { code ->
                                                copyTextToClipboard("Room Code", code, "تم نسخ كود الغرفة: ${ltr(code)}")
                                            },
                                            onRefreshIp = { viewModel.refreshHostIp() },
                                            showRoomCodeBanner = false,
                                            connectionMode = connectionMode
                                        )
                                    }
                                }

                                if (state.resultStatus.isGameOver) {
                                    item(key = "match_gameover_banner") {
                                        GameOverBannerCard(
                                            snapshot = state,
                                            isReferee = true,
                                            onPlayAgain = { viewModel.resetMatch() }
                                        )
                                    }
                                }

                                // Team Scoreboards (or Solo Leaderboard) (Collapsible)
                                item(key = "match_scoreboards_section") {
                                    val soloRanked = if (isSolo) state.rankedPlayers() else emptyList()
                                    val scoreTitle = when {
                                        isSolo -> "جدول المتصدرين (${soloRanked.size})"
                                        activeTeams.size == 2 -> "نقاط الفريقين"
                                        else -> "نقاط الفرق (${activeTeams.size})"
                                    }
                                    val scoreSummary = if (isSolo) {
                                        soloRanked.take(2).joinToString(" • ") {
                                            "${it.name}: ${formatScoreUnits(it.contributionUnits)}"
                                        }.ifBlank { "لا يوجد لاعبون" }
                                    } else {
                                        activeTeams.joinToString(" • ") { side ->
                                            "${state.teamName(side)}: ${formatScoreUnits(state.teamScoreUnits(side))}"
                                        }
                                    }
                                    CollapsibleArenaSection(
                                        title = scoreTitle,
                                        accentColor = if (isSolo) GoldAccent else TeamBlue,
                                        expanded = showScoreboardsSection,
                                        onToggle = { showScoreboardsSection = !showScoreboardsSection },
                                        summaryText = scoreSummary
                                    ) {
                                        if (isSolo) {
                                            if (soloRanked.isEmpty()) {
                                                Text(
                                                    text = "لا يوجد لاعبون في الغرفة بعد.",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = TextSecondary,
                                                    modifier = Modifier.padding(vertical = 8.dp)
                                                )
                                            } else {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    soloRanked.forEachIndexed { idx, p ->
                                                        SoloLeaderboardScoreCard(
                                                            rank = idx + 1,
                                                            player = p,
                                                            isEliminated = state.isPlayerEliminated(p.id),
                                                            targetThreshold = state.targetThreshold,
                                                            onAdjustUnits = { deltaUnits ->
                                                                viewModel.judgePlayerAndTeamUnits(p.id, deltaUnits)
                                                            },
                                                            onCustomAdjust = { customPointsPlayer = p }
                                                        )
                                                    }
                                                }
                                            }
                                        } else if (isWideScoreboards) {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                activeTeams.chunked(2).forEach { pair ->
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        pair.forEach { side ->
                                                            RefereeTeamScoreCard(
                                                                teamName = state.teamName(side),
                                                                scoreUnits = state.teamScoreUnits(side),
                                                                unassignedUnits = state.unassignedTeamUnits(side),
                                                                side = side,
                                                                isEliminated = state.isTeamEliminated(side),
                                                                targetThreshold = state.targetThreshold,
                                                                onAdjust = { deltaPts -> viewModel.adjustTeamScoreOnly(side, deltaPts) },
                                                                onCustomAdjust = { customTeamOnly = side },
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                        }
                                                        if (pair.size == 1) {
                                                            Spacer(modifier = Modifier.weight(1f))
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                activeTeams.forEach { side ->
                                                    RefereeTeamScoreCard(
                                                        teamName = state.teamName(side),
                                                        scoreUnits = state.teamScoreUnits(side),
                                                        unassignedUnits = state.unassignedTeamUnits(side),
                                                        side = side,
                                                        isEliminated = state.isTeamEliminated(side),
                                                        targetThreshold = state.targetThreshold,
                                                        onAdjust = { deltaPts -> viewModel.adjustTeamScoreOnly(side, deltaPts) },
                                                        onCustomAdjust = { customTeamOnly = side },
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Buzzer Gate Controls (Collapsible)
                                item(key = "match_gate_section") {
                                    CollapsibleArenaSection(
                                        title = "التحكم في الأزرار",
                                        accentColor = gateAccent,
                                        expanded = showGateSection,
                                        onToggle = { showGateSection = !showGateSection },
                                        summaryText = gateSummary
                                    ) {
                                        BuzzerGateControlCard(
                                            gateMode = state.gateMode,
                                            gateAllowedTeams = state.gateAllowedTeams,
                                            autoLockAfterTurn = state.autoLockAfterTurn,
                                            pointMultiplier = state.pointMultiplier,
                                            blockWrongPlayerForRound = state.blockWrongPlayerForRound,
                                            mode = state.mode,
                                            activeTeams = activeTeams,
                                            teamNameProvider = { state.teamName(it) },
                                            onSelectGate = { mode, allowed -> viewModel.setGateMode(mode, allowed) },
                                            onToggleAutoLock = { enabled -> viewModel.setAutoLockAfterTurn(enabled) },
                                            onSelectMultiplier = { mult -> viewModel.setPointMultiplier(mult) },
                                            onToggleBlockWrongForRound = { enabled -> viewModel.setBlockWrongPlayerForRound(enabled) }
                                        )
                                    }
                                }

                                // Spotlight & Millisecond Buzz Order (Collapsible)
                                item(key = "match_spotlight_section") {
                                    CollapsibleArenaSection(
                                        title = "آخر من ضغط والتحكيم السريع",
                                        accentColor = if (state.activeResponderId != null) BuzzerGreenLight else GoldAccent,
                                        expanded = showSpotlightSection,
                                        onToggle = { showSpotlightSection = !showSpotlightSection },
                                        summaryText = spotlightPlayer?.let { p ->
                                            if (isSolo) p.name else "${p.name} (${state.teamName(p.team)})"
                                        } ?: "بانتظار الضغط..."
                                    ) {
                                        SpotlightJudgeCard(
                                            spotlightPlayer = spotlightPlayer,
                                            isCurrentlyAnswering = state.activeResponderId != null,
                                            answerRemainingMsFlow = viewModel.hostAnswerRemainingMs,
                                            answerDurationMs = state.answerDurationMs,
                                            pointMultiplier = state.pointMultiplier,
                                            isSolo = isSolo,
                                            teamNameProvider = { state.teamName(it) },
                                            buzzOrder = state.buzzOrder,
                                            expiredResponders = expiredResponders,
                                            nowElapsedMs = nowElapsedMs,
                                            onJudgePlayerUnits = { pid, deltaUnits ->
                                                haptic.performHapticFeedback(
                                                    if (deltaUnits > 0) HapticFeedbackType.LongPress
                                                    else HapticFeedbackType.TextHandleMove
                                                )
                                                viewModel.judgePlayerAndTeamUnits(pid, deltaUnits)
                                            },
                                            onJudgeResponder = { pid, outcome ->
                                                haptic.performHapticFeedback(
                                                    if (outcome == ResponderOutcome.CORRECT) HapticFeedbackType.LongPress
                                                    else HapticFeedbackType.TextHandleMove
                                                )
                                                viewModel.judgeResponder(pid, outcome)
                                            },
                                            onDismissBuzz = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.dismissBuzz()
                                                Toast.makeText(context, "تم تجاهل الضغطة بدون عقوبة", Toast.LENGTH_SHORT).show()
                                            },
                                            onCancelActiveTurn = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.cancelActiveTurn()
                                            },
                                            onCustomJudge = { p -> customPointsPlayer = p },
                                            onOpenSplitDialog = { showSplitPointsDialog = true },
                                            onLockOutTeamForSteal = { team ->
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.lockOutTeamForSteal(team)
                                            }
                                        )
                                    }
                                }

                                // Responsive Players Header & Filter Bar (Collapsible)
                                item(key = "match_players_header_section") {
                                    val playersSummary = if (isSolo) {
                                        "${state.players.size} لاعبين"
                                    } else {
                                        activeTeams.joinToString(" • ") { side ->
                                            "${state.teamName(side)} (${state.players.count { it.team == side }})"
                                        }
                                    }
                                    CollapsibleArenaSection(
                                        title = "اللاعبون (${state.players.size})",
                                        accentColor = BuzzerGreenLight,
                                        expanded = showPlayersSection,
                                        onToggle = { showPlayersSection = !showPlayersSection },
                                        summaryText = playersSummary
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FlowRow(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (!isSolo) {
                                                    FloatingActionPill(
                                                        text = "تبديل شخصين",
                                                        accentColor = TeamBlue,
                                                        height = 36.dp,
                                                        onClick = { showSwapTwoPlayersDialog = true },
                                                        modifier = Modifier.testTag("match_swap_two_players_button"),
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = Icons.Filled.SwapHoriz,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp),
                                                                tint = TeamBlue
                                                            )
                                                        }
                                                    )
                                                    FloatingActionPill(
                                                        text = "تقسيم النقاط",
                                                        accentColor = GoldAccent,
                                                        height = 36.dp,
                                                        onClick = { showSplitPointsDialog = true },
                                                        modifier = Modifier.testTag("open_split_points_button"),
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = Icons.AutoMirrored.Filled.CallSplit,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp),
                                                                tint = GoldAccent
                                                            )
                                                        }
                                                    )
                                                }
                                                FloatingActionPill(
                                                    text = "إضافة لاعب",
                                                    accentColor = BuzzerGreenLight,
                                                    height = 36.dp,
                                                    onClick = { showAddPlayerDialog = true },
                                                    modifier = Modifier.testTag("add_manual_player_button"),
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Filled.PersonAdd,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp),
                                                            tint = BuzzerGreenLight
                                                        )
                                                    }
                                                )
                                            }

                                            FlowRow(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                FilterChip(
                                                    selected = effectiveFilter == RosterFilter.ALL,
                                                    onClick = { rosterFilter = RosterFilter.ALL },
                                                    label = { Text("الكل (${state.players.size})") },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = ArenaCardElevated,
                                                        selectedLabelColor = TextPrimary
                                                    )
                                                )
                                                if (!isSolo) {
                                                    activeTeams.forEach { side ->
                                                        val cnt = state.players.count { it.team == side }
                                                        val isSel = effectiveFilter == RosterFilter.Team(side)
                                                        val tColor = TeamPalette.colorFor(side)
                                                        FilterChip(
                                                            selected = isSel,
                                                            onClick = { rosterFilter = RosterFilter.Team(side) },
                                                            label = {
                                                                AutoFitText(
                                                                    text = "${state.teamName(side)} ($cnt)",
                                                                    color = if (isSel) tColor else TextPrimary,
                                                                    style = MaterialTheme.typography.labelLarge,
                                                                    maxFontSize = 13.sp,
                                                                    minFontSize = 9.5.sp,
                                                                    maxLines = 2
                                                                )
                                                            },
                                                            colors = FilterChipDefaults.filterChipColors(
                                                                selectedContainerColor = TeamPalette.darkColorFor(side),
                                                                selectedLabelColor = tColor
                                                            )
                                                        )
                                                    }
                                                }
                                                FilterChip(
                                                    selected = sortByContribution,
                                                    onClick = { sortByContribution = !sortByContribution },
                                                    label = { Text(if (sortByContribution) "الأعلى نقاطاً" else "ترتيب الدخول") },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = GoldAccent.copy(alpha = 0.2f),
                                                        selectedLabelColor = GoldAccent
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }

                                if (showPlayersSection) {
                                    if (filteredPlayers.isEmpty()) {
                                        item(key = "match_players_empty") {
                                            Text(
                                                text = "لا يوجد لاعبون في هذه القائمة — يمكن لأي متأخر الدخول عبر الكود بالأعلى أو الإضافة اليدوية.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextSecondary,
                                                modifier = Modifier.padding(vertical = 8.dp)
                                            )
                                        }
                                    } else {
                                        items(filteredPlayers, key = { it.id }) { player ->
                                            val teamScoreUnits = state.teamScoreUnits(player.team)
                                            val sharePct = if (!isSolo && teamScoreUnits > 0 && player.contributionUnits > 0) {
                                                ((player.contributionUnits * 100) / teamScoreUnits).coerceIn(0, 100)
                                            } else null

                                            RefereePlayerRow(
                                                player = player,
                                                isSpotlight = player.id == responderId,
                                                isSolo = isSolo,
                                                isEliminated = state.isPlayerEliminated(player.id),
                                                activeTeams = activeTeams,
                                                teamLabel = if (isSolo) "" else state.teamName(player.team),
                                                teamNameProvider = { state.teamName(it) },
                                                teamSharePercent = sharePct,
                                                onAdjustUnits = { deltaUnits ->
                                                    viewModel.judgePlayerAndTeamUnits(player.id, deltaUnits)
                                                },
                                                onCustomAdjust = { customPointsPlayer = player },
                                                onMoveTeam = { targetTeam ->
                                                    viewModel.movePlayerTeam(player.id, targetTeam)
                                                },
                                                onRemove = { viewModel.removePlayer(player.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val handleNextQuestion: () -> Unit = {
                        val firstExpired = expiredResponders.firstOrNull()
                        if (firstExpired != null) {
                            pendingNextConfirmResponder = firstExpired
                        } else {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.nextQuestion()
                        }
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        // Top bar: Control Menu trigger + 2 Tabs ("اللعبة" / "الأسئلة")
                        RefereeTopTabBar(
                            activeTab = activeTab,
                            hasActiveAnswer = state.activeResponderId != null,
                            onSelectTab = { tab ->
                                activeTab = tab
                                if (tab == RefereeTab.QUESTIONS) {
                                    hasOpenedQuestionsTab = true
                                }
                            },
                            onOpenControls = { showControlOverlay = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = baseSidePadding, vertical = 6.dp)
                        )

                        if (connectionMode == RoomConnectionMode.ONLINE &&
                            (relayStatus == RelayHostStatus.RECONNECTING || relayStatus == RelayHostStatus.ERROR)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AmberWarning.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = baseSidePadding, vertical = 4.dp)
                                    .testTag("referee_relay_reconnect_banner")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudOff,
                                        contentDescription = null,
                                        tint = AmberWarning,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = relayStatusMessage ?: "الاتصال بالسيرفر انقطع، بنحاول…",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AmberWarning,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Center tab content area (NO WebView inside any LazyColumn!)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = baseSidePadding),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            if (activeTab == RefereeTab.GAME) {
                                mainConsoleContent(
                                    Modifier
                                        .fillMaxSize()
                                        .widthIn(max = 720.dp)
                                )
                            }

                            if (persistentAiWebView != null) {
                                GoogleAiQuestionsPane(
                                    webView = persistentAiWebView,
                                    isTabVisible = activeTab == RefereeTab.QUESTIONS,
                                    queryText = aiQueryText,
                                    onQueryTextChange = { aiQueryText = it },
                                    loadProgress = aiLoadProgress,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .widthIn(max = 920.dp)
                                        .padding(bottom = 4.dp)
                                )
                            }
                        }

                        // Slim Pinned Bottom Responder & Judge Strip visible on BOTH tabs
                        PinnedRefereeControlStrip(
                            matchPhase = state.matchPhase,
                            activeResponder = activeAnsweringPlayer,
                            spotlightPlayer = spotlightPlayer,
                            expiredResponders = expiredResponders,
                            nowElapsedMs = nowElapsedMs,
                            isSolo = isSolo,
                            teamNameProvider = { state.teamName(it) },
                            pointMultiplier = state.pointMultiplier,
                            canUndo = state.recentHistory.isNotEmpty(),
                            answerRemainingMsFlow = viewModel.hostAnswerRemainingMs,
                            onJudgeTarget = { targetId, targetName, outcome ->
                                haptic.performHapticFeedback(
                                    if (outcome == ResponderOutcome.CORRECT) HapticFeedbackType.LongPress
                                    else HapticFeedbackType.TextHandleMove
                                )
                                if (activeAnsweringPlayer?.id == targetId || expiredResponders.any { it.playerId == targetId }) {
                                    viewModel.judgeResponder(targetId, outcome)
                                } else if (outcome == ResponderOutcome.CORRECT) {
                                    viewModel.judgePlayerAndTeamUnits(targetId, 100 * state.pointMultiplier)
                                } else if (outcome == ResponderOutcome.WRONG) {
                                    viewModel.judgePlayerAndTeamUnits(targetId, -100 * state.pointMultiplier)
                                }
                                if (outcome == ResponderOutcome.CORRECT) {
                                    Toast.makeText(context, "✓ +${state.pointMultiplier} لـ $targetName", Toast.LENGTH_SHORT).show()
                                } else if (outcome == ResponderOutcome.WRONG) {
                                    Toast.makeText(context, "✗ -${state.pointMultiplier} لـ $targetName", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onNextQuestion = handleNextQuestion,
                            onUndo = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.undoLastScore()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (showControlOverlay) {
                        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                        ModalBottomSheet(
                            onDismissRequest = { showControlOverlay = false },
                            sheetState = sheetState,
                            containerColor = ArenaSurface
                        ) {
                            RefereeControlSheetContent(
                                roomName = state.roomName,
                                roomCode = roomCode,
                                shareLink = viewModel.currentHostShareLink(),
                                connectionMode = connectionMode,
                                localIp = localIp,
                                matchPhase = state.matchPhase,
                                expiryLockScope = state.expiryLockScope,
                                canUndo = state.recentHistory.isNotEmpty(),
                                noAnimations = noAnimations,
                                refereeAudioEnabled = refereeAudioEnabled,
                                refereeAudioMuted = refereeAudioMuted,
                                answerSec = (state.answerDurationMs / 1000L).toInt(),
                                targetThreshold = state.targetThreshold,
                                historyCount = matchHistory.size,
                                connectedDevices = connectedDevices,
                                isCompactWidth = isCompactWidth,
                                onCopyRoomCode = { code ->
                                    copyTextToClipboard("Room Code", code, "تم نسخ كود الغرفة: ${ltr(code)}")
                                },
                                onCopyShareLink = { link ->
                                    copyTextToClipboard("Room Link", link, "تم نسخ رابط الدخول")
                                },
                                onSetExpiryLockScope = { scope -> viewModel.setExpiryLockScope(scope) },
                                onUndo = { viewModel.undoLastScore() },
                                onResetMatch = { viewModel.resetMatch() },
                                onRequestExit = {
                                    showControlOverlay = false
                                    showExitDialog = true
                                },
                                onToggleNoAnimations = { viewModel.toggleNoAnimations() },
                                onToggleRefereeAudio = { viewModel.toggleRefereeAudioEnabled() },
                                onToggleRefereeMute = { viewModel.toggleRefereeAudioMuted() },
                                onOpenLiveRules = {
                                    showControlOverlay = false
                                    showLiveRulesDialog = true
                                },
                                onOpenHistory = {
                                    showControlOverlay = false
                                    showHistoryDialog = true
                                },
                                onNextQuestion = {
                                    showControlOverlay = false
                                    handleNextQuestion()
                                },
                                onReturnToLobby = {
                                    viewModel.returnToLobby()
                                    showControlOverlay = false
                                },
                                onResyncAllDevices = {
                                    viewModel.resyncAllDevices()
                                    Toast.makeText(context, "تم إرسال تحديث المزامنة لجميع الأجهزة", Toast.LENGTH_SHORT).show()
                                },
                                onDismiss = { showControlOverlay = false }
                            )
                        }
                    }
                }
            }
        }

    if (showAddPlayerDialog) {
        AddManualPlayerDialog(
            isSolo = isSolo,
            activeTeams = activeTeams,
            teamNameProvider = { state.teamName(it) },
            onDismiss = { showAddPlayerDialog = false },
            onAdd = { name, team ->
                viewModel.addManualPlayer(name, team)
                showAddPlayerDialog = false
            }
        )
    }

    if (showSplitPointsDialog && !isSolo) {
        SplitPointsDialog(
            state = state,
            initialTeam = spotlightPlayer?.team ?: activeTeams.firstOrNull() ?: TeamSide.entries.first(),
            onDismiss = { showSplitPointsDialog = false },
            onConfirmSplit = { team, pids, totalUnits, addToTeam ->
                val ok = viewModel.splitPointsAcrossPlayers(team, pids, totalUnits, addToTeam)
                if (!ok) {
                    Toast.makeText(context, "تعذر التقسيم — تأكد من اختيار لاعبين ورصيد كافٍ.", Toast.LENGTH_SHORT).show()
                } else {
                    showSplitPointsDialog = false
                }
            }
        )
    }

    if (showSwapTwoPlayersDialog && !isSolo) {
        SwapTwoPlayersDialog(
            state = state,
            onDismiss = { showSwapTwoPlayersDialog = false },
            onConfirmSwap = { playerAId, playerBId ->
                val ok = viewModel.swapPlayersTeams(playerAId, playerBId)
                if (ok) {
                    showSwapTwoPlayersDialog = false
                    Toast.makeText(context, "تم تبديل اللاعبين بين الفريقين", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "اختر لاعباً من فريقين مختلفين لتنفيذ التبديل", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    customPointsPlayer?.let { target ->
        PlayerCustomUnitsDialog(
            player = target,
            teamScoreUnits = state.teamScoreUnits(target.team),
            unassignedTeamUnits = if (isSolo) 0 else state.unassignedTeamUnits(target.team),
            onDismiss = { customPointsPlayer = null },
            onConfirmBoth = { deltaUnits ->
                viewModel.judgePlayerAndTeamUnits(target.id, deltaUnits)
                customPointsPlayer = null
            },
            onConfirmFromPool = { deltaUnits ->
                val ok = viewModel.assignContributionFromTeamPool(target.id, deltaUnits)
                if (!ok) {
                    Toast.makeText(context, "لا يمكن أن تتجاوز مساهمة اللاعب رصيد الفريق المتاح!", Toast.LENGTH_SHORT).show()
                } else {
                    customPointsPlayer = null
                }
            }
        )
    }

    customTeamOnly?.let { team ->
        val tName = state.teamName(team)
        CustomTeamUnitsDialog(
            title = "تعديل نقاط $tName مباشرة",
            onDismiss = { customTeamOnly = null },
            onConfirmUnits = { deltaUnits ->
                viewModel.adjustTeamScoreOnlyUnits(team, deltaUnits)
                customTeamOnly = null
            }
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            containerColor = ArenaSurface,
            title = { Text("إغلاق الغرفة؟", color = TextPrimary) },
            text = { Text("سيتم إنهاء الغرفة وفصل جميع اللاعبين المتصلين.", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        showExitDialog = false
                        viewModel.stopRefereeRoom()
                        onCloseRoom()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BuzzerRedLight)
                ) {
                    Text("إغلاق الغرفة", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) {
                    Text("إلغاء", color = TextPrimary)
                }
            }
        )
    }

    if (showLiveRulesDialog) {
        LiveMatchRulesDialog(
            initialAnswerSec = (state.answerDurationMs / 1000L).toInt().coerceIn(3, 15),
            initialCooldownSec = (state.cooldownDurationMs / 1000L).toInt().coerceIn(1, 10),
            initialTargetThreshold = state.targetThreshold.coerceIn(5, 50),
            initialFairness = state.fairness,
            onDismiss = { showLiveRulesDialog = false },
            onApply = { ansSec, cdSec, threshold, fairness ->
                viewModel.updateLiveMatchRules(ansSec, cdSec, threshold)
                viewModel.setFairnessConfig(fairness.windowMs, fairness.tieMs, fairness.enabled)
                showLiveRulesDialog = false
                Toast.makeText(
                    context,
                    "تم تحديث القواعد: إجابة ${ansSec}ث • فوز ±$threshold",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (state.techTie.isNotEmpty()) {
        TechTieDialog(
            techTie = state.techTie,
            players = state.players,
            onDismiss = {},
            onResolveRandom = {
                val randomPid = state.techTie.randomOrNull()
                if (randomPid != null) {
                    viewModel.resolveTie(TieResolutionAction.PICK_PLAYER, randomPid)
                }
            },
            onResolvePlayer = { pid ->
                viewModel.resolveTie(TieResolutionAction.PICK_PLAYER, pid)
            },
            onReopen = {
                viewModel.resolveTie(TieResolutionAction.REOPEN)
            }
        )
    }

    if (showHistoryDialog) {
        MatchHistoryDialog(
            records = matchHistory,
            onDeleteRecord = { viewModel.deleteMatchHistoryItem(it) },
            onClearAll = { viewModel.clearMatchHistory() },
            onDismiss = { showHistoryDialog = false }
        )
    }

    pendingNextConfirmResponder?.let { pending ->
        AlertDialog(
            onDismissRequest = { pendingNextConfirmResponder = null },
            containerColor = ArenaSurface,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = AmberWarning)
                    Text("لاعب لم يُحكم عليه", color = TextPrimary)
                }
            },
            text = {
                Text(
                    text = "${pending.playerName} لسه ما اتحكمش — هتقفل السؤال بإيه؟",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.judgeResponder(pending.playerId, ResponderOutcome.CORRECT)
                                viewModel.nextQuestion()
                                pendingNextConfirmResponder = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BuzzerGreenLight, contentColor = ArenaBg),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("صح")
                        }
                        Button(
                            onClick = {
                                viewModel.judgeResponder(pending.playerId, ResponderOutcome.WRONG)
                                viewModel.nextQuestion()
                                pendingNextConfirmResponder = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BuzzerRedLight, contentColor = Color.White),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("غلط")
                        }
                    }
                    Button(
                        onClick = {
                            viewModel.judgeResponder(pending.playerId, ResponderOutcome.IGNORED)
                            viewModel.nextQuestion()
                            pendingNextConfirmResponder = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ArenaCardElevated, contentColor = GoldAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("تجاهل والسؤال التالي")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingNextConfirmResponder = null }) {
                    Text("إلغاء", color = TextPrimary)
                }
            }
        )
    }
}

@Composable
private fun QuestionTrackerBar(
    questionNumber: Int,
    category: QuestionCategory,
    isFinalRound: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    val cycleNum = QuestionCategory.questionInCycle(questionNumber)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ArenaCard,
        border = BorderStroke(1.dp, if (isFinalRound) GoldAccent else ArenaBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("question_tracker_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "سؤال $cycleNum/8 • ${category.arabicLabel}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isFinalRound) GoldAccent else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isFinalRound) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = GoldAccent.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, GoldAccent)
                    ) {
                        Text(
                            text = "الجولة النهائية • x2",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = GoldAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            IconButton(
                onClick = onDecrement,
                enabled = questionNumber > 1,
                modifier = Modifier.testTag("question_number_decrement")
            ) {
                Icon(
                    imageVector = Icons.Filled.Remove,
                    contentDescription = "إنقاص رقم السؤال",
                    tint = if (questionNumber > 1) TextPrimary else TextMuted
                )
            }
            Text(
                text = "#$questionNumber",
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = GoldAccent
            )
            IconButton(
                onClick = onIncrement,
                modifier = Modifier.testTag("question_number_increment")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "زيادة رقم السؤال",
                    tint = BuzzerGreenLight
                )
            }
        }
    }
}

@Composable
private fun RefereeTeamScoreCard(
    teamName: String,
    scoreUnits: Int,
    unassignedUnits: Int,
    side: TeamSide,
    isEliminated: Boolean = false,
    targetThreshold: Int,
    onAdjust: (Int) -> Unit,
    onCustomAdjust: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = TeamPalette.colorFor(side)
    val container = TeamPalette.darkColorFor(side)
    val thresholdUnits = targetThreshold * ScoreMath.SCALE

    FloatingSpaceCard(
        modifier = modifier,
        glowColor = if (isEliminated) BuzzerRedLight else accent,
        containerColor = container,
        cornerRadius = 16.dp,
        showTopAccent = true
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp)
        ) {
            val isTight = maxWidth < 155.dp
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AutoFitText(
                        text = teamName,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isEliminated) TextSecondary else TextPrimary,
                        maxFontSize = if (isTight) 13.sp else 16.sp,
                        minFontSize = 9.5.sp,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isEliminated) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = BuzzerRedLight.copy(alpha = 0.24f),
                            border = BorderStroke(1.dp, BuzzerRedGlow.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = "مستبعد",
                                style = MaterialTheme.typography.labelSmall,
                                color = BuzzerRedGlow,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = formatScoreUnits(scoreUnits),
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isTight) 26.sp else 32.sp,
                    color = when {
                        isEliminated -> BuzzerRedGlow
                        scoreUnits >= thresholdUnits -> GoldAccent
                        scoreUnits <= -thresholdUnits -> BuzzerRedGlow
                        else -> TextPrimary
                    }
                )
                if (unassignedUnits != 0) {
                    Text(
                        text = "حر: ${formatScoreUnits(unassignedUnits)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = GoldAccent
                    )
                }
                ScoreProgressMeter(
                    scoreUnits = scoreUnits,
                    accentColor = accent,
                    targetThreshold = targetThreshold
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    FloatingActionPill(
                        text = "-1",
                        accentColor = BuzzerRedGlow,
                        contentColor = BuzzerRedGlow,
                        height = 36.dp,
                        onClick = { onAdjust(-1) },
                        modifier = Modifier.weight(1f)
                    )
                    FloatingActionPill(
                        text = "+1",
                        accentColor = BuzzerGreenLight,
                        contentColor = BuzzerGreenLight,
                        height = 36.dp,
                        onClick = { onAdjust(1) },
                        modifier = Modifier.weight(1f)
                    )
                    FloatingActionPill(
                        text = "±",
                        accentColor = Color(0xFF94A3B8),
                        contentColor = TextPrimary,
                        height = 36.dp,
                        onClick = onCustomAdjust,
                        modifier = Modifier.weight(0.9f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SoloLeaderboardScoreCard(
    rank: Int,
    player: PlayerInfo,
    isEliminated: Boolean,
    targetThreshold: Int,
    onAdjustUnits: (Int) -> Unit,
    onCustomAdjust: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thresholdUnits = targetThreshold * ScoreMath.SCALE
    val scoreUnits = player.contributionUnits
    val accent = when {
        isEliminated -> BuzzerRedGlow
        rank == 1 -> GoldAccent
        scoreUnits > 0 -> BuzzerGreenLight
        else -> TeamBlue
    }
    FloatingSpaceCard(
        modifier = modifier.fillMaxWidth(),
        glowColor = accent,
        containerColor = if (rank == 1 && !isEliminated) Color(0xFF231D0F) else ArenaCard,
        cornerRadius = 16.dp,
        showTopAccent = rank == 1 || isEliminated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "#$rank",
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = player.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isEliminated) TextSecondary else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isEliminated) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BuzzerRedLight.copy(alpha = 0.24f),
                                border = BorderStroke(1.dp, BuzzerRedGlow.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = "مستبعد",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BuzzerRedGlow,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "${player.correctCount}✓  ${player.wrongCount}✗",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Text(
                    text = formatScoreUnits(scoreUnits),
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    color = when {
                        isEliminated -> BuzzerRedGlow
                        scoreUnits >= thresholdUnits -> GoldAccent
                        scoreUnits <= -thresholdUnits -> BuzzerRedGlow
                        scoreUnits >= 0 -> BuzzerGreenLight
                        else -> BuzzerRedGlow
                    }
                )
            }

            ScoreProgressMeter(
                scoreUnits = scoreUnits,
                accentColor = accent,
                targetThreshold = targetThreshold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                FloatingActionPill(
                    text = "-1",
                    accentColor = BuzzerRedGlow,
                    contentColor = BuzzerRedGlow,
                    height = 36.dp,
                    onClick = { onAdjustUnits(-ScoreMath.SCALE) },
                    modifier = Modifier.weight(1f)
                )
                FloatingActionPill(
                    text = "+1",
                    accentColor = BuzzerGreenLight,
                    contentColor = BuzzerGreenLight,
                    height = 36.dp,
                    onClick = { onAdjustUnits(ScoreMath.SCALE) },
                    modifier = Modifier.weight(1f)
                )
                FloatingActionPill(
                    text = "±",
                    accentColor = Color(0xFF94A3B8),
                    contentColor = TextPrimary,
                    height = 36.dp,
                    onClick = onCustomAdjust,
                    modifier = Modifier.weight(0.9f)
                )
            }
        }
    }
}

@Composable
private fun SpotlightJudgeCard(
    spotlightPlayer: PlayerInfo?,
    isCurrentlyAnswering: Boolean,
    answerRemainingMsFlow: StateFlow<Long>,
    answerDurationMs: Long,
    pointMultiplier: Int = 1,
    isSolo: Boolean = false,
    teamNameProvider: (TeamSide) -> String = { TeamPalette.defaultNameFor(it) },
    buzzOrder: List<BuzzAttempt>,
    expiredResponders: List<ResponderRecord> = emptyList(),
    nowElapsedMs: Long = 0L,
    onJudgePlayerUnits: (String, Int) -> Unit,
    onJudgeResponder: (String, ResponderOutcome) -> Unit = { _, _ -> },
    onDismissBuzz: () -> Unit = {},
    onCancelActiveTurn: () -> Unit = {},
    onCustomJudge: (PlayerInfo) -> Unit,
    onOpenSplitDialog: () -> Unit,
    onLockOutTeamForSteal: (TeamSide) -> Unit
) {
    val glowColor = when {
        isCurrentlyAnswering -> BuzzerGreenLight
        spotlightPlayer != null -> GoldAccent
        else -> TeamBlue
    }

    FloatingSpaceCard(
        modifier = Modifier.fillMaxWidth(),
        glowColor = glowColor,
        cornerRadius = 16.dp,
        showTopAccent = true
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = if (isCurrentlyAnswering) BuzzerGreenLight else GoldAccent,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isCurrentlyAnswering) "يجيب الآن!" else "آخر من ضغط الجرس",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isCurrentlyAnswering) BuzzerGreenLight else TextPrimary
                    )
                }

                if (!isSolo) {
                    FloatingActionPill(
                        text = "تقسيم النقاط",
                        accentColor = GoldAccent,
                        contentColor = GoldAccent,
                        height = 32.dp,
                        onClick = onOpenSplitDialog,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.CallSplit,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (spotlightPlayer == null) {
                Text(
                    text = "بانتظار ضغط أحد اللاعبين على الجرس...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            } else {
                val teamAccent = if (isSolo) GoldAccent else TeamPalette.colorFor(spotlightPlayer.team)
                val teamName = teamNameProvider(spotlightPlayer.team)
                val subtitleText = if (isSolo) {
                    "وضع فردي • نقاطه: ${formatScoreUnits(spotlightPlayer.contributionUnits)} (${spotlightPlayer.correctCount}✓ ${spotlightPlayer.wrongCount}✗)"
                } else {
                    "$teamName • مساهماته: ${formatScoreUnits(spotlightPlayer.contributionUnits)} (${spotlightPlayer.correctCount}✓ ${spotlightPlayer.wrongCount}✗)"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = spotlightPlayer.name,
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = teamAccent
                        )
                    }

                    if (isCurrentlyAnswering) {
                        SpotlightCountdownBadge(answerRemainingMsFlow = answerRemainingMsFlow)
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ArenaCardElevated
                        ) {
                            Text(
                                text = "احكم الآن",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                if (isCurrentlyAnswering) {
                    Spacer(modifier = Modifier.height(8.dp))
                    SpotlightCountdownBar(
                        answerRemainingMsFlow = answerRemainingMsFlow,
                        answerDurationMs = answerDurationMs
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FloatingActionPill(
                            text = "إنهاء الإجابة فوراً",
                            accentColor = BuzzerRedGlow,
                            containerColor = BuzzerRedLight.copy(alpha = 0.18f),
                            contentColor = BuzzerRedGlow,
                            height = 36.dp,
                            onClick = onCancelActiveTurn,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("cancel_active_turn_button"),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.StopCircle,
                                    contentDescription = null,
                                    tint = BuzzerRedGlow,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                        FloatingActionPill(
                            text = "ضغطة بالغلط",
                            accentColor = AmberWarning,
                            containerColor = AmberWarning.copy(alpha = 0.18f),
                            contentColor = AmberWarning,
                            height = 36.dp,
                            onClick = onDismissBuzz,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dismiss_buzz_button"),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Block,
                                    contentDescription = null,
                                    tint = AmberWarning,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }

                // Expired unjudged responders awaiting referee decision
                if (expiredResponders.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        expiredResponders.forEach { rec ->
                            val overSec = ((nowElapsedMs - rec.endedAtMs).coerceAtLeast(0L)) / 1000L
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AmberWarning.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.7f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "⏱ ${rec.playerName} • +${overSec}ث بعد الوقت",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = AmberWarning
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FloatingActionPill(
                                            text = "صح",
                                            accentColor = BuzzerGreenLight,
                                            containerColor = BuzzerGreenLight,
                                            contentColor = ArenaBg,
                                            height = 36.dp,
                                            onClick = { onJudgeResponder(rec.playerId, ResponderOutcome.CORRECT) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        FloatingActionPill(
                                            text = "غلط",
                                            accentColor = BuzzerRedLight,
                                            containerColor = BuzzerRedLight,
                                            contentColor = Color.White,
                                            height = 36.dp,
                                            onClick = { onJudgeResponder(rec.playerId, ResponderOutcome.WRONG) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        FloatingActionPill(
                                            text = "تجاهل",
                                            accentColor = AmberWarning,
                                            containerColor = AmberWarning.copy(alpha = 0.18f),
                                            contentColor = AmberWarning,
                                            height = 36.dp,
                                            onClick = { onJudgeResponder(rec.playerId, ResponderOutcome.IGNORED) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Millisecond Buzz Order
                if (buzzOrder.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ArenaCardElevated,
                        border = BorderStroke(1.dp, ArenaBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "ترتيب سرعة الضغط (بالملي ثانية):",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            buzzOrder.forEachIndexed { idx, attempt ->
                                val attemptTeamColor = if (isSolo) GoldAccent else TeamPalette.colorFor(attempt.team)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (idx == 0) BuzzerGreenLight else TextSecondary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(attemptTeamColor)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = attempt.playerName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = attempt.formattedDeltaMs(),
                                        fontFamily = MonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (idx == 0) BuzzerGreenLight else GoldAccent
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (pointMultiplier > 1) {
                    Text(
                        text = "وضع المضاعفة نشط: x$pointMultiplier",
                        style = MaterialTheme.typography.labelSmall,
                        color = GoldAccent,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FloatingActionPill(
                        text = "صح (+$pointMultiplier)",
                        accentColor = BuzzerGreenLight,
                        containerColor = BuzzerGreenLight,
                        contentColor = ArenaBg,
                        height = 46.dp,
                        onClick = { onJudgePlayerUnits(spotlightPlayer.id, 100 * pointMultiplier) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("spotlight_plus_one"),
                        leadingIcon = {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = ArenaBg, modifier = Modifier.size(18.dp))
                        }
                    )
                    FloatingActionPill(
                        text = "خطأ (-$pointMultiplier)",
                        accentColor = BuzzerRedLight,
                        containerColor = BuzzerRedLight,
                        contentColor = Color.White,
                        height = 46.dp,
                        onClick = { onJudgePlayerUnits(spotlightPlayer.id, -100 * pointMultiplier) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("spotlight_minus_one"),
                        leadingIcon = {
                            Icon(Icons.Filled.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf(50, -50, 200, -200).forEach { deltaUnits ->
                        val isPos = deltaUnits > 0
                        FloatingActionPill(
                            text = formatScoreUnits(deltaUnits),
                            accentColor = if (isPos) BuzzerGreenLight else BuzzerRedGlow,
                            contentColor = if (isPos) BuzzerGreenLight else BuzzerRedGlow,
                            height = 36.dp,
                            onClick = { onJudgePlayerUnits(spotlightPlayer.id, deltaUnits) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    FloatingActionPill(
                        text = "مخصص",
                        accentColor = GoldAccent,
                        contentColor = TextPrimary,
                        height = 36.dp,
                        onClick = { onCustomJudge(spotlightPlayer) },
                        modifier = Modifier.weight(1.1f)
                    )
                }

                if (!isSolo) {
                    Spacer(modifier = Modifier.height(8.dp))

                    FloatingActionPill(
                        text = "فرصة للباقين (قفل على $teamName)",
                        accentColor = GoldAccent,
                        containerColor = GoldAccent.copy(alpha = 0.16f),
                        contentColor = GoldAccent,
                        height = 40.dp,
                        allowMultiLine = true,
                        maxFontSize = 13.sp,
                        onClick = { onLockOutTeamForSteal(spotlightPlayer.team) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("steal_lockout_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotlightCountdownBadge(answerRemainingMsFlow: StateFlow<Long>) {
    val answerRemainingMs by answerRemainingMsFlow.collectAsStateWithLifecycle()
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = BuzzerGreenLight.copy(alpha = 0.2f),
        border = BorderStroke(1.dp, BuzzerGreenLight)
    ) {
        Text(
            text = "${formatCountdownSeconds(answerRemainingMs)} ث",
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = BuzzerGreenLight,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun SpotlightCountdownBar(
    answerRemainingMsFlow: StateFlow<Long>,
    answerDurationMs: Long
) {
    val answerRemainingMs by answerRemainingMsFlow.collectAsStateWithLifecycle()
    LinearProgressIndicator(
        progress = { (answerRemainingMs.toFloat() / answerDurationMs.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f) },
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp)),
        color = BuzzerGreenLight,
        trackColor = Color(0x33FFFFFF)
    )
}

@Composable
private fun RefereePlayerRow(
    player: PlayerInfo,
    isSpotlight: Boolean,
    isSolo: Boolean,
    isEliminated: Boolean,
    activeTeams: List<TeamSide>,
    teamLabel: String,
    teamNameProvider: (TeamSide) -> String,
    teamSharePercent: Int?,
    onAdjustUnits: (Int) -> Unit,
    onCustomAdjust: () -> Unit,
    onMoveTeam: (TeamSide) -> Unit,
    onRemove: () -> Unit
) {
    val accent = if (isSolo) GoldAccent else TeamPalette.colorFor(player.team)
    val otherTeams = remember(activeTeams, player.team) { activeTeams.filter { it != player.team } }
    var showMoveMenu by remember { mutableStateOf(false) }

    FloatingSpaceCard(
        glowColor = when {
            isEliminated -> BuzzerRedLight
            isSpotlight -> GoldAccent
            else -> accent
        },
        cornerRadius = 16.dp
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isEliminated -> BuzzerRedLight
                                player.isManual -> GoldAccent
                                player.isConnected -> BuzzerGreenLight
                                else -> BuzzerRedLight
                            }
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = player.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isEliminated) TextSecondary else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isEliminated) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BuzzerRedLight.copy(alpha = 0.24f),
                                border = BorderStroke(1.dp, BuzzerRedGlow.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = "مستبعد",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BuzzerRedGlow,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    val pctText = if (!isSolo && teamSharePercent != null) " • ${teamSharePercent}% من الفريق" else ""
                    val prefix = if (isSolo || teamLabel.isBlank()) "" else "$teamLabel • "
                    Text(
                        text = "$prefix${player.correctCount}✓ ${player.wrongCount}✗$pctText" +
                            if (!player.isConnected && !player.isManual) " (منقطع)" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ArenaCardElevated
                ) {
                    Text(
                        text = formatScoreUnits(player.contributionUnits),
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = if (player.contributionUnits >= 0) BuzzerGreenLight else BuzzerRedGlow,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FloatingActionPill(
                    text = "+1",
                    accentColor = BuzzerGreenLight,
                    contentColor = BuzzerGreenLight,
                    height = 36.dp,
                    onClick = { onAdjustUnits(100) },
                    modifier = Modifier.weight(1f)
                )
                FloatingActionPill(
                    text = "-1",
                    accentColor = BuzzerRedGlow,
                    contentColor = BuzzerRedGlow,
                    height = 36.dp,
                    onClick = { onAdjustUnits(-100) },
                    modifier = Modifier.weight(1f)
                )
                FloatingActionPill(
                    text = "+0.5",
                    accentColor = GoldAccent,
                    contentColor = GoldAccent,
                    height = 36.dp,
                    onClick = { onAdjustUnits(50) },
                    modifier = Modifier.weight(1f)
                )
                FloatingActionPill(
                    text = "تعديل",
                    accentColor = Color(0xFF94A3B8),
                    contentColor = TextPrimary,
                    height = 36.dp,
                    onClick = onCustomAdjust,
                    modifier = Modifier.weight(1.1f)
                )
                if (!isSolo && otherTeams.isNotEmpty()) {
                    Box {
                        IconButton(
                            onClick = { showMoveMenu = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SwapHoriz,
                                contentDescription = "نقل إلى فريق آخر",
                                tint = TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showMoveMenu,
                            onDismissRequest = { showMoveMenu = false },
                            containerColor = ArenaSurface
                        ) {
                            otherTeams.forEach { target ->
                                val tColor = TeamPalette.colorFor(target)
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(9.dp)
                                                    .clip(CircleShape)
                                                    .background(tColor)
                                            )
                                            Text(
                                                text = "نقل إلى ${teamNameProvider(target)}",
                                                color = TextPrimary,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }
                                    },
                                    onClick = {
                                        showMoveMenu = false
                                        onMoveTeam(target)
                                    }
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "حذف اللاعب",
                        tint = BuzzerRedGlow,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddManualPlayerDialog(
    isSolo: Boolean,
    activeTeams: List<TeamSide>,
    teamNameProvider: (TeamSide) -> String,
    onDismiss: () -> Unit,
    onAdd: (String, TeamSide) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var team by remember(activeTeams) {
        mutableStateOf(activeTeams.firstOrNull() ?: TeamSide.entries.first())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ArenaSurface,
        title = { Text("إضافة لاعب يدوياً", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم اللاعب") },
                    singleLine = true,
                    colors = arenaTextFieldColors()
                )
                if (!isSolo) {
                    Text(
                        text = "اختر الفريق:",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        activeTeams.forEach { side ->
                            val isSelected = team == side
                            val tColor = TeamPalette.colorFor(side)
                            FilterChip(
                                selected = isSelected,
                                onClick = { team = side },
                                label = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(tColor)
                                        )
                                        Text(
                                            text = teamNameProvider(side),
                                            color = if (isSelected) tColor else TextPrimary
                                        )
                                    }
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TeamPalette.darkColorFor(side),
                                    selectedLabelColor = tColor
                                )
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onAdd(name, team) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = BuzzerGreenLight, contentColor = ArenaBg)
            ) {
                Text("إضافة")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = TextPrimary)
            }
        }
    )
}

@Composable
private fun CustomTeamUnitsDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirmUnits: (Int) -> Unit
) {
    var deltaUnits by remember { mutableIntStateOf(200) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ArenaSurface,
        title = { Text(title, color = TextPrimary) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    IconButton(
                        onClick = { deltaUnits -= 50 },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(BuzzerRedLight.copy(alpha = 0.2f))
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = "إنقاص 0.5", tint = BuzzerRedGlow)
                    }

                    Text(
                        text = formatScoreUnits(deltaUnits),
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 36.sp,
                        color = if (deltaUnits >= 0) BuzzerGreenLight else BuzzerRedGlow
                    )

                    IconButton(
                        onClick = { deltaUnits += 50 },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(BuzzerGreenLight.copy(alpha = 0.2f))
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "زيادة 0.5", tint = BuzzerGreenLight)
                    }
                }
                val presetRows = remember { listOf(listOf(-300, -200, -50), listOf(50, 200, 300)) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presetRows.forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                FloatingActionPill(
                                    text = formatScoreUnits(preset),
                                    accentColor = if (preset > 0) BuzzerGreenLight else BuzzerRedGlow,
                                    contentColor = if (preset > 0) BuzzerGreenLight else BuzzerRedGlow,
                                    height = 36.dp,
                                    onClick = { deltaUnits = preset },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (deltaUnits != 0) onConfirmUnits(deltaUnits) },
                enabled = deltaUnits != 0,
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = ArenaBg)
            ) {
                Text("تطبيق ${formatScoreUnits(deltaUnits)}")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = TextPrimary)
            }
        }
    )
}

@Composable
private fun RefereeTopTabBar(
    activeTab: RefereeTab,
    hasActiveAnswer: Boolean,
    onSelectTab: (RefereeTab) -> Unit,
    onOpenControls: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        RefereeFloatingControlTrigger(
            hasActiveAnswer = hasActiveAnswer,
            onClick = onOpenControls
        )

        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            color = ArenaSurface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, ArenaBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                RefereeTabPill(
                    label = "اللعبة",
                    icon = Icons.Filled.SportsEsports,
                    selected = activeTab == RefereeTab.GAME,
                    accent = GoldAccent,
                    onClick = { onSelectTab(RefereeTab.GAME) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("referee_tab_game")
                )
                RefereeTabPill(
                    label = "الأسئلة",
                    icon = Icons.Filled.AutoAwesome,
                    selected = activeTab == RefereeTab.QUESTIONS,
                    accent = TeamBlue,
                    onClick = { onSelectTab(RefereeTab.QUESTIONS) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("referee_tab_questions")
                )
            }
        }
    }
}

@Composable
private fun RefereeTabPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        color = if (selected) accent.copy(alpha = 0.22f) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.7f)) else null,
        modifier = modifier.height(40.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else TextSecondary,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) accent else TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PinnedRefereeControlStrip(
    matchPhase: MatchPhase,
    activeResponder: PlayerInfo?,
    spotlightPlayer: PlayerInfo?,
    expiredResponders: List<ResponderRecord>,
    nowElapsedMs: Long,
    isSolo: Boolean,
    teamNameProvider: (TeamSide) -> String,
    pointMultiplier: Int,
    canUndo: Boolean,
    answerRemainingMsFlow: StateFlow<Long>,
    onJudgeTarget: (playerId: String, playerName: String, outcome: ResponderOutcome) -> Unit,
    onNextQuestion: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isInMatch = matchPhase == MatchPhase.IN_MATCH
    val firstExpired = expiredResponders.firstOrNull()
    var preferExpiredTarget by remember(activeResponder?.id, firstExpired?.playerId) {
        mutableStateOf(activeResponder == null && firstExpired != null)
    }

    val selectedTargetId: String?
    val selectedTargetName: String?
    val selectedTargetTeam: TeamSide?
    val targetingActive: Boolean
    val targetingExpired: ResponderRecord?

    when {
        activeResponder != null && firstExpired != null && preferExpiredTarget -> {
            selectedTargetId = firstExpired.playerId
            selectedTargetName = firstExpired.playerName
            selectedTargetTeam = firstExpired.team
            targetingActive = false
            targetingExpired = firstExpired
        }
        activeResponder != null -> {
            selectedTargetId = activeResponder.id
            selectedTargetName = activeResponder.name
            selectedTargetTeam = activeResponder.team
            targetingActive = true
            targetingExpired = null
        }
        firstExpired != null -> {
            selectedTargetId = firstExpired.playerId
            selectedTargetName = firstExpired.playerName
            selectedTargetTeam = firstExpired.team
            targetingActive = false
            targetingExpired = firstExpired
        }
        spotlightPlayer != null -> {
            selectedTargetId = spotlightPlayer.id
            selectedTargetName = spotlightPlayer.name
            selectedTargetTeam = spotlightPlayer.team
            targetingActive = false
            targetingExpired = null
        }
        else -> {
            selectedTargetId = null
            selectedTargetName = null
            selectedTargetTeam = null
            targetingActive = false
            targetingExpired = null
        }
    }

    val accent = when {
        targetingExpired != null -> AmberWarning
        targetingActive -> BuzzerGreenLight
        selectedTargetTeam != null -> if (isSolo) GoldAccent else TeamPalette.colorFor(selectedTargetTeam)
        else -> ArenaBorder
    }

    Surface(
        modifier = modifier.testTag("referee_bottom_control_strip"),
        color = ArenaSurface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isInMatch && activeResponder != null && firstExpired != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val overSec = ((nowElapsedMs - firstExpired.endedAtMs).coerceAtLeast(0L)) / 1000L
                    FilterChip(
                        selected = preferExpiredTarget,
                        onClick = { preferExpiredTarget = true },
                        label = {
                            Text(
                                text = "⏱ انتهى: ${firstExpired.playerName} (+${overSec}ث)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberWarning.copy(alpha = 0.22f),
                            selectedLabelColor = AmberWarning
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !preferExpiredTarget,
                        onClick = { preferExpiredTarget = false },
                        label = {
                            Text(
                                text = "🔔 بيجاوب: ${activeResponder.name}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BuzzerGreenLight.copy(alpha = 0.22f),
                            selectedLabelColor = BuzzerGreenLight
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (selectedTargetId != null) accent else TextMuted)
                )
                val statusLabel = when {
                    !isInMatch -> "قاعة الانتظار"
                    targetingExpired != null -> {
                        val overSec = ((nowElapsedMs - targetingExpired.endedAtMs).coerceAtLeast(0L)) / 1000L
                        "⏱ ${targetingExpired.playerName} (+${overSec}ث بعد الوقت)"
                    }
                    targetingActive && activeResponder != null -> {
                        val suffix = if (isSolo) "" else " (${teamNameProvider(activeResponder.team)})"
                        "يجيب: ${activeResponder.name}$suffix"
                    }
                    spotlightPlayer != null -> {
                        val suffix = if (isSolo) "" else " (${teamNameProvider(spotlightPlayer.team)})"
                        "آخر ضغطة: ${spotlightPlayer.name}$suffix"
                    }
                    else -> "بانتظار ضغط أحد اللاعبين..."
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (targetingActive || targetingExpired != null) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        targetingExpired != null -> AmberWarning
                        targetingActive -> BuzzerGreenLight
                        else -> TextPrimary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isInMatch && activeResponder != null && !preferExpiredTarget) {
                    SpotlightCountdownBadge(answerRemainingMsFlow = answerRemainingMsFlow)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                StripActionButton(
                    label = if (pointMultiplier > 1) "صح x$pointMultiplier" else "صح",
                    icon = Icons.Filled.Check,
                    accent = BuzzerGreenLight,
                    filled = isInMatch && selectedTargetId != null,
                    enabled = isInMatch && selectedTargetId != null,
                    onClick = {
                        if (selectedTargetId != null && selectedTargetName != null) {
                            onJudgeTarget(selectedTargetId, selectedTargetName, ResponderOutcome.CORRECT)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("strip_correct_button")
                )
                StripActionButton(
                    label = if (pointMultiplier > 1) "غلط x$pointMultiplier" else "غلط",
                    icon = Icons.Filled.Close,
                    accent = BuzzerRedLight,
                    filled = isInMatch && selectedTargetId != null,
                    enabled = isInMatch && selectedTargetId != null,
                    onClick = {
                        if (selectedTargetId != null && selectedTargetName != null) {
                            onJudgeTarget(selectedTargetId, selectedTargetName, ResponderOutcome.WRONG)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("strip_wrong_button")
                )
                StripActionButton(
                    label = "تجاهل",
                    icon = Icons.Filled.Block,
                    accent = AmberWarning,
                    filled = false,
                    enabled = isInMatch && (targetingActive || targetingExpired != null),
                    onClick = {
                        if (selectedTargetId != null && selectedTargetName != null && (targetingActive || targetingExpired != null)) {
                            onJudgeTarget(selectedTargetId, selectedTargetName, ResponderOutcome.IGNORED)
                        }
                    },
                    modifier = Modifier
                        .weight(0.95f)
                        .testTag("strip_ignore_button")
                )
                StripActionButton(
                    label = "التالي",
                    icon = Icons.Filled.SkipNext,
                    accent = GoldAccent,
                    filled = false,
                    enabled = isInMatch,
                    onClick = onNextQuestion,
                    modifier = Modifier
                        .weight(0.95f)
                        .testTag("strip_next_button")
                )
                StripActionButton(
                    label = "تراجع",
                    icon = Icons.AutoMirrored.Filled.Undo,
                    accent = TeamBlue,
                    filled = false,
                    enabled = isInMatch && canUndo,
                    onClick = onUndo,
                    modifier = Modifier
                        .weight(0.95f)
                        .testTag("strip_undo_button")
                )
            }
        }
    }
}

@Composable
private fun StripActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    filled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = when {
        !enabled -> ArenaCardElevated.copy(alpha = 0.55f)
        filled -> accent
        else -> accent.copy(alpha = 0.16f)
    }
    val fg = when {
        !enabled -> TextMuted
        filled && accent == BuzzerGreenLight -> ArenaBg
        filled -> Color.White
        else -> accent
    }
    val border = if (enabled) BorderStroke(1.dp, accent.copy(alpha = 0.65f)) else BorderStroke(1.dp, ArenaBorder)

    Surface(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = border,
        modifier = modifier.height(38.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RefereeFloatingControlTrigger(
    hasActiveAnswer: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = ArenaSurface.copy(alpha = 0.88f),
        border = BorderStroke(
            width = 1.dp,
            color = if (hasActiveAnswer) BuzzerGreenLight.copy(alpha = 0.75f) else GoldAccent.copy(alpha = 0.55f)
        ),
        shadowElevation = 4.dp,
        modifier = modifier
            .height(46.dp)
            .testTag("referee_control_trigger")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Tune,
                contentDescription = "فتح لوحة تحكم الحكم",
                tint = if (hasActiveAnswer) BuzzerGreenLight else GoldAccent,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = "التحكم",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            if (hasActiveAnswer) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(BuzzerGreenLight)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RefereeControlSheetContent(
    roomName: String,
    roomCode: String,
    shareLink: String,
    connectionMode: RoomConnectionMode,
    localIp: String?,
    matchPhase: MatchPhase,
    expiryLockScope: ExpiryLockScope,
    canUndo: Boolean,
    noAnimations: Boolean,
    refereeAudioEnabled: Boolean,
    refereeAudioMuted: Boolean,
    answerSec: Int,
    targetThreshold: Int,
    historyCount: Int,
    connectedDevices: List<ConnectedDeviceInfo> = emptyList(),
    isCompactWidth: Boolean,
    onCopyRoomCode: (String) -> Unit,
    onCopyShareLink: (String) -> Unit,
    onSetExpiryLockScope: (ExpiryLockScope) -> Unit,
    onUndo: () -> Unit,
    onResetMatch: () -> Unit,
    onRequestExit: () -> Unit,
    onToggleNoAnimations: () -> Unit,
    onToggleRefereeAudio: () -> Unit,
    onToggleRefereeMute: () -> Unit,
    onOpenLiveRules: () -> Unit,
    onOpenHistory: () -> Unit,
    onNextQuestion: () -> Unit,
    onReturnToLobby: () -> Unit,
    onResyncAllDevices: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var devicesExpanded by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "الحكم • $roomName",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onCopyRoomCode(roomCode) }
                        .padding(vertical = 2.dp)
                        .testTag("header_room_code_row")
                ) {
                    Text(
                        text = "كود: ${ltr(roomCode)}",
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                        color = GoldAccent
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "نسخ الكود",
                        tint = GoldAccent,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            if (matchPhase == MatchPhase.IN_MATCH) {
                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.testTag("referee_undo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "تراجع عن آخر نقطة",
                        tint = if (canUndo) GoldAccent else TextMuted
                    )
                }
                IconButton(
                    onClick = onResetMatch,
                    modifier = Modifier.testTag("referee_reset_match_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "تصفير النقاط",
                        tint = TextPrimary
                    )
                }
            }

            IconButton(
                onClick = onRequestExit,
                modifier = Modifier.testTag("referee_exit_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                    contentDescription = "إغلاق الغرفة",
                    tint = BuzzerRedGlow
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_control_overlay_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "إغلاق القائمة",
                    tint = TextSecondary
                )
            }
        }

        if (connectionMode == RoomConnectionMode.ONLINE || localIp != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ArenaCard,
                border = BorderStroke(1.dp, ArenaBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QrCodeImage(content = shareLink, size = 84.dp)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "رابط الدخول للآيفون والمتصفح:",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Text(
                            text = shareLink,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = MonoFontFamily,
                                textDirection = TextDirection.Ltr
                            ),
                            color = GoldAccent,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onCopyShareLink(shareLink) }
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "قفل انتهاء الوقت:",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExpiryLockScope.entries.forEach { scope ->
                    val selected = expiryLockScope == scope
                    FloatingActionPill(
                        text = scope.arabicLabel,
                        accentColor = if (selected) GoldAccent else ArenaBorder,
                        containerColor = if (selected) GoldAccent.copy(alpha = 0.2f) else ArenaCardElevated,
                        contentColor = if (selected) GoldAccent else TextSecondary,
                        height = 36.dp,
                        onClick = { onSetExpiryLockScope(scope) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("expiry_scope_${scope.name}")
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NoAnimationsToggleChip(
                enabled = noAnimations,
                onToggle = onToggleNoAnimations,
                compact = isCompactWidth,
                modifier = Modifier.testTag("no_animations_toggle")
            )

            FloatingActionPill(
                text = if (refereeAudioEnabled) "صوت الحكم" else "الحكم صامت",
                accentColor = if (refereeAudioEnabled && !refereeAudioMuted) GoldAccent else Color(0xFF94A3B8),
                containerColor = if (refereeAudioEnabled && !refereeAudioMuted) GoldAccent.copy(alpha = 0.2f) else ArenaCardElevated,
                contentColor = if (refereeAudioEnabled && !refereeAudioMuted) GoldAccent else TextSecondary,
                height = 36.dp,
                onClick = onToggleRefereeAudio,
                modifier = Modifier.testTag("referee_audio_toggle"),
                leadingIcon = {
                    Icon(
                        imageVector = if (refereeAudioEnabled && !refereeAudioMuted) {
                            Icons.AutoMirrored.Filled.VolumeUp
                        } else {
                            Icons.AutoMirrored.Filled.VolumeOff
                        },
                        contentDescription = "تفعيل أو إيقاف صوت جرس الحكم",
                        tint = if (refereeAudioEnabled && !refereeAudioMuted) GoldAccent else TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            )

            if (refereeAudioEnabled) {
                FloatingActionPill(
                    text = if (refereeAudioMuted) "إلغاء الكتم" else "كتم",
                    accentColor = if (refereeAudioMuted) BuzzerRedGlow else Color(0xFF94A3B8),
                    containerColor = if (refereeAudioMuted) BuzzerRedLight.copy(alpha = 0.2f) else ArenaCardElevated,
                    contentColor = if (refereeAudioMuted) BuzzerRedGlow else TextSecondary,
                    height = 36.dp,
                    onClick = onToggleRefereeMute,
                    modifier = Modifier.testTag("referee_mute_toggle")
                )
            }

            if (matchPhase == MatchPhase.IN_MATCH) {
                FloatingActionPill(
                    text = "السؤال التالي",
                    accentColor = BuzzerGreenLight,
                    containerColor = BuzzerGreenLight.copy(alpha = 0.22f),
                    contentColor = BuzzerGreenLight,
                    height = 36.dp,
                    onClick = onNextQuestion,
                    modifier = Modifier.testTag("next_question_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = null,
                            tint = BuzzerGreenLight,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )

                FloatingActionPill(
                    text = "قاعة الانتظار",
                    accentColor = Color(0xFF94A3B8),
                    containerColor = ArenaCardElevated,
                    contentColor = TextSecondary,
                    height = 36.dp,
                    onClick = onReturnToLobby,
                    modifier = Modifier.testTag("return_to_lobby_button")
                )
            }

            FloatingActionPill(
                text = "القواعد (${answerSec}ث / ±$targetThreshold)",
                accentColor = GoldAccent,
                containerColor = GoldAccent.copy(alpha = 0.16f),
                contentColor = GoldAccent,
                height = 36.dp,
                onClick = onOpenLiveRules,
                modifier = Modifier.testTag("edit_live_rules_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Timer,
                        contentDescription = "تعديل وقت الإجابة ونقاط الفوز",
                        tint = GoldAccent,
                        modifier = Modifier.size(15.dp)
                    )
                }
            )

            FloatingActionPill(
                text = "السجل ($historyCount)",
                accentColor = GoldAccent,
                containerColor = ArenaCardElevated,
                contentColor = TextPrimary,
                height = 36.dp,
                onClick = onOpenHistory,
                modifier = Modifier.testTag("referee_match_history_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.EmojiEvents,
                        contentDescription = "سجل المباريات",
                        tint = GoldAccent,
                        modifier = Modifier.size(15.dp)
                    )
                }
            )
        }

        RefereeDevicesCollapsibleSection(
            devices = connectedDevices,
            expanded = devicesExpanded,
            onToggleExpanded = { devicesExpanded = !devicesExpanded },
            onResyncAll = onResyncAllDevices
        )

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
internal fun RefereeDevicesCollapsibleSection(
    devices: List<ConnectedDeviceInfo>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onResyncAll: () -> Unit
) {
    val laggingCount = devices.count { it.isBehind || it.isStale }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ArenaCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (laggingCount > 0) AmberWarning.copy(alpha = 0.65f) else ArenaBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .testTag("referee_devices_section_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Devices,
                    contentDescription = "الأجهزة",
                    tint = if (laggingCount > 0) AmberWarning else GoldAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "الأجهزة",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ArenaCardElevated,
                    border = BorderStroke(1.dp, ArenaBorder)
                ) {
                    Text(
                        text = ltr("${devices.size}"),
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (laggingCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = AmberWarning.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = "${ltr("$laggingCount")} متأخر",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = AmberWarning,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "طي قائمة الأجهزة" else "عرض قائمة الأجهزة",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FloatingActionPill(
                        text = "إعادة مزامنة الكل",
                        accentColor = GoldAccent,
                        containerColor = GoldAccent.copy(alpha = 0.16f),
                        contentColor = GoldAccent,
                        height = 48.dp,
                        onClick = onResyncAll,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("referee_resync_all_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Sync,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )

                    if (devices.isEmpty()) {
                        Text(
                            text = "لا توجد أجهزة متصلة حالياً",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        devices.forEach { device ->
                            val isLate = device.isBehind || device.isStale
                            val ageSec = (device.lastSeenAgeMs / 1000L).coerceAtLeast(0L)
                            val pingLabel = device.pingMs?.let { ltr("$it ms") } ?: "--"
                            val ageLabel = "منذ ${ltr("$ageSec")} ث"
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ArenaCardElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (isLate) BuzzerRedGlow.copy(alpha = 0.65f) else ArenaBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("device_row_${device.playerId}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(TeamPalette.colorFor(device.team))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = device.playerName,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${device.transport} • آخر ظهور $ageLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isLate) AmberWarning else TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (isLate) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = BuzzerRedGlow.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, BuzzerRedGlow.copy(alpha = 0.7f)),
                                            modifier = Modifier.testTag("device_late_badge_${device.playerId}")
                                        ) {
                                            Text(
                                                text = "متأخر",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = BuzzerRedGlow,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = BuzzerGreenLight.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, BuzzerGreenLight.copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = pingLabel,
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BuzzerGreenLight,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveMatchRulesDialog(
    initialAnswerSec: Int,
    initialCooldownSec: Int,
    initialTargetThreshold: Int,
    initialFairness: FairnessConfig,
    onDismiss: () -> Unit,
    onApply: (answerSec: Int, cooldownSec: Int, targetThreshold: Int, fairness: FairnessConfig) -> Unit
) {
    var answerSec by remember { mutableIntStateOf(initialAnswerSec) }
    var cooldownSec by remember { mutableIntStateOf(initialCooldownSec) }
    var targetThreshold by remember { mutableIntStateOf(initialTargetThreshold) }
    var fairnessEnabled by remember { mutableStateOf(initialFairness.enabled) }
    var windowMs by remember { mutableStateOf(initialFairness.windowMs) }
    var tieMs by remember { mutableStateOf(initialFairness.tieMs) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ArenaSurface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Timer, contentDescription = null, tint = GoldAccent)
                Text("تعديل قواعد المباراة فوراً", color = TextPrimary)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "يسري التعديل فوراً على السؤال التالي وحساب حد الفوز دون إغلاق الغرفة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("وقت الإجابة (ثواني):", style = MaterialTheme.typography.labelMedium, color = BuzzerGreenLight)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        listOf(3, 5, 7, 10, 15).forEach { sec ->
                            val selected = answerSec == sec
                            FloatingActionPill(
                                text = "${sec}ث",
                                accentColor = if (selected) BuzzerGreenLight else ArenaBorder,
                                containerColor = if (selected) BuzzerGreenLight.copy(alpha = 0.24f) else ArenaCardElevated,
                                contentColor = if (selected) BuzzerGreenLight else TextSecondary,
                                height = 36.dp,
                                onClick = { answerSec = sec },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("وقت الانتظار بعد الخطأ / انتهاء الوقت:", style = MaterialTheme.typography.labelMedium, color = BuzzerRedGlow)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        listOf(1, 2, 3, 5).forEach { sec ->
                            val selected = cooldownSec == sec
                            FloatingActionPill(
                                text = "${sec}ث",
                                accentColor = if (selected) BuzzerRedLight else ArenaBorder,
                                containerColor = if (selected) BuzzerRedLight.copy(alpha = 0.24f) else ArenaCardElevated,
                                contentColor = if (selected) BuzzerRedGlow else TextSecondary,
                                height = 36.dp,
                                onClick = { cooldownSec = sec },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("نقاط الفوز والخسارة (±$targetThreshold):", style = MaterialTheme.typography.labelMedium, color = GoldAccent)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        listOf(5, 10, 15, 20, 30).forEach { pts ->
                            val selected = targetThreshold == pts
                            FloatingActionPill(
                                text = "±$pts",
                                accentColor = if (selected) GoldAccent else ArenaBorder,
                                containerColor = if (selected) GoldAccent.copy(alpha = 0.24f) else ArenaCardElevated,
                                contentColor = if (selected) GoldAccent else TextSecondary,
                                height = 36.dp,
                                onClick = { targetThreshold = pts },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        IconButton(
                            onClick = { if (targetThreshold > 5) targetThreshold -= 1 },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "إنقاص حد الفوز", tint = BuzzerRedGlow)
                        }
                        Text(
                            text = "±$targetThreshold نقطة",
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = GoldAccent,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        IconButton(
                            onClick = { if (targetThreshold < 50) targetThreshold += 1 },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "زيادة حد الفوز", tint = BuzzerGreenLight)
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("نافذة العدالة للضغط (ملي ثانية):", style = MaterialTheme.typography.labelMedium, color = GoldAccent)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        listOf(20L, 40L, 60L, 100L).forEach { w ->
                            val selected = windowMs == w
                            FloatingActionPill(
                                text = "${w}ms",
                                accentColor = if (selected) GoldAccent else ArenaBorder,
                                containerColor = if (selected) GoldAccent.copy(alpha = 0.24f) else ArenaCardElevated,
                                contentColor = if (selected) GoldAccent else TextSecondary,
                                height = 36.dp,
                                onClick = { windowMs = w },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(answerSec, cooldownSec, targetThreshold, FairnessConfig(windowMs = windowMs, tieMs = tieMs, enabled = fairnessEnabled)) },
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = ArenaBg),
                modifier = Modifier.testTag("apply_live_rules_button")
            ) {
                Text("حفظ التعديل")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = TextPrimary)
            }
        }
    )
}

@Composable
private fun TechTieDialog(
    techTie: List<String>,
    players: List<PlayerInfo>,
    onDismiss: () -> Unit,
    onResolveRandom: () -> Unit,
    onResolvePlayer: (String) -> Unit,
    onReopen: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ArenaSurface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Bolt, contentDescription = null, tint = GoldAccent)
                Text("تعادل تقني في الضغط (ملي ثانية)", color = TextPrimary)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "ضغط عدة لاعبين في نفس الملي ثانية. اختر الفائز أو اطلب قرعة عشوائية أو أعد السؤال:",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(techTie) { pid ->
                        val p = players.find { it.id == pid }
                        if (p != null) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onResolvePlayer(pid) },
                                shape = RoundedCornerShape(12.dp),
                                color = ArenaCardElevated,
                                border = BorderStroke(1.dp, GoldAccent)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = p.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    Text(text = "اختر للفوز", style = MaterialTheme.typography.labelSmall, color = GoldAccent)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onResolveRandom,
                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = ArenaBg)
                ) {
                    Text("قرعة عشوائية")
                }
                Button(
                    onClick = onReopen,
                    colors = ButtonDefaults.buttonColors(containerColor = ArenaCardElevated, contentColor = BuzzerRedGlow)
                ) {
                    Text("إعادة السؤال")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = TextPrimary)
            }
        }
    )
}
