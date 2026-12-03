package com.example.ui.screens

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.BuzzerGateMode
import com.example.model.BuzzerSoundStyle
import com.example.model.GameConstants
import com.example.model.GameMode
import com.example.model.MatchPhase
import com.example.model.TeamSide
import com.example.network.ConnectionStatus
import com.example.network.PlayerConnectionHealth
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.FloatingSpaceCard
import com.example.ui.components.GameOverBannerCard
import com.example.ui.components.HalfScreenBuzzerPad
import com.example.ui.components.NoAnimationsToggleChip
import com.example.ui.components.SpaceCosmosBackground
import com.example.ui.components.formatScoreUnits
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ArenaBorder
import com.example.ui.theme.ArenaCard
import com.example.ui.theme.ArenaCardElevated
import com.example.ui.theme.ArenaSurface
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.BuzzerRedGlow
import com.example.ui.theme.BuzzerRedLight
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeamPalette
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.ltr
import com.example.viewmodel.QuizViewModel
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerBuzzerScreen(
    viewModel: QuizViewModel,
    onExitRoom: () -> Unit
) {
    val gameState by viewModel.clientGameState.collectAsStateWithLifecycle()
    val displayState by viewModel.playerDisplay.collectAsStateWithLifecycle()
    val status by viewModel.clientStatus.collectAsStateWithLifecycle()
    val errorMsg by viewModel.clientError.collectAsStateWithLifecycle()
    val isVolumeLow by viewModel.isDeviceVolumeLow.collectAsStateWithLifecycle()
    val selectedSoundStyle by viewModel.selectedSoundStyle.collectAsStateWithLifecycle()
    val noAnimations by viewModel.noAnimations.collectAsStateWithLifecycle()
    val bestRttMs by viewModel.clientBestRttMs.collectAsStateWithLifecycle()
    val measuredPingMs by viewModel.clientMeasuredPingMs.collectAsStateWithLifecycle()
    val connectionHealth by viewModel.clientConnectionHealth.collectAsStateWithLifecycle()
    val isHostOffline by viewModel.clientIsHostOffline.collectAsStateWithLifecycle()
    val pressIgnoredEvent by viewModel.clientPressIgnoredEvent.collectAsStateWithLifecycle()

    var showLeaveDialog by remember { mutableStateOf(false) }
    var showLeaderboardDialog by remember { mutableStateOf(false) }
    var showSoundDialog by remember { mutableStateOf(false) }
    var hasPendingBuzz by remember { mutableStateOf(false) }
    var showPressIgnoredBanner by remember { mutableStateOf(false) }
    var resumeGuardUntilMs by remember { mutableLongStateOf(0L) }
    var isResumeGuardActive by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeGuardUntilMs = SystemClock.elapsedRealtime() + GameConstants.RESUME_BUZZ_GUARD_MS
                isResumeGuardActive = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(resumeGuardUntilMs) {
        if (resumeGuardUntilMs > 0L) {
            val rem = (resumeGuardUntilMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (rem > 0L) delay(rem)
            isResumeGuardActive = false
        }
    }

    LaunchedEffect(pressIgnoredEvent) {
        if (pressIgnoredEvent > 0L) {
            hasPendingBuzz = false
            showPressIgnoredBanner = true
            delay(2_500L)
            showPressIgnoredBanner = false
        }
    }

    LaunchedEffect(gameState.activeResponderId, gameState.seq, gameState.techTie) {
        hasPendingBuzz = false
    }

    BackHandler { showLeaveDialog = true }

    val me = gameState.players.find { it.id == viewModel.localPlayerId }
    val myTeam = me?.team
    val isSolo = gameState.mode == GameMode.SOLO
    val activeTeams = remember(gameState.teamCount, isSolo) {
        if (isSolo) emptyList() else gameState.activeTeams()
    }
    val rankedPlayers = remember(gameState.players) { gameState.rankedPlayers() }
    val myRank = remember(rankedPlayers, viewModel.localPlayerId) {
        val idx = rankedPlayers.indexOfFirst { it.id == viewModel.localPlayerId }
        if (idx >= 0) idx + 1 else 0
    }
    val isMeEliminated = remember(gameState, viewModel.localPlayerId) {
        gameState.isPlayerEliminated(viewModel.localPlayerId)
    }

    val syncBadgeColor = when (viewModel.clientSyncQuality) {
        "good" -> BuzzerGreenLight
        "ok" -> AmberWarning
        else -> BuzzerRedGlow
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        SpaceCosmosBackground {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                val isWide = maxWidth >= 660.dp
                val isCompactWidth = maxWidth < 360.dp

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = if (isWide) 980.dp else 620.dp)
                        .padding(horizontal = if (isCompactWidth) 10.dp else 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 1. Compact Top Header Bar (Room Name + Connection Chip + Multiplier + Leave)
                    val effectivePingMs = measuredPingMs ?: bestRttMs.takeIf { it > 0L }
                    FloatingSpaceCard(
                        glowColor = when (connectionHealth) {
                            PlayerConnectionHealth.CONNECTED -> BuzzerGreenLight
                            PlayerConnectionHealth.UPDATING -> AmberWarning
                            PlayerConnectionHealth.DISCONNECTED -> BuzzerRedLight
                        },
                        cornerRadius = 16.dp,
                        showTopAccent = true
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = gameState.roomName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                PlayerConnectionChip(
                                    health = connectionHealth,
                                    pingMs = effectivePingMs,
                                    syncColor = syncBadgeColor,
                                    onReconnect = { viewModel.reconnectClientNow() }
                                )
                            }

                            if (gameState.pointMultiplier > 1) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = GoldAccent.copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, GoldAccent)
                                ) {
                                    Text(
                                        text = "x${gameState.pointMultiplier}",
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GoldAccent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                            }

                            IconButton(
                                onClick = { showLeaveDialog = true },
                                modifier = Modifier.testTag("player_leave_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = "خروج",
                                    tint = BuzzerRedGlow
                                )
                            }
                        }
                    }

                    // 2. Lobby OR Zero-Scroll Live Match
                    if (gameState.matchPhase == MatchPhase.LOBBY && errorMsg == null) {
                        PlayerLobbyContent(
                            gameState = gameState,
                            myTeam = myTeam,
                            selectedSoundStyle = selectedSoundStyle,
                            onSwitchTeam = { newTeam -> viewModel.switchMyTeam(newTeam) },
                            onSelectSoundStyle = { style -> viewModel.selectSoundStyle(style, playPreview = true) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        val isRoundBlocked = gameState.isPlayerBlockedForRound(viewModel.localPlayerId)
                        val activeTeamName = gameState.activeResponderTeam
                            ?.takeIf { !isSolo }
                            ?.let { gameState.teamName(it) }

                        val compactScoreStrip: @Composable () -> Unit = {
                            if (isSolo) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = GoldAccent.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.7f))
                                    ) {
                                        Text(
                                            text = "ترتيبك: ${if (myRank > 0) "#$myRank" else "-"} • نقاطك: ${formatScoreUnits(me?.contributionUnits ?: 0)}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = GoldAccent,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                    rankedPlayers.take(3).forEachIndexed { idx, p ->
                                        val isLocal = p.id == viewModel.localPlayerId
                                        val pElim = gameState.isPlayerEliminated(p.id)
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isLocal) GoldAccent.copy(alpha = 0.14f) else ArenaCard,
                                            border = BorderStroke(1.dp, if (pElim) BuzzerRedGlow.copy(alpha = 0.55f) else ArenaBorder)
                                        ) {
                                            Text(
                                                text = "#${idx + 1} ${p.name}: ${formatScoreUnits(p.contributionUnits)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (pElim) BuzzerRedGlow else TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    activeTeams.forEach { side ->
                                        val tColor = TeamPalette.colorFor(side)
                                        val isMine = myTeam == side
                                        val tElim = gameState.isTeamEliminated(side)
                                        val scoreText = formatScoreUnits(gameState.teamScoreUnits(side))
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isMine) TeamPalette.darkColorFor(side) else ArenaCard,
                                            border = BorderStroke(
                                                width = if (isMine) 1.5.dp else 1.dp,
                                                color = when {
                                                    tElim -> BuzzerRedGlow
                                                    isMine -> tColor
                                                    else -> tColor.copy(alpha = 0.45f)
                                                }
                                            )
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(if (tElim) BuzzerRedGlow else tColor)
                                                )
                                                Text(
                                                    text = gameState.teamName(side),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (tElim) TextSecondary else TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = scoreText,
                                                    fontFamily = MonoFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (tElim) BuzzerRedGlow else tColor
                                                )
                                                if (tElim) {
                                                    Text(
                                                        text = "مستبعد",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = BuzzerRedGlow
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val compactStatusBanner: @Composable () -> Unit = {
                            when {
                                errorMsg != null -> {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = BuzzerRedLight.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, BuzzerRedGlow)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = errorMsg ?: "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = BuzzerRedGlow,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(
                                                onClick = {
                                                    viewModel.leaveRoom()
                                                    onExitRoom()
                                                }
                                            ) {
                                                Text("العودة للدخول", color = TextPrimary)
                                            }
                                        }
                                    }
                                }

                                isHostOffline -> {
                                    PlayerStatusBanner(
                                        icon = Icons.Filled.CloudOff,
                                        text = "الحكم فصل، بنستناه",
                                        accentColor = AmberWarning
                                    )
                                }

                                showPressIgnoredBanner -> {
                                    PlayerStatusBanner(
                                        icon = Icons.Filled.Info,
                                        text = "ضغطة بالغلط — تقدر تضغط تاني",
                                        accentColor = GoldAccent
                                    )
                                }

                                isMeEliminated -> {
                                    PlayerStatusBanner(
                                        icon = Icons.Filled.Lock,
                                        text = "خرجت من المباراة بعد الوصول للحد الأدنى",
                                        accentColor = BuzzerRedGlow
                                    )
                                }

                                gameState.gateMode != BuzzerGateMode.OPEN_ALL -> {
                                    val isBlockedForMe = gameState.isPlayerBlockedByGate(viewModel.localPlayerId)
                                    val bannerColor = if (isBlockedForMe) BuzzerRedGlow else GoldAccent
                                    val bannerText = when {
                                        gameState.gateMode == BuzzerGateMode.LOCKED_ALL ->
                                            "الجرس مقفل على الجميع من الحكم"
                                        isBlockedForMe ->
                                            "الجرس مقفل على فريقك — مفتوح لفرق أخرى"
                                        else ->
                                            "الجرس مفتوح لفريقك الآن! اسبق بالضغط"
                                    }
                                    PlayerStatusBanner(
                                        icon = Icons.Filled.Lock,
                                        text = bannerText,
                                        accentColor = bannerColor
                                    )
                                }

                                gameState.hasStealOpportunity() -> {
                                    PlayerStatusBanner(
                                        icon = Icons.Filled.Bolt,
                                        text = "فرصة خطف السؤال مفتوحة!",
                                        accentColor = GoldAccent
                                    )
                                }

                                isVolumeLow -> {
                                    PlayerStatusBanner(
                                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                                        text = "ارفع صوت الميديا ليسمع الجميع جرسك",
                                        accentColor = AmberWarning
                                    )
                                }
                            }
                        }

                        if (gameState.resultStatus.isGameOver) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                compactScoreStrip()
                                compactStatusBanner()
                                GameOverBannerCard(
                                    snapshot = gameState,
                                    isReferee = false,
                                    onPlayAgain = {}
                                )
                            }
                        } else if (isWide) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(0.78f)
                                        .fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    compactScoreStrip()
                                    compactStatusBanner()
                                }
                                HalfScreenBuzzerPad(
                                    displayState = displayState,
                                    activeResponderName = gameState.activeResponderName,
                                    activeResponderTeam = gameState.activeResponderTeam,
                                    isGameOver = gameState.resultStatus.isGameOver,
                                    gateMode = gameState.gateMode,
                                    pointMultiplier = gameState.pointMultiplier,
                                    isRoundBlocked = isRoundBlocked,
                                    isSolo = isSolo,
                                    isEliminated = isMeEliminated,
                                    activeResponderTeamName = activeTeamName,
                                    hasPendingBuzz = hasPendingBuzz,
                                    isTechTie = gameState.techTie.isNotEmpty(),
                                    isExpiredAwaitingJudge = gameState.isExpiredUnjudged(viewModel.localPlayerId),
                                    isHostOffline = isHostOffline,
                                    isStealOpen = gameState.hasStealOpportunity(),
                                    isResumeGuardActive = isResumeGuardActive,
                                    onBuzz = { touchNs ->
                                        if (!isResumeGuardActive) {
                                            hasPendingBuzz = true
                                            viewModel.pressPlayerBuzzer(touchNs)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1.22f)
                                        .fillMaxHeight()
                                )
                            }
                        } else {
                            compactScoreStrip()
                            compactStatusBanner()
                            HalfScreenBuzzerPad(
                                displayState = displayState,
                                activeResponderName = gameState.activeResponderName,
                                activeResponderTeam = gameState.activeResponderTeam,
                                isGameOver = gameState.resultStatus.isGameOver,
                                gateMode = gameState.gateMode,
                                pointMultiplier = gameState.pointMultiplier,
                                isRoundBlocked = isRoundBlocked,
                                isSolo = isSolo,
                                isEliminated = isMeEliminated,
                                activeResponderTeamName = activeTeamName,
                                hasPendingBuzz = hasPendingBuzz,
                                isTechTie = gameState.techTie.isNotEmpty(),
                                isExpiredAwaitingJudge = gameState.isExpiredUnjudged(viewModel.localPlayerId),
                                isHostOffline = isHostOffline,
                                isStealOpen = gameState.hasStealOpportunity(),
                                isResumeGuardActive = isResumeGuardActive,
                                onBuzz = { touchNs ->
                                    if (!isResumeGuardActive) {
                                        hasPendingBuzz = true
                                        viewModel.pressPlayerBuzzer(touchNs)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }

                    // 3. Single-Row Bottom Strip (Name/Team + Optional Lobby Team Switch + Leaderboard + Sound Picker)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ArenaSurface.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, ArenaBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val teamColor = if (isSolo || myTeam == null) GoldAccent else TeamPalette.colorFor(myTeam)
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(teamColor)
                            )
                            Text(
                                text = me?.let { p ->
                                    if (isSolo) "${p.name} • وضع فردي"
                                    else "${p.name} • ${gameState.teamName(p.team)}"
                                } ?: viewModel.savedPlayerName.ifBlank { "لاعب" },
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            if (!isSolo && myTeam != null && gameState.allowTeamSwitch && gameState.matchPhase == MatchPhase.LOBBY) {
                                val nextTeam = myTeam.next(gameState.teamCount)
                                FloatingActionPill(
                                    text = "تبديل",
                                    accentColor = TeamPalette.colorFor(nextTeam),
                                    contentColor = TeamPalette.colorFor(nextTeam),
                                    height = 36.dp,
                                    onClick = { viewModel.switchMyTeam(nextTeam) },
                                    modifier = Modifier.testTag("player_switch_team_button"),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.SwapHoriz,
                                            contentDescription = "تبديل الفريق",
                                            tint = TeamPalette.colorFor(nextTeam),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }

                            IconButton(
                                onClick = { showLeaderboardDialog = true },
                                modifier = Modifier.testTag("player_leaderboard_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Groups,
                                    contentDescription = "ترتيب اللاعبين",
                                    tint = TextPrimary
                                )
                            }

                            IconButton(
                                onClick = { showSoundDialog = true },
                                modifier = Modifier.testTag("player_sound_dialog_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = "اختيار نغمة الجرس",
                                    tint = GoldAccent
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSoundDialog) {
        AlertDialog(
            onDismissRequest = { showSoundDialog = false },
            containerColor = ArenaSurface,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = GoldAccent)
                    Text("صوت الجرس والحركة", color = TextPrimary)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BuzzerSoundStyle.entries.forEach { style ->
                        val isSelected = style == selectedSoundStyle
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) GoldAccent.copy(alpha = 0.2f) else ArenaCard,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) GoldAccent else ArenaBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.selectSoundStyle(style, playPreview = true) }
                                .testTag("sound_option_${style.name}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = style.arabicLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) GoldAccent else TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "مختار",
                                        tint = GoldAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FloatingActionPill(
                            text = "تجربة الصوت",
                            accentColor = if (isVolumeLow) AmberWarning else BuzzerGreenLight,
                            contentColor = if (isVolumeLow) AmberWarning else BuzzerGreenLight,
                            height = 40.dp,
                            onClick = { viewModel.testBuzzerSound() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("player_test_sound_button"),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null,
                                    tint = if (isVolumeLow) AmberWarning else BuzzerGreenLight,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                        NoAnimationsToggleChip(
                            enabled = noAnimations,
                            onToggle = { viewModel.toggleNoAnimations() },
                            compact = false,
                            modifier = Modifier.testTag("no_animations_toggle")
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSoundDialog = false }) {
                    Text("إغلاق", color = GoldAccent)
                }
            }
        )
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            containerColor = ArenaSurface,
            title = { Text("مغادرة الغرفة؟", color = TextPrimary) },
            text = { Text("هل تريد الخروج من الغرفة الحالية والعودة للشاشة الرئيسية؟", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        showLeaveDialog = false
                        viewModel.leaveRoom()
                        onExitRoom()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BuzzerRedLight)
                ) {
                    Text("خروج", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) {
                    Text("إلغاء", color = TextPrimary)
                }
            }
        )
    }

    if (showLeaderboardDialog) {
        AlertDialog(
            onDismissRequest = { showLeaderboardDialog = false },
            containerColor = ArenaSurface,
            title = { Text(if (isSolo) "الترتيب العام" else "مساهمات اللاعبين", color = TextPrimary) },
            text = {
                if (rankedPlayers.isEmpty()) {
                    Text("لا يوجد لاعبون بعد.", color = TextSecondary)
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(rankedPlayers, key = { _, p -> p.id }) { idx, p ->
                            val isElim = gameState.isPlayerEliminated(p.id)
                            val accent = when {
                                isElim -> BuzzerRedGlow
                                isSolo -> if (p.id == viewModel.localPlayerId) GoldAccent else BuzzerGreenLight
                                else -> TeamPalette.colorFor(p.team)
                            }
                            val subText = if (isSolo) {
                                "#${idx + 1} • ${p.correctCount}✓ ${p.wrongCount}✗ (${p.contributionCount} مشاركة)"
                            } else {
                                "${gameState.teamName(p.team)} • ${p.correctCount}✓ ${p.wrongCount}✗ (${p.contributionCount} مشاركة)"
                            } + if (isElim) " • مستبعد" else ""
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ArenaCard,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.48f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(accent)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (p.id == viewModel.localPlayerId) "${p.name} (أنت)" else p.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (isElim) TextSecondary else TextPrimary
                                        )
                                        Text(
                                            text = subText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isElim) BuzzerRedGlow else TextSecondary
                                        )
                                    }
                                    Text(
                                        text = formatScoreUnits(p.contributionUnits),
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (p.contributionUnits >= 0 && !isElim) BuzzerGreenLight else BuzzerRedGlow
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLeaderboardDialog = false }) {
                    Text("إغلاق", color = TextPrimary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerConnectionChip(
    health: PlayerConnectionHealth,
    pingMs: Long?,
    syncColor: Color = BuzzerGreenLight,
    onReconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (health) {
        PlayerConnectionHealth.CONNECTED -> BuzzerGreenLight
        PlayerConnectionHealth.UPDATING -> AmberWarning
        PlayerConnectionHealth.DISCONNECTED -> BuzzerRedGlow
    }
    FlowRow(
        modifier = modifier.testTag("player_connection_chip"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = accent.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.65f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                val labelText = when (health) {
                    PlayerConnectionHealth.CONNECTED ->
                        if (pingMs != null) "متصل • ${ltr("$pingMs ms")}" else "متصل"
                    PlayerConnectionHealth.UPDATING -> "بيحدّث"
                    PlayerConnectionHealth.DISCONNECTED -> "مفصول"
                }
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (health == PlayerConnectionHealth.CONNECTED && pingMs != null) syncColor else accent
                )
            }
        }

        if (health == PlayerConnectionHealth.DISCONNECTED) {
            Surface(
                onClick = onReconnect,
                shape = RoundedCornerShape(50),
                color = GoldAccent.copy(alpha = 0.2f),
                border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.75f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("player_reconnect_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "إعادة الاتصال",
                        tint = GoldAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "إعادة الاتصال",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = GoldAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerStatusBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    accentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accentColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
