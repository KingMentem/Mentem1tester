package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.GameConstants
import com.example.model.GameMode
import com.example.model.GameStateSnapshot
import com.example.model.MatchHistoryRecord
import com.example.model.MatchPhase
import com.example.model.RoomConnectionMode
import com.example.model.TeamSide
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.FloatingSpaceCard
import com.example.ui.components.MatchHistoryDialog
import com.example.ui.components.NoAnimationsToggleChip
import com.example.ui.components.SpaceCosmosBackground
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ArenaBorder
import com.example.ui.theme.ArenaCard
import com.example.ui.theme.ArenaCardElevated
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.BuzzerRedGlow
import com.example.ui.theme.BuzzerRedLight
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeamBlue
import com.example.ui.theme.TeamPalette
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.RelayHealthState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    noAnimations: Boolean,
    onToggleNoAnimations: () -> Unit,
    onStartRefereeRoom: (
        roomName: String,
        mode: GameMode,
        teamCount: Int,
        teamNames: Map<TeamSide, String>,
        answerSec: Int,
        cooldownSec: Int,
        targetThreshold: Int,
        connectionMode: RoomConnectionMode,
        relayUrl: String
    ) -> Unit,
    onNavigateJoinRoom: () -> Unit,
    onNavigatePractice: () -> Unit,
    initialRoomName: String = "مسابقة الأصدقاء",
    initialGameMode: GameMode = GameMode.TEAMS,
    initialTeamCount: Int = 2,
    initialTeamNames: Map<TeamSide, String> = TeamSide.entries.associateWith { TeamPalette.defaultNameFor(it) },
    initialAnswerSec: Int = 5,
    initialCooldownSec: Int = 3,
    initialTargetThreshold: Int = 10,
    initialConnectionMode: RoomConnectionMode = RoomConnectionMode.ONLINE,
    initialRelayUrl: String = GameConstants.DEFAULT_RELAY_URL,
    relayHealthState: RelayHealthState = RelayHealthState.IDLE,
    onPingRelayHealth: (String) -> Unit = {},
    onSaveRelayUrl: (String) -> Unit = {},
    onSaveConnectionMode: (RoomConnectionMode) -> Unit = {},
    matchHistory: List<MatchHistoryRecord> = emptyList(),
    onDeleteMatchHistory: (String) -> Unit = {},
    onClearMatchHistory: () -> Unit = {},
    savedRunningMatch: GameStateSnapshot? = null,
    onRestoreRunningMatch: () -> Unit = {},
    onDismissSavedMatch: () -> Unit = {},
    signedInUserName: String? = null,
    signedInUserEmail: String? = null,
    isSigningIn: Boolean = false,
    isCloudSyncing: Boolean = false,
    cloudStatusError: String? = null,
    onRequestCloudSignIn: () -> Unit = {},
    onDismissCloudError: () -> Unit = {},
    onSignOut: (() -> Unit)? = null
) {
    var showCreateConfig by remember { mutableStateOf(false) }
    var showAdvancedConfig by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var roomName by remember(initialRoomName) { mutableStateOf(initialRoomName) }
    var gameMode by remember(initialGameMode) { mutableStateOf(initialGameMode) }
    var teamCount by remember(initialTeamCount) {
        mutableIntStateOf(initialTeamCount.coerceIn(GameConstants.MIN_TEAMS, GameConstants.MAX_TEAMS))
    }
    val teamNameInputs = remember(initialTeamNames) {
        mutableStateMapOf<TeamSide, String>().apply {
            TeamSide.entries.forEach { side ->
                put(side, initialTeamNames[side]?.takeIf { it.isNotBlank() } ?: TeamPalette.defaultNameFor(side))
            }
        }
    }
    var answerSec by remember(initialAnswerSec) { mutableIntStateOf(initialAnswerSec) }
    var cooldownSec by remember(initialCooldownSec) { mutableIntStateOf(initialCooldownSec) }
    var targetThreshold by remember(initialTargetThreshold) { mutableIntStateOf(initialTargetThreshold) }
    var connectionMode by remember(initialConnectionMode) { mutableStateOf(initialConnectionMode) }
    var relayUrl by remember(initialRelayUrl) { mutableStateOf(initialRelayUrl) }

    LaunchedEffect(showCreateConfig, connectionMode) {
        if (showCreateConfig && connectionMode == RoomConnectionMode.ONLINE && relayHealthState == RelayHealthState.IDLE) {
            onPingRelayHealth(relayUrl)
        }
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
                val isCompactWidth = maxWidth < 360.dp
                val hPad = if (isCompactWidth) 14.dp else 20.dp

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = hPad, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Hero Header (Emblem + Title)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(if (isCompactWidth) 62.dp else 72.dp),
                            shape = RoundedCornerShape(20.dp),
                            color = ArenaCardElevated,
                            border = BorderStroke(1.5.dp, BuzzerGreenLight.copy(alpha = 0.7f)),
                            shadowElevation = 0.dp
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.app_icon_buzzer_1795955736051),
                                contentDescription = "شعار Mentem Vs",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(20.dp))
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mentem Vs",
                                style = MaterialTheme.typography.headlineLarge,
                                color = TextPrimary
                            )
                            Text(
                                text = "جرس مسابقات جماعي سريع — أونلاين أو محلي بدون تسجيل",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        IconButton(
                            onClick = { showSettingsDialog = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "الإعدادات",
                                tint = TextSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (savedRunningMatch != null) {
                        val modeSummary = if (savedRunningMatch.mode == GameMode.SOLO) {
                            "نظام فردي"
                        } else {
                            "${savedRunningMatch.teamCount} فرق"
                        }
                        val phaseSummary = if (savedRunningMatch.matchPhase == MatchPhase.LOBBY) {
                            "لوبي"
                        } else {
                            "أثناء اللعب"
                        }
                        FloatingSpaceCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("restore_saved_match_card"),
                            glowColor = BuzzerGreenLight,
                            containerColor = ArenaCardElevated,
                            showTopAccent = true
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        modifier = Modifier.size(44.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        color = BuzzerGreenLight.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, BuzzerGreenLight.copy(alpha = 0.55f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Restore,
                                                contentDescription = "استعادة المباراة",
                                                tint = BuzzerGreenLight,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "استعادة المباراة",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "${savedRunningMatch.roomName} • $modeSummary • $phaseSummary • ${savedRunningMatch.players.size} لاعب",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = BuzzerGreenLight
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "تُعاد الغرفة بكود جديد من 6 أرقام وتُحفظ الفرق والنقاط، ويعيد اللاعبون الاتصال للدخول.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    FloatingActionPill(
                                        text = "استعادة المباراة",
                                        accentColor = BuzzerGreenLight,
                                        containerColor = BuzzerGreenLight,
                                        contentColor = Color(0xFF060913),
                                        height = 48.dp,
                                        onClick = onRestoreRunningMatch,
                                        modifier = Modifier
                                            .weight(1.4f)
                                            .testTag("restore_saved_match_button"),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.PlayArrow,
                                                contentDescription = null,
                                                tint = Color(0xFF060913),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    )
                                    FloatingActionPill(
                                        text = "تجاهل",
                                        accentColor = BuzzerRedLight,
                                        containerColor = ArenaCard,
                                        contentColor = BuzzerRedLight,
                                        height = 48.dp,
                                        onClick = onDismissSavedMatch,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("dismiss_saved_match_button")
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // Primary Role 1: Referee Create Room
                    FloatingSpaceCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_referee_card"),
                        glowColor = GoldAccent,
                        showTopAccent = true,
                        onClick = { showCreateConfig = !showCreateConfig }
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    modifier = Modifier.size(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    color = GoldAccent.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.5f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Gavel,
                                            contentDescription = "الحكم",
                                            tint = GoldAccent,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "أنا الحكم — إنشاء غرفة",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "كود 6 أرقام، تحكم كامل بالنقاط، ومتصفح الأسئلة",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                }
                                Icon(
                                    imageVector = if (showCreateConfig) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (showCreateConfig) "إخفاء الإعدادات" else "عرض الإعدادات",
                                    tint = GoldAccent
                                )
                            }

                            AnimatedVisibility(
                                visible = showCreateConfig,
                                enter = if (noAnimations) EnterTransition.None else (fadeIn() + expandVertically()),
                                exit = if (noAnimations) ExitTransition.None else (fadeOut() + shrinkVertically())
                            ) {
                                Column(modifier = Modifier.padding(top = 14.dp)) {
                                    HorizontalDivider(color = ArenaBorder)
                                    Spacer(modifier = Modifier.height(12.dp))

                                    OutlinedTextField(
                                        value = roomName,
                                        onValueChange = { roomName = it },
                                        label = { Text("اسم الغرفة") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("room_name_input"),
                                        colors = arenaTextFieldColors(GoldAccent)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))

                                    Text(
                                        text = "نظام اللعب",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val teamsSelected = gameMode == GameMode.TEAMS
                                        FloatingActionPill(
                                            text = "فرق",
                                            accentColor = if (teamsSelected) GoldAccent else Color(0xFF64748B),
                                            containerColor = if (teamsSelected) GoldAccent.copy(alpha = 0.24f) else ArenaCardElevated,
                                            contentColor = if (teamsSelected) GoldAccent else TextSecondary,
                                            height = 48.dp,
                                            onClick = { gameMode = GameMode.TEAMS },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("mode_teams_button"),
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Filled.Groups,
                                                    contentDescription = null,
                                                    tint = if (teamsSelected) GoldAccent else TextSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        )
                                        val soloSelected = gameMode == GameMode.SOLO
                                        FloatingActionPill(
                                            text = "فردي",
                                            accentColor = if (soloSelected) BuzzerGreenLight else Color(0xFF64748B),
                                            containerColor = if (soloSelected) BuzzerGreenLight.copy(alpha = 0.22f) else ArenaCardElevated,
                                            contentColor = if (soloSelected) BuzzerGreenLight else TextSecondary,
                                            height = 48.dp,
                                            onClick = { gameMode = GameMode.SOLO },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("mode_solo_button"),
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Filled.Person,
                                                    contentDescription = null,
                                                    tint = if (soloSelected) BuzzerGreenLight else TextSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        )
                                    }

                                    if (gameMode == GameMode.TEAMS) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = ArenaCardElevated,
                                            border = BorderStroke(1.dp, ArenaBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "عدد الفرق",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = TextPrimary
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    IconButton(
                                                        onClick = {
                                                            if (teamCount > GameConstants.MIN_TEAMS) teamCount--
                                                        },
                                                        enabled = teamCount > GameConstants.MIN_TEAMS,
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .testTag("team_count_minus")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Remove,
                                                            contentDescription = "تقليل عدد الفرق",
                                                            tint = if (teamCount > GameConstants.MIN_TEAMS) GoldAccent else TextSecondary.copy(alpha = 0.4f)
                                                        )
                                                    }
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = ArenaCard,
                                                        border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.5f))
                                                    ) {
                                                        Text(
                                                            text = "$teamCount",
                                                            fontFamily = MonoFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            color = GoldAccent,
                                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = {
                                                            if (teamCount < GameConstants.MAX_TEAMS) teamCount++
                                                        },
                                                        enabled = teamCount < GameConstants.MAX_TEAMS,
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .testTag("team_count_plus")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Add,
                                                            contentDescription = "زيادة عدد الفرق",
                                                            tint = if (teamCount < GameConstants.MAX_TEAMS) GoldAccent else TextSecondary.copy(alpha = 0.4f)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "طريقة الاتصال",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val isOnline = connectionMode == RoomConnectionMode.ONLINE
                                        FloatingActionPill(
                                            text = "أونلاين (أي شبكة)",
                                            accentColor = if (isOnline) BuzzerGreenLight else Color(0xFF64748B),
                                            containerColor = if (isOnline) BuzzerGreenLight.copy(alpha = 0.22f) else ArenaCardElevated,
                                            contentColor = if (isOnline) BuzzerGreenLight else TextSecondary,
                                            height = 46.dp,
                                            allowMultiLine = true,
                                            onClick = {
                                                connectionMode = RoomConnectionMode.ONLINE
                                                onSaveConnectionMode(RoomConnectionMode.ONLINE)
                                                onPingRelayHealth(relayUrl)
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("conn_mode_online_button"),
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Filled.Cloud,
                                                    contentDescription = null,
                                                    tint = if (isOnline) BuzzerGreenLight else TextSecondary,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                        )
                                        val isLan = connectionMode == RoomConnectionMode.LAN
                                        FloatingActionPill(
                                            text = "محلي (واي فاي — أدق)",
                                            accentColor = if (isLan) TeamBlue else Color(0xFF64748B),
                                            containerColor = if (isLan) TeamBlue.copy(alpha = 0.22f) else ArenaCardElevated,
                                            contentColor = if (isLan) TeamBlue else TextSecondary,
                                            height = 46.dp,
                                            allowMultiLine = true,
                                            onClick = {
                                                connectionMode = RoomConnectionMode.LAN
                                                onSaveConnectionMode(RoomConnectionMode.LAN)
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("conn_mode_lan_button"),
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Filled.Wifi,
                                                    contentDescription = null,
                                                    tint = if (isLan) TeamBlue else TextSecondary,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                        )
                                    }

                                    if (connectionMode == RoomConnectionMode.ONLINE) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        val (pillColor, pillText) = when (relayHealthState) {
                                            RelayHealthState.READY ->
                                                BuzzerGreenLight to "السيرفر جاهز ✓"
                                            RelayHealthState.WAKING, RelayHealthState.IDLE ->
                                                AmberWarning to "بنصحّي السيرفر… (لحد دقيقة)"
                                            RelayHealthState.UNREACHABLE ->
                                                BuzzerRedGlow to "مش قادرين نوصل للسيرفر — جرّب تاني أو اختار محلي"
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = pillColor.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, pillColor.copy(alpha = 0.55f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable(enabled = relayHealthState == RelayHealthState.UNREACHABLE) {
                                                    onPingRelayHealth(relayUrl)
                                                }
                                                .testTag("relay_health_pill")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (relayHealthState == RelayHealthState.WAKING) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(14.dp),
                                                        strokeWidth = 2.dp,
                                                        color = pillColor
                                                    )
                                                } else if (relayHealthState == RelayHealthState.UNREACHABLE) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Refresh,
                                                        contentDescription = "إعادة المحاولة",
                                                        tint = pillColor,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                                Text(
                                                    text = pillText,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = pillColor
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    // Collapsible "إعدادات متقدمة"
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = ArenaCardElevated,
                                        border = BorderStroke(1.dp, ArenaBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { showAdvancedConfig = !showAdvancedConfig }
                                            .testTag("home_advanced_toggle")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Tune,
                                                    contentDescription = null,
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = "إعدادات متقدمة",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = TextPrimary
                                                )
                                            }
                                            Icon(
                                                imageVector = if (showAdvancedConfig) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                                contentDescription = null,
                                                tint = TextSecondary
                                            )
                                        }
                                    }

                                    AnimatedVisibility(
                                        visible = showAdvancedConfig,
                                        enter = if (noAnimations) EnterTransition.None else (fadeIn() + expandVertically()),
                                        exit = if (noAnimations) ExitTransition.None else (fadeOut() + shrinkVertically())
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            if (gameMode == GameMode.TEAMS) {
                                                val activeTeams = TeamSide.activeFor(teamCount)
                                                if (isCompactWidth) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        activeTeams.forEach { side ->
                                                            val color = TeamPalette.colorFor(side)
                                                            OutlinedTextField(
                                                                value = teamNameInputs[side] ?: TeamPalette.defaultNameFor(side),
                                                                onValueChange = { teamNameInputs[side] = it.take(GameConstants.MAX_TEAM_NAME_LEN) },
                                                                label = { Text(TeamPalette.defaultNameFor(side)) },
                                                                leadingIcon = {
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .size(10.dp)
                                                                            .clip(CircleShape)
                                                                            .background(color)
                                                                    )
                                                                },
                                                                singleLine = true,
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .testTag("team_name_input_${side.name.lowercase()}"),
                                                                colors = arenaTextFieldColors(color)
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        activeTeams.chunked(2).forEach { pair ->
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                            ) {
                                                                pair.forEach { side ->
                                                                    val color = TeamPalette.colorFor(side)
                                                                    OutlinedTextField(
                                                                        value = teamNameInputs[side] ?: TeamPalette.defaultNameFor(side),
                                                                        onValueChange = { teamNameInputs[side] = it.take(GameConstants.MAX_TEAM_NAME_LEN) },
                                                                        label = { Text(TeamPalette.defaultNameFor(side)) },
                                                                        leadingIcon = {
                                                                            Box(
                                                                                modifier = Modifier
                                                                                    .size(10.dp)
                                                                                    .clip(CircleShape)
                                                                                    .background(color)
                                                                            )
                                                                        },
                                                                        singleLine = true,
                                                                        modifier = Modifier
                                                                            .weight(1f)
                                                                            .testTag("team_name_input_${side.name.lowercase()}"),
                                                                        colors = arenaTextFieldColors(color)
                                                                    )
                                                                }
                                                                if (pair.size == 1) {
                                                                    Spacer(modifier = Modifier.weight(1f))
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            RulePresetSelector(
                                                label = "وقت الإجابة (الأخضر)",
                                                options = listOf(3, 5, 7, 10),
                                                selected = answerSec,
                                                formatOption = { "$it ث" },
                                                accentColor = BuzzerGreenLight,
                                                onSelect = { answerSec = it }
                                            )
                                            RulePresetSelector(
                                                label = "وقت الانتظار (الأحمر)",
                                                options = listOf(2, 3, 5),
                                                selected = cooldownSec,
                                                formatOption = { "$it ث" },
                                                accentColor = BuzzerRedLight,
                                                onSelect = { cooldownSec = it }
                                            )
                                            RulePresetSelector(
                                                label = "نقاط الفوز والخسارة",
                                                options = listOf(5, 10, 15, 20),
                                                selected = targetThreshold,
                                                formatOption = { "±$it" },
                                                accentColor = GoldAccent,
                                                onSelect = { targetThreshold = it }
                                            )

                                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                                OutlinedTextField(
                                                    value = relayUrl,
                                                    onValueChange = {
                                                        relayUrl = it
                                                        onSaveRelayUrl(it)
                                                    },
                                                    label = { Text("رابط السيرفر") },
                                                    singleLine = true,
                                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                        fontFamily = MonoFontFamily,
                                                        textDirection = TextDirection.Ltr
                                                    ),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("relay_url_input"),
                                                    colors = arenaTextFieldColors(BuzzerGreenLight)
                                                )
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "تعطيل الأنيميشن (توفير البطارية)",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = TextSecondary
                                                )
                                                NoAnimationsToggleChip(
                                                    enabled = noAnimations,
                                                    onToggle = onToggleNoAnimations,
                                                    compact = isCompactWidth,
                                                    modifier = Modifier.testTag("no_animations_toggle")
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))
                                    val isWakingForStart = connectionMode == RoomConnectionMode.ONLINE &&
                                        relayHealthState == RelayHealthState.WAKING
                                    FloatingActionPill(
                                        text = if (isWakingForStart) "بنصحّي السيرفر…" else "ابدأ الغرفة الآن",
                                        accentColor = GoldAccent,
                                        containerColor = GoldAccent,
                                        contentColor = Color(0xFF060913),
                                        height = 50.dp,
                                        onClick = {
                                            if (!isWakingForStart) {
                                                val resolvedNames = TeamSide.entries.associateWith { side ->
                                                    teamNameInputs[side]?.trim()?.takeIf { it.isNotBlank() }
                                                        ?: TeamPalette.defaultNameFor(side)
                                                }
                                                onStartRefereeRoom(
                                                    roomName,
                                                    gameMode,
                                                    teamCount,
                                                    resolvedNames,
                                                    answerSec,
                                                    cooldownSec,
                                                    targetThreshold,
                                                    connectionMode,
                                                    relayUrl
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("start_room_button"),
                                        leadingIcon = {
                                            if (isWakingForStart) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color(0xFF060913)
                                                )
                                            } else {
                                                Icon(
                                                    Icons.Filled.PlayArrow,
                                                    contentDescription = null,
                                                    tint = Color(0xFF060913)
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Primary Role 2: Player Join Room
                    FloatingSpaceCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_player_card"),
                        glowColor = TeamBlue,
                        showTopAccent = true,
                        onClick = onNavigateJoinRoom
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.size(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = TeamBlue.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, TeamBlue.copy(alpha = 0.5f))
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.GroupAdd,
                                        contentDescription = "دخول لاعب",
                                        tint = TeamBlue,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "أنا لاعب — دخول غرفة",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "أدخل كود الغرفة المكون من 6 أرقام للانضمام فوراً",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Secondary Action: Practice & Sound Test
                    FloatingSpaceCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_practice_button"),
                        glowColor = BuzzerGreenLight,
                        onClick = onNavigatePractice
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.size(40.dp),
                                shape = CircleShape,
                                color = BuzzerGreenLight.copy(alpha = 0.16f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.TouchApp,
                                        contentDescription = null,
                                        tint = BuzzerGreenLight,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "تجربة الجرس والصوت",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "جرّب الجرس ونغمته على نفس الجهاز",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                                contentDescription = null,
                                tint = BuzzerGreenLight,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val latestMatch = matchHistory.firstOrNull()
                    val latestWinner = latestMatch?.effectiveWinnerName()
                    val latestSubtitle = when {
                        latestMatch == null -> "لا توجد مباريات محفوظة بعد"
                        latestWinner != null -> "آخر مباراة: فوز $latestWinner"
                        latestMatch.mode == GameMode.SOLO -> "آخر مباراة: تعادل فردي (${latestMatch.roomName})"
                        else -> "آخر مباراة: تعادل (${latestMatch.roomName})"
                    }
                    FloatingSpaceCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_match_history_button"),
                        glowColor = GoldAccent,
                        onClick = { showHistoryDialog = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.size(38.dp),
                                shape = CircleShape,
                                color = GoldAccent.copy(alpha = 0.16f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.EmojiEvents,
                                        contentDescription = null,
                                        tint = GoldAccent,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "سجل المباريات السابقة (${matchHistory.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = latestSubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val isSignedIn = !signedInUserName.isNullOrBlank() || !signedInUserEmail.isNullOrBlank() || onSignOut != null
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ArenaCardElevated.copy(alpha = 0.72f),
                        border = BorderStroke(
                            1.dp,
                            if (isSignedIn) BuzzerGreenLight.copy(alpha = 0.35f) else ArenaBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isSigningIn) {
                                if (isSignedIn) {
                                    showSettingsDialog = true
                                } else {
                                    onRequestCloudSignIn()
                                }
                            }
                            .testTag("home_cloud_backup_entry")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isSigningIn || isCloudSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = if (isSignedIn) BuzzerGreenLight else TeamBlue
                                )
                            } else {
                                Icon(
                                    imageVector = if (isSignedIn) Icons.Filled.CloudDone else Icons.Filled.CloudUpload,
                                    contentDescription = if (isSignedIn) "متصل بالسحابة" else "حفظ ملفي وسجلي",
                                    tint = if (isSignedIn) BuzzerGreenLight else TextSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isSignedIn) {
                                        "حسابي: ${signedInUserName?.takeIf { it.isNotBlank() } ?: "Google"}"
                                    } else {
                                        "حفظ ملفي وسجلي"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSignedIn) TextPrimary else TextSecondary
                                )
                                Text(
                                    text = when {
                                        isSigningIn -> "جاري فتح تسجيل الدخول…"
                                        isSignedIn && isCloudSyncing -> "جاري مزامنة السجل…"
                                        isSignedIn -> signedInUserEmail?.takeIf { it.isNotBlank() } ?: "محفوظ سحابياً ✓"
                                        else -> "اختياري — لمزامنة السجل واسمك عبر الأجهزة"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSignedIn) BuzzerGreenLight else TextSecondary.copy(alpha = 0.8f)
                                )
                            }
                            Text(
                                text = if (isSignedIn) "الإعدادات" else "ربط",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSignedIn) BuzzerGreenLight else TeamBlue
                            )
                        }
                    }

                    if (!cloudStatusError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AmberWarning.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onDismissCloudError() }
                                .testTag("cloud_status_notice")
                        ) {
                            Text(
                                text = cloudStatusError,
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarning,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSettingsDialog) {
        val isSignedIn = !signedInUserName.isNullOrBlank() || !signedInUserEmail.isNullOrBlank() || onSignOut != null
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            containerColor = ArenaCard,
            title = {
                Text(
                    text = "الإعدادات",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ArenaCardElevated,
                        border = BorderStroke(1.dp, ArenaBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isSignedIn) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudDone,
                                        contentDescription = null,
                                        tint = BuzzerGreenLight,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = signedInUserName?.takeIf { it.isNotBlank() } ?: "حساب Google",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = signedInUserEmail?.takeIf { it.isNotBlank() } ?: "السجل والملف محفوظان سحابياً",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = BuzzerGreenLight
                                        )
                                    }
                                }
                                if (onSignOut != null) {
                                    FloatingActionPill(
                                        text = "تسجيل الخروج",
                                        accentColor = BuzzerRedLight,
                                        containerColor = ArenaCard,
                                        contentColor = BuzzerRedLight,
                                        height = 48.dp,
                                        onClick = {
                                            showSettingsDialog = false
                                            onSignOut()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("sign_out_button"),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Outlined.Logout,
                                                contentDescription = "تسجيل الخروج",
                                                tint = BuzzerRedLight,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = !isSigningIn) {
                                            showSettingsDialog = false
                                            onRequestCloudSignIn()
                                        }
                                        .padding(vertical = 4.dp)
                                        .testTag("settings_save_profile_entry"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudUpload,
                                        contentDescription = "حفظ ملفي وسجلي",
                                        tint = TeamBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "حفظ ملفي وسجلي",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "تسجيل اختياري بحساب Google — اللعب يعمل بدونه تماماً",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "تعطيل الأنيميشن",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        NoAnimationsToggleChip(
                            enabled = noAnimations,
                            onToggle = onToggleNoAnimations,
                            compact = true
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettingsDialog = false }) {
                    Text("إغلاق", color = GoldAccent)
                }
            }
        )
    }

    if (showHistoryDialog) {
        MatchHistoryDialog(
            records = matchHistory,
            onDeleteRecord = onDeleteMatchHistory,
            onClearAll = onClearMatchHistory,
            onDismiss = { showHistoryDialog = false }
        )
    }
}

@Composable
private fun RulePresetSelector(
    label: String,
    options: List<Int>,
    selected: Int,
    formatOption: (Int) -> String,
    accentColor: Color,
    onSelect: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { opt ->
                val isSelected = opt == selected
                FloatingActionPill(
                    text = formatOption(opt),
                    accentColor = if (isSelected) accentColor else Color(0xFF64748B),
                    containerColor = if (isSelected) accentColor.copy(alpha = 0.24f) else ArenaCardElevated,
                    contentColor = if (isSelected) accentColor else TextSecondary,
                    height = 36.dp,
                    onClick = { onSelect(opt) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun arenaTextFieldColors(focusedColor: Color = TeamBlue) = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = focusedColor,
    unfocusedBorderColor = ArenaBorder,
    focusedLabelColor = focusedColor,
    unfocusedLabelColor = TextSecondary,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    cursorColor = focusedColor
)
