package com.example.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeUp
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.BuzzerGateMode
import com.example.model.TeamSide
import com.example.network.ConnectionStatus
import com.example.ui.components.ContributionStatPill
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.FloatingSpaceCard
import com.example.ui.components.GameOverBannerCard
import com.example.ui.components.HalfScreenBuzzerPad
import com.example.ui.components.SpaceCosmosBackground
import com.example.ui.components.TeamScoreCompactCard
import com.example.ui.components.formatScoreUnits
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ArenaCard
import com.example.ui.theme.ArenaSurface
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.BuzzerRedGlow
import com.example.ui.theme.BuzzerRedLight
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeamBlue
import com.example.ui.theme.TeamRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.QuizViewModel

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

    var showLeaveDialog by remember { mutableStateOf(false) }
    var showLeaderboardDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    BackHandler { showLeaveDialog = true }

    val me = gameState.players.find { it.id == viewModel.localPlayerId }
    val myTeam = me?.team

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
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Top Floating Header Bar
                    FloatingSpaceCard(
                        glowColor = when (status) {
                            ConnectionStatus.CONNECTED -> BuzzerGreenLight
                            ConnectionStatus.CONNECTING -> AmberWarning
                            else -> BuzzerRedLight
                        },
                        cornerRadius = 18.dp,
                        floatAmplitudeDp = 2.0f,
                        floatPhaseOffset = 0f,
                        enableTilt = false
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val statusColor = when (status) {
                                ConnectionStatus.CONNECTED -> BuzzerGreenLight
                                ConnectionStatus.CONNECTING -> AmberWarning
                                ConnectionStatus.ERROR, ConnectionStatus.DISCONNECTED -> BuzzerRedLight
                            }
                            Surface(
                                modifier = Modifier.size(10.dp),
                                shape = CircleShape,
                                color = statusColor
                            ) {}
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = gameState.roomName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = me?.let { "${it.name} • ${if (it.team == TeamSide.RED) gameState.teamRedName else gameState.teamBlueName}" }
                                        ?: when (status) {
                                            ConnectionStatus.CONNECTED -> "متصل بالغرفة"
                                            ConnectionStatus.CONNECTING -> "جاري الاتصال..."
                                            else -> "غير متصل"
                                        },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (myTeam != null) {
                                IconButton(
                                    onClick = { viewModel.switchMyTeam(myTeam.opposite()) },
                                    modifier = Modifier.testTag("player_switch_team_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SwapHoriz,
                                        contentDescription = "تبديل الفريق",
                                        tint = if (myTeam == TeamSide.RED) TeamBlue else TeamRed
                                    )
                                }
                            }

                            IconButton(
                                onClick = { showLeaderboardDialog = true },
                                modifier = Modifier.testTag("player_leaderboard_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Groups,
                                    contentDescription = "ترتيب المساهمات",
                                    tint = TextPrimary
                                )
                            }

                            FloatingActionPill(
                                text = selectedSoundStyle.arabicLabel,
                                accentColor = GoldAccent,
                                contentColor = GoldAccent,
                                height = 34.dp,
                                onClick = { viewModel.cycleSoundStyle() },
                                modifier = Modifier.testTag("player_cycle_sound_button"),
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.MusicNote,
                                        contentDescription = "تبديل نغمة الجرس",
                                        tint = GoldAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )

                            IconButton(
                                onClick = { viewModel.testBuzzerSound() },
                                modifier = Modifier.testTag("player_test_sound_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VolumeUp,
                                    contentDescription = "تجربة الصوت",
                                    tint = if (isVolumeLow) AmberWarning else BuzzerGreenLight
                                )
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

                    // Top Half Content (Scoreboard + Contributions + Game Status)
                    Column(
                        modifier = Modifier.weight(0.95f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (errorMsg != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = BuzzerRedLight.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, BuzzerRedGlow)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = errorMsg ?: "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = BuzzerRedGlow
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    TextButton(onClick = {
                                        viewModel.leaveRoom()
                                        onExitRoom()
                                    }) {
                                        Text("العودة لصفحة الدخول", color = TextPrimary)
                                    }
                                }
                            }
                        } else if (isVolumeLow) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AmberWarning.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, AmberWarning)
                            ) {
                                Text(
                                    text = "ارفع صوت الميديا في جهازك ليسمع الجميع صوت الجرس عند إجابتك!",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberWarning,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TeamScoreCompactCard(
                                teamName = gameState.teamRedName,
                                scoreUnits = gameState.teamRedScoreUnits,
                                side = TeamSide.RED,
                                isMyTeam = myTeam == TeamSide.RED,
                                targetThreshold = gameState.targetThreshold,
                                modifier = Modifier.weight(1f)
                            )
                            TeamScoreCompactCard(
                                teamName = gameState.teamBlueName,
                                scoreUnits = gameState.teamBlueScoreUnits,
                                side = TeamSide.BLUE,
                                isMyTeam = myTeam == TeamSide.BLUE,
                                targetThreshold = gameState.targetThreshold,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val myUnits = me?.contributionUnits ?: 0
                            ContributionStatPill(
                                label = "نقاط مساهمتك",
                                value = formatScoreUnits(myUnits),
                                valueColor = if (myUnits >= 0) BuzzerGreenLight else BuzzerRedGlow,
                                floatPhase = 0.6f,
                                modifier = Modifier.weight(1f)
                            )
                            ContributionStatPill(
                                label = "عدد إسهاماتك",
                                value = "${me?.contributionCount ?: 0}",
                                floatPhase = 2.2f,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (gameState.resultStatus.isGameOver) {
                            GameOverBannerCard(
                                snapshot = gameState,
                                isReferee = false,
                                onPlayAgain = {}
                            )
                        } else if (gameState.gateMode != BuzzerGateMode.OPEN_ALL) {
                            val isBlockedForMe = myTeam == null || !gameState.gateMode.allowsTeam(myTeam)
                            val bannerColor = if (isBlockedForMe) BuzzerRedGlow else GoldAccent
                            val bannerText = when {
                                gameState.gateMode == BuzzerGateMode.LOCKED_ALL ->
                                    "الجرس مقفل على الجميع من الحكم"
                                isBlockedForMe ->
                                    "الجرس مقفل على فريقك — مفتوح للفريق الآخر!"
                                else ->
                                    "الجرس مفتوح لفريقك الآن! اسبق بالضغط"
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = bannerColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.7f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = bannerColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = bannerText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = bannerColor
                                    )
                                }
                            }
                        } else if (gameState.lastResponderName != null && gameState.activeResponderId == null) {
                            FloatingSpaceCard(
                                glowColor = TeamBlue,
                                cornerRadius = 14.dp,
                                floatAmplitudeDp = 1.8f,
                                floatPhaseOffset = 1.1f,
                                enableTilt = false
                            ) {
                                Text(
                                    text = "آخر مجيب: ${gameState.lastResponderName} • بانتظار سؤال الحكم أو الضغط",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    // Bottom Half: HUGE Half-Screen Cosmic Buzzer Dome
                    HalfScreenBuzzerPad(
                        displayState = displayState,
                        activeResponderName = gameState.activeResponderName,
                        activeResponderTeam = gameState.activeResponderTeam,
                        isGameOver = gameState.resultStatus.isGameOver,
                        gateMode = gameState.gateMode,
                        onBuzz = { viewModel.pressPlayerBuzzer() },
                        modifier = Modifier.weight(1.05f)
                    )
                }
            }
        }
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
        val sorted = gameState.players.sortedWith(
            compareByDescending<com.example.model.PlayerInfo> { it.contributionUnits }
                .thenByDescending { it.contributionCount }
        )
        AlertDialog(
            onDismissRequest = { showLeaderboardDialog = false },
            containerColor = ArenaSurface,
            title = { Text("مساهمات اللاعبين", color = TextPrimary) },
            text = {
                if (sorted.isEmpty()) {
                    Text("لا يوجد لاعبون بعد.", color = TextSecondary)
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(sorted, key = { it.id }) { p ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ArenaCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (p.team == TeamSide.RED) TeamRed.copy(alpha = 0.45f)
                                    else TeamBlue.copy(alpha = 0.45f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = p.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "${if (p.team == TeamSide.RED) gameState.teamRedName else gameState.teamBlueName} • ${p.correctCount}✓ ${p.wrongCount}✗ (${p.contributionCount} مشاركة)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary
                                        )
                                    }
                                    Text(
                                        text = formatScoreUnits(p.contributionUnits),
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (p.contributionUnits >= 0) BuzzerGreenLight else BuzzerRedGlow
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
