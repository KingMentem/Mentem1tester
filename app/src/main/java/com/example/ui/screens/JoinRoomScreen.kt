package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.BuzzerSoundStyle
import com.example.model.TeamSide
import com.example.network.DiscoveredRoom
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.FloatingSpaceCard
import com.example.ui.components.SpaceCosmosBackground
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.BuzzerRedGlow
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeamBlue
import com.example.ui.theme.TeamRed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.QuizViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinRoomScreen(
    viewModel: QuizViewModel,
    onBack: () -> Unit,
    onJoinedRoom: () -> Unit
) {
    val rooms by viewModel.discoveredRooms.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanningRooms.collectAsStateWithLifecycle()
    val selectedSoundStyle by viewModel.selectedSoundStyle.collectAsStateWithLifecycle()

    var playerName by remember { mutableStateOf("") }
    var selectedTeam by remember { mutableStateOf(TeamSide.RED) }
    var manualCode by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        viewModel.startRoomDiscovery()
        onDispose { viewModel.stopRoomDiscovery() }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("دخول غرفة كلاعب", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0x990A1022),
                    titleContentColor = TextPrimary,
                    navigationIconContentColor = TextPrimary
                )
            )
        }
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
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    FloatingSpaceCard(
                        glowColor = if (selectedTeam == TeamSide.RED) TeamRed else TeamBlue,
                        floatAmplitudeDp = 2.5f,
                        floatPhaseOffset = 0.2f
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            OutlinedTextField(
                                value = playerName,
                                onValueChange = {
                                    playerName = it
                                    validationError = null
                                },
                                label = { Text("اسمك في المسابقة") },
                                placeholder = { Text("مثال: أحمد") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("player_name_input"),
                                colors = arenaTextFieldColors()
                            )

                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "اختر فريقك",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TeamSelectCard(
                                    title = "الفريق الأحمر",
                                    selected = selectedTeam == TeamSide.RED,
                                    accent = TeamRed,
                                    selectedBg = Color(0xD43B111E),
                                    phaseOffset = 0f,
                                    onClick = { selectedTeam = TeamSide.RED },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("select_team_red")
                                )
                                TeamSelectCard(
                                    title = "الفريق الأزرق",
                                    selected = selectedTeam == TeamSide.BLUE,
                                    accent = TeamBlue,
                                    selectedBg = Color(0xD40E2546),
                                    phaseOffset = 1.6f,
                                    onClick = { selectedTeam = TeamSide.BLUE },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("select_team_blue")
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "نغمة الجرس على جهازك (اضغط للمعاينة)",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            val soundPairs = remember { BuzzerSoundStyle.entries.chunked(2) }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                soundPairs.forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        pair.forEach { style ->
                                            val isSelected = style == selectedSoundStyle
                                            FloatingActionPill(
                                                text = style.arabicLabel,
                                                accentColor = if (isSelected) GoldAccent else Color(0xFF64748B),
                                                containerColor = if (isSelected) GoldAccent.copy(alpha = 0.24f) else Color(0x6610192D),
                                                contentColor = if (isSelected) GoldAccent else TextSecondary,
                                                height = 40.dp,
                                                onClick = { viewModel.selectSoundStyle(style, playPreview = true) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("sound_style_${style.name.lowercase()}")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    validationError?.let { err ->
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BuzzerRedGlow.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, BuzzerRedGlow.copy(alpha = 0.65f))
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodyMedium,
                                color = BuzzerRedGlow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Auto-Discovered Rooms
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Radar,
                                contentDescription = null,
                                tint = BuzzerGreenLight,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "الغرف القريبة على الشبكة",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                        IconButton(onClick = { viewModel.startRoomDiscovery() }) {
                            if (isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = BuzzerGreenLight
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "إعادة البحث",
                                    tint = TextSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (rooms.isEmpty()) {
                        FloatingSpaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            glowColor = TextMuted,
                            floatAmplitudeDp = 2.5f,
                            floatPhaseOffset = 1.1f
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Wifi,
                                    contentDescription = null,
                                    tint = TextMuted,
                                    modifier = Modifier.size(30.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "جاري البحث عن غرفة الحكم على نفس الواي فاي أو الهوتسبوت...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            rooms.forEachIndexed { idx, room ->
                                DiscoveredRoomCard(
                                    room = room,
                                    phaseOffset = idx * 0.8f,
                                    onJoin = {
                                        if (playerName.trim().isEmpty()) {
                                            validationError = "من فضلك اكتب اسمك أولاً قبل دخول الغرفة"
                                        } else {
                                            viewModel.joinRoom(
                                                host = room.host,
                                                port = room.port,
                                                playerName = playerName,
                                                team = selectedTeam
                                            )
                                            onJoinedRoom()
                                        }
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    FloatingSpaceCard(
                        glowColor = TeamBlue,
                        floatAmplitudeDp = 2.8f,
                        floatPhaseOffset = 2.4f
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "أو ادخل بالكود / عنوان IP",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "اكتب كود الغرفة الظاهر في شاشة الحكم (مثل 1F9R3KP أو 192.168.43.1)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            OutlinedTextField(
                                value = manualCode,
                                onValueChange = {
                                    manualCode = it
                                    validationError = null
                                },
                                label = { Text("كود الغرفة أو IP") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("room_code_input"),
                                colors = arenaTextFieldColors()
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            FloatingActionPill(
                                text = "دخول الغرفة",
                                accentColor = TeamBlue,
                                containerColor = TeamBlue,
                                contentColor = Color.White,
                                height = 52.dp,
                                onClick = {
                                    if (playerName.trim().isEmpty()) {
                                        validationError = "من فضلك اكتب اسمك أولاً"
                                        return@FloatingActionPill
                                    }
                                    val ok = viewModel.joinRoomByCodeOrIp(manualCode, playerName, selectedTeam)
                                    if (ok) {
                                        onJoinedRoom()
                                    } else {
                                        validationError = "كود الغرفة أو عنوان IP غير صحيح"
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("join_by_code_button"),
                                leadingIcon = {
                                    Icon(Icons.Filled.Login, contentDescription = null, tint = Color.White)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamSelectCard(
    title: String,
    selected: Boolean,
    accent: Color,
    selectedBg: Color,
    phaseOffset: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingSpaceCard(
        modifier = modifier.height(66.dp),
        glowColor = if (selected) accent else Color(0xFF475569),
        containerColor = if (selected) selectedBg else Color(0xAA10192D),
        cornerRadius = 16.dp,
        floatAmplitudeDp = 2.5f,
        floatPhaseOffset = phaseOffset,
        enableTilt = false,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun DiscoveredRoomCard(
    room: DiscoveredRoom,
    phaseOffset: Float,
    onJoin: () -> Unit
) {
    FloatingSpaceCard(
        modifier = Modifier.fillMaxWidth(),
        glowColor = BuzzerGreenLight,
        floatAmplitudeDp = 3f,
        floatPhaseOffset = phaseOffset,
        onClick = onJoin
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = room.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = "${room.host}:${room.port}",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BuzzerGreenLight.copy(alpha = 0.2f),
                border = BorderStroke(1.dp, BuzzerGreenLight.copy(alpha = 0.6f))
            ) {
                Text(
                    text = "انضمام",
                    style = MaterialTheme.typography.labelLarge,
                    color = BuzzerGreenLight,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}
