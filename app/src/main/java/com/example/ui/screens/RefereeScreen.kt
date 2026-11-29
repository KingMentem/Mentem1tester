package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.BuzzAttempt
import com.example.model.BuzzerGateMode
import com.example.model.PlayerInfo
import com.example.model.ScoreMath
import com.example.model.TeamSide
import com.example.network.RoomCodeUtil
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.FloatingSpaceCard
import com.example.ui.components.GameOverBannerCard
import com.example.ui.components.ScoreProgressMeter
import com.example.ui.components.SpaceCosmosBackground
import com.example.ui.components.formatCountdownSeconds
import com.example.ui.components.formatScoreUnits
import com.example.ui.theme.ArenaBg
import com.example.ui.theme.ArenaBorder
import com.example.ui.theme.ArenaCardElevated
import com.example.ui.theme.ArenaSurface
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.BuzzerRedGlow
import com.example.ui.theme.BuzzerRedLight
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeamBlue
import com.example.ui.theme.TeamBlueDark
import com.example.ui.theme.TeamRed
import com.example.ui.theme.TeamRedDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.QuizViewModel
import kotlin.math.abs

private enum class RosterFilter { ALL, RED, BLUE }

@Composable
fun RefereeScreen(
    viewModel: QuizViewModel,
    onCloseRoom: () -> Unit
) {
    val state by viewModel.hostGameState.collectAsStateWithLifecycle()
    val localIp by viewModel.hostLocalIp.collectAsStateWithLifecycle()
    val port by viewModel.hostPort.collectAsStateWithLifecycle()
    val webPort by viewModel.hostWebPort.collectAsStateWithLifecycle()

    var rosterFilter by remember { mutableStateOf(RosterFilter.ALL) }
    var sortByContribution by remember { mutableStateOf(true) }
    var showAiSplitBrowser by remember { mutableStateOf(false) }
    var showAddPlayerDialog by remember { mutableStateOf(false) }
    var showSplitPointsDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var customPointsPlayer by remember { mutableStateOf<PlayerInfo?>(null) }
    var customTeamOnly by remember { mutableStateOf<TeamSide?>(null) }

    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    BackHandler {
        if (showAiSplitBrowser) {
            showAiSplitBrowser = false
        } else {
            showExitDialog = true
        }
    }

    val roomCode = remember(localIp) { localIp?.let { RoomCodeUtil.ipToRoomCode(it) } }
    val webJoinUrl = remember(localIp, webPort) {
        localIp?.let { "http://$it:$webPort" }
    }
    val responderId = state.activeResponderId ?: state.lastResponderId
    val spotlightPlayer = state.players.find { it.id == responderId }

    val filteredPlayers = remember(state.players, rosterFilter, sortByContribution) {
        val base = when (rosterFilter) {
            RosterFilter.ALL -> state.players
            RosterFilter.RED -> state.players.filter { it.team == TeamSide.RED }
            RosterFilter.BLUE -> state.players.filter { it.team == TeamSide.BLUE }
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

    fun copyUrlToClipboard(url: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("QuizBuzzer Link", url))
        Toast.makeText(context, "تم نسخ رابط الآيفون والمتصفح!", Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        SpaceCosmosBackground {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 1. Compact Floating Referee Top Header
                    FloatingSpaceCard(
                        glowColor = GoldAccent,
                        cornerRadius = 18.dp,
                        floatAmplitudeDp = 1.6f,
                        floatPhaseOffset = 0f,
                        enableTilt = false
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "الحكم • ${state.roomName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        if (roomCode != null) append("كود: $roomCode ")
                                        if (localIp != null) append("($localIp:$port)")
                                    }.ifBlank { "الشبكة المحلية" },
                                    fontFamily = MonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GoldAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            FloatingActionPill(
                                text = if (showAiSplitBrowser) "إخفاء جوجل" else "جوجل AI",
                                accentColor = if (showAiSplitBrowser) BuzzerGreenLight else TeamBlue,
                                containerColor = if (showAiSplitBrowser) BuzzerGreenLight.copy(alpha = 0.24f) else TeamBlue.copy(alpha = 0.2f),
                                contentColor = if (showAiSplitBrowser) BuzzerGreenLight else TeamBlue,
                                height = 34.dp,
                                onClick = { showAiSplitBrowser = !showAiSplitBrowser },
                                modifier = Modifier.testTag("toggle_ai_browser_button"),
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = "أسئلة جوجل AI Mode",
                                        tint = if (showAiSplitBrowser) BuzzerGreenLight else TeamBlue,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            )

                            IconButton(
                                onClick = { viewModel.undoLastScore() },
                                enabled = state.recentHistory.isNotEmpty(),
                                modifier = Modifier.testTag("referee_undo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = "تراجع عن آخر نقطة",
                                    tint = if (state.recentHistory.isNotEmpty()) GoldAccent else TextMuted
                                )
                            }
                            IconButton(
                                onClick = { viewModel.resetMatch() },
                                modifier = Modifier.testTag("referee_reset_match_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "تصفير النقاط",
                                    tint = TextPrimary
                                )
                            }
                            IconButton(
                                onClick = { showExitDialog = true },
                                modifier = Modifier.testTag("referee_exit_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = "إغلاق الغرفة",
                                    tint = BuzzerRedGlow
                                )
                            }
                        }
                    }

                    // 2. Embedded Google Search AI Mode Pane when split mode is active
                    if (showAiSplitBrowser) {
                        GoogleAiQuestionsPane(
                            modifier = Modifier.weight(1.05f)
                        )
                    }

                    // 3. Referee Console Scrollable Area (Full height normally, bottom half during AI Mode)
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(if (showAiSplitBrowser) 0.95f else 1f),
                        contentPadding = PaddingValues(bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Live HUD: Leader, Live MVP, Unassigned pool & iPhone Web Link
                        if (!showAiSplitBrowser) {
                            item {
                                LiveAnalyticsHudCard(
                                    state = state,
                                    webJoinUrl = webJoinUrl,
                                    onCopyWebUrl = { copyUrlToClipboard(it) }
                                )
                            }
                        }

                        if (state.resultStatus.isGameOver) {
                            item {
                                GameOverBannerCard(
                                    snapshot = state,
                                    isReferee = true,
                                    onPlayAgain = { viewModel.resetMatch() }
                                )
                            }
                        }

                        // Side-by-side Team Scoreboards with +/- controls
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RefereeTeamScoreCard(
                                    teamName = state.teamRedName,
                                    scoreUnits = state.teamRedScoreUnits,
                                    unassignedUnits = state.unassignedTeamUnits(TeamSide.RED),
                                    side = TeamSide.RED,
                                    targetThreshold = state.targetThreshold,
                                    floatPhaseOffset = 0.4f,
                                    onAdjust = { deltaPts -> viewModel.adjustTeamScoreOnly(TeamSide.RED, deltaPts) },
                                    onCustomAdjust = { customTeamOnly = TeamSide.RED },
                                    modifier = Modifier.weight(1f)
                                )
                                RefereeTeamScoreCard(
                                    teamName = state.teamBlueName,
                                    scoreUnits = state.teamBlueScoreUnits,
                                    unassignedUnits = state.unassignedTeamUnits(TeamSide.BLUE),
                                    side = TeamSide.BLUE,
                                    targetThreshold = state.targetThreshold,
                                    floatPhaseOffset = 2.1f,
                                    onAdjust = { deltaPts -> viewModel.adjustTeamScoreOnly(TeamSide.BLUE, deltaPts) },
                                    onCustomAdjust = { customTeamOnly = TeamSide.BLUE },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // 4 Direct Buzzer Gate Buttons + Auto-Lock Switch
                        item {
                            BuzzerGateControlCard(
                                gateMode = state.gateMode,
                                autoLockAfterTurn = state.autoLockAfterTurn,
                                redName = state.teamRedName,
                                blueName = state.teamBlueName,
                                onSelectGate = { mode -> viewModel.setGateMode(mode) },
                                onToggleAutoLock = { enabled -> viewModel.setAutoLockAfterTurn(enabled) }
                            )
                        }

                        // Active / Last Responder Spotlight + Millisecond Buzz Order + Split Point button
                        item {
                            SpotlightJudgeCard(
                                spotlightPlayer = spotlightPlayer,
                                isCurrentlyAnswering = state.activeResponderId != null,
                                answerRemainingMs = state.answerRemainingMs,
                                answerDurationMs = state.answerDurationMs,
                                teamRedName = state.teamRedName,
                                teamBlueName = state.teamBlueName,
                                buzzOrder = state.buzzOrder,
                                onJudgePlayerUnits = { pid, deltaUnits ->
                                    viewModel.judgePlayerAndTeamUnits(pid, deltaUnits)
                                },
                                onCustomJudge = { p -> customPointsPlayer = p },
                                onOpenSplitDialog = { showSplitPointsDialog = true },
                                onLockOutTeamForSteal = { team -> viewModel.lockOutTeamForSteal(team) }
                            )
                        }

                        // Players Header + Split Points + Add Manual Player
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "اللاعبون (${state.players.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                FloatingActionPill(
                                    text = "تقسيم نقطة",
                                    accentColor = GoldAccent,
                                    height = 36.dp,
                                    onClick = { showSplitPointsDialog = true },
                                    modifier = Modifier.testTag("open_split_points_button"),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.CallSplit,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = GoldAccent
                                        )
                                    }
                                )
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

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = rosterFilter == RosterFilter.ALL,
                                    onClick = { rosterFilter = RosterFilter.ALL },
                                    label = { Text("الكل (${state.players.size})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ArenaCardElevated,
                                        selectedLabelColor = TextPrimary
                                    )
                                )
                                FilterChip(
                                    selected = rosterFilter == RosterFilter.RED,
                                    onClick = { rosterFilter = RosterFilter.RED },
                                    label = { Text("${state.teamRedName.take(8)} (${state.players.count { it.team == TeamSide.RED }})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = TeamRedDark,
                                        selectedLabelColor = TeamRed
                                    )
                                )
                                FilterChip(
                                    selected = rosterFilter == RosterFilter.BLUE,
                                    onClick = { rosterFilter = RosterFilter.BLUE },
                                    label = { Text("${state.teamBlueName.take(8)} (${state.players.count { it.team == TeamSide.BLUE }})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = TeamBlueDark,
                                        selectedLabelColor = TeamBlue
                                    )
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                FilterChip(
                                    selected = sortByContribution,
                                    onClick = { sortByContribution = !sortByContribution },
                                    label = { Text(if (sortByContribution) "الأعلى" else "الدخول") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = GoldAccent.copy(alpha = 0.2f),
                                        selectedLabelColor = GoldAccent
                                    )
                                )
                            }
                        }

                        // Player Roster Rows
                        if (filteredPlayers.isEmpty()) {
                            item {
                                FloatingSpaceCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    glowColor = TeamBlue,
                                    floatAmplitudeDp = 2.0f,
                                    floatPhaseOffset = 1.3f
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "بانتظار دخول اللاعبين إلى الغرفة...",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "أندرويد: كود الغرفة • آيفون/أي جهاز: افتح الرابط أعلاه في Safari أو أضف لاعبين يدوياً.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        } else {
                            itemsIndexed(filteredPlayers, key = { _, p -> p.id }) { idx, player ->
                                val teamScoreUnits = state.teamScoreUnits(player.team)
                                val sharePct = if (teamScoreUnits > 0 && player.contributionUnits > 0) {
                                    ((player.contributionUnits * 100) / teamScoreUnits).coerceIn(0, 100)
                                } else null

                                RefereePlayerRow(
                                    player = player,
                                    isSpotlight = player.id == responderId,
                                    teamLabel = if (player.team == TeamSide.RED) state.teamRedName else state.teamBlueName,
                                    teamSharePercent = sharePct,
                                    floatPhaseOffset = (idx % 5) * 0.9f,
                                    onAdjustUnits = { deltaUnits ->
                                        viewModel.judgePlayerAndTeamUnits(player.id, deltaUnits)
                                    },
                                    onCustomAdjust = { customPointsPlayer = player },
                                    onSwapTeam = { viewModel.movePlayerTeam(player.id, player.team.opposite()) },
                                    onRemove = { viewModel.removePlayer(player.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddPlayerDialog) {
        AddManualPlayerDialog(
            redName = state.teamRedName,
            blueName = state.teamBlueName,
            onDismiss = { showAddPlayerDialog = false },
            onAdd = { name, team ->
                viewModel.addManualPlayer(name, team)
                showAddPlayerDialog = false
            }
        )
    }

    if (showSplitPointsDialog) {
        SplitPointsDialog(
            state = state,
            initialTeam = spotlightPlayer?.team ?: TeamSide.RED,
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

    customPointsPlayer?.let { target ->
        PlayerCustomUnitsDialog(
            player = target,
            teamScoreUnits = state.teamScoreUnits(target.team),
            unassignedTeamUnits = state.unassignedTeamUnits(target.team),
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
        val tName = if (team == TeamSide.RED) state.teamRedName else state.teamBlueName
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
}

@Composable
private fun RefereeTeamScoreCard(
    teamName: String,
    scoreUnits: Int,
    unassignedUnits: Int,
    side: TeamSide,
    targetThreshold: Int,
    floatPhaseOffset: Float,
    onAdjust: (Int) -> Unit,
    onCustomAdjust: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (side == TeamSide.RED) TeamRed else TeamBlue
    val container = if (side == TeamSide.RED) Color(0xC2300E1B) else Color(0xC20D2240)
    val thresholdUnits = targetThreshold * ScoreMath.SCALE

    FloatingSpaceCard(
        modifier = modifier,
        glowColor = accent,
        containerColor = container,
        cornerRadius = 20.dp,
        floatAmplitudeDp = 2.6f,
        floatPhaseOffset = floatPhaseOffset,
        enableTilt = false
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = teamName,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatScoreUnits(scoreUnits),
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                color = when {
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
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FloatingActionPill(
                    text = "-1",
                    accentColor = BuzzerRedGlow,
                    contentColor = BuzzerRedGlow,
                    height = 38.dp,
                    onClick = { onAdjust(-1) },
                    modifier = Modifier.weight(1f)
                )
                FloatingActionPill(
                    text = "+1",
                    accentColor = BuzzerGreenLight,
                    contentColor = BuzzerGreenLight,
                    height = 38.dp,
                    onClick = { onAdjust(1) },
                    modifier = Modifier.weight(1f)
                )
                FloatingActionPill(
                    text = "+/-",
                    accentColor = Color(0xFF94A3B8),
                    contentColor = TextPrimary,
                    height = 38.dp,
                    onClick = onCustomAdjust,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SpotlightJudgeCard(
    spotlightPlayer: PlayerInfo?,
    isCurrentlyAnswering: Boolean,
    answerRemainingMs: Long,
    answerDurationMs: Long,
    teamRedName: String,
    teamBlueName: String,
    buzzOrder: List<BuzzAttempt>,
    onJudgePlayerUnits: (String, Int) -> Unit,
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
        cornerRadius = 20.dp,
        floatAmplitudeDp = 2.6f,
        floatPhaseOffset = 1.2f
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
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isCurrentlyAnswering) "يجيب الآن!" else "آخر من ضغط الجرس",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isCurrentlyAnswering) BuzzerGreenLight else TextPrimary
                    )
                }

                FloatingActionPill(
                    text = "تقسيم نقطة",
                    accentColor = GoldAccent,
                    contentColor = GoldAccent,
                    height = 32.dp,
                    onClick = onOpenSplitDialog,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.CallSplit,
                            contentDescription = null,
                            tint = GoldAccent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (spotlightPlayer == null) {
                Text(
                    text = "بانتظار ضغط أحد اللاعبين على الجرس...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            } else {
                val teamAccent = if (spotlightPlayer.team == TeamSide.RED) TeamRed else TeamBlue
                val teamName = if (spotlightPlayer.team == TeamSide.RED) teamRedName else teamBlueName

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
                            text = "$teamName • مساهماته: ${formatScoreUnits(spotlightPlayer.contributionUnits)} (${spotlightPlayer.correctCount}✓ ${spotlightPlayer.wrongCount}✗)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = teamAccent
                        )
                    }

                    if (isCurrentlyAnswering) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BuzzerGreenLight.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, BuzzerGreenLight)
                        ) {
                            Text(
                                text = "${formatCountdownSeconds(answerRemainingMs)} ث",
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = BuzzerGreenLight,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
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

                // Millisecond Buzz Reaction Order
                if (buzzOrder.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x6610192D),
                        border = BorderStroke(1.dp, ArenaBorder.copy(alpha = 0.7f))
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
                                val attemptTeamColor = if (attempt.team == TeamSide.RED) TeamRed else TeamBlue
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
                                        text = if (attempt.deltaMs == 0L) "الأول • 0 ms" else "+${attempt.deltaMs} ms",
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FloatingActionPill(
                        text = "صح (+1)",
                        accentColor = BuzzerGreenLight,
                        containerColor = BuzzerGreenLight,
                        contentColor = ArenaBg,
                        height = 46.dp,
                        onClick = { onJudgePlayerUnits(spotlightPlayer.id, 100) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("spotlight_plus_one"),
                        leadingIcon = {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = ArenaBg, modifier = Modifier.size(18.dp))
                        }
                    )
                    FloatingActionPill(
                        text = "خطأ (-1)",
                        accentColor = BuzzerRedLight,
                        containerColor = BuzzerRedLight,
                        contentColor = Color.White,
                        height = 46.dp,
                        onClick = { onJudgePlayerUnits(spotlightPlayer.id, -100) },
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(50, -50, 200, -200).forEach { deltaUnits ->
                        val isPos = deltaUnits > 0
                        FloatingActionPill(
                            text = formatScoreUnits(deltaUnits),
                            accentColor = if (isPos) BuzzerGreenLight else BuzzerRedGlow,
                            contentColor = if (isPos) BuzzerGreenLight else BuzzerRedGlow,
                            height = 38.dp,
                            onClick = { onJudgePlayerUnits(spotlightPlayer.id, deltaUnits) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    FloatingActionPill(
                        text = "مخصص",
                        accentColor = GoldAccent,
                        contentColor = TextPrimary,
                        height = 38.dp,
                        onClick = { onCustomJudge(spotlightPlayer) },
                        modifier = Modifier.weight(1.1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                val oppositeTeamName = if (spotlightPlayer.team == TeamSide.RED) teamBlueName else teamRedName
                FloatingActionPill(
                    text = "قفل على $teamName • فتح سرقة لـ $oppositeTeamName",
                    accentColor = GoldAccent,
                    containerColor = GoldAccent.copy(alpha = 0.16f),
                    contentColor = GoldAccent,
                    height = 38.dp,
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

@Composable
private fun RefereePlayerRow(
    player: PlayerInfo,
    isSpotlight: Boolean,
    teamLabel: String,
    teamSharePercent: Int?,
    floatPhaseOffset: Float,
    onAdjustUnits: (Int) -> Unit,
    onCustomAdjust: () -> Unit,
    onSwapTeam: () -> Unit,
    onRemove: () -> Unit
) {
    val accent = if (player.team == TeamSide.RED) TeamRed else TeamBlue
    FloatingSpaceCard(
        glowColor = if (isSpotlight) GoldAccent else accent,
        cornerRadius = 18.dp,
        floatAmplitudeDp = 2.0f,
        floatPhaseOffset = floatPhaseOffset,
        enableTilt = false
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                player.isManual -> GoldAccent
                                player.isConnected -> BuzzerGreenLight
                                else -> BuzzerRedLight
                            }
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = player.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val pctText = if (teamSharePercent != null) " • ${teamSharePercent}% من الفريق" else ""
                    Text(
                        text = "$teamLabel • ${player.correctCount}✓ ${player.wrongCount}✗$pctText" +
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
                        fontSize = 16.sp,
                        color = if (player.contributionUnits >= 0) BuzzerGreenLight else BuzzerRedGlow,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onSwapTeam) {
                    Icon(
                        imageVector = Icons.Filled.SwapHoriz,
                        contentDescription = "نقل للفريق الآخر",
                        tint = TextSecondary
                    )
                }
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "حذف اللاعب",
                        tint = BuzzerRedGlow
                    )
                }
            }
        }
    }
}

@Composable
private fun AddManualPlayerDialog(
    redName: String,
    blueName: String,
    onDismiss: () -> Unit,
    onAdd: (String, TeamSide) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var team by remember { mutableStateOf(TeamSide.RED) }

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = team == TeamSide.RED,
                        onClick = { team = TeamSide.RED },
                        label = { Text(redName) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = team == TeamSide.BLUE,
                        onClick = { team = TeamSide.BLUE },
                        label = { Text(blueName) },
                        modifier = Modifier.weight(1f)
                    )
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
                modifier = Modifier.fillMaxWidth()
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
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(-300, -200, -50, 50, 200, 300).forEach { preset ->
                        FloatingActionPill(
                            text = formatScoreUnits(preset),
                            accentColor = if (preset > 0) BuzzerGreenLight else BuzzerRedGlow,
                            contentColor = if (preset > 0) BuzzerGreenLight else BuzzerRedGlow,
                            height = 38.dp,
                            onClick = { deltaUnits = preset },
                            modifier = Modifier.weight(1f)
                        )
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
