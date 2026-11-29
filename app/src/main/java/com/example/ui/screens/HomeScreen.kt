package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.FloatingSpaceCard
import com.example.ui.components.SpaceCosmosBackground
import com.example.ui.theme.ArenaBorder
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.TeamBlue
import com.example.ui.theme.TeamRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun HomeScreen(
    onStartRefereeRoom: (
        roomName: String,
        redName: String,
        blueName: String,
        answerSec: Int,
        cooldownSec: Int,
        targetThreshold: Int
    ) -> Unit,
    onNavigateJoinRoom: () -> Unit,
    onNavigatePractice: () -> Unit
) {
    var showCreateConfig by remember { mutableStateOf(false) }
    var roomName by remember { mutableStateOf("مسابقة الأصدقاء") }
    var redTeamName by remember { mutableStateOf("الفريق الأحمر") }
    var blueTeamName by remember { mutableStateOf("الفريق الأزرق") }
    var answerSec by remember { mutableIntStateOf(5) }
    var cooldownSec by remember { mutableIntStateOf(3) }
    var targetThreshold by remember { mutableIntStateOf(10) }

    val heroTransition = rememberInfiniteTransition(label = "heroFloat")
    val heroPhaseState = heroTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "heroPhase"
    )
    val density = LocalDensity.current
    val heroBobAmpPx = remember(density) { with(density) { 5.dp.toPx() } }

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
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(6.dp))

                    // Floating Hero Emblem
                    Surface(
                        modifier = Modifier
                            .size(94.dp)
                            .graphicsLayer { translationY = sin(heroPhaseState.value) * heroBobAmpPx },
                        shape = CircleShape,
                        color = Color(0xCC0F172A),
                        border = BorderStroke(2.dp, BuzzerGreenLight.copy(alpha = 0.75f)),
                        shadowElevation = 16.dp
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.app_icon_buzzer_1795955736051),
                            contentDescription = "شعار جرس التحدي",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "جرس التحدي",
                        style = MaterialTheme.typography.displayLarge,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "بدون تسجيل دخول • أسرع جرس مسابقات على الشبكة المحلية",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                    ) {
                        RuleChip(text = "$answerSec ث إجابة", color = BuzzerGreenLight)
                        RuleChip(text = "$cooldownSec ث انتظار", color = TeamRed)
                        RuleChip(text = "فوز +$targetThreshold / -$targetThreshold", color = GoldAccent)
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // Floating Card 1: Referee Create Room
                    FloatingSpaceCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_referee_card"),
                        glowColor = GoldAccent,
                        floatAmplitudeDp = 4f,
                        floatPhaseOffset = 0.2f,
                        onClick = { showCreateConfig = !showCreateConfig }
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    modifier = Modifier.size(52.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    color = GoldAccent.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Gavel,
                                            contentDescription = "الحكم",
                                            tint = GoldAccent,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "أنا الحكم — إنشاء غرفة",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "استضف الغرفة، احسب نقاط الفريقين ومساهمات اللاعبين",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                }
                            }

                            AnimatedVisibility(visible = showCreateConfig) {
                                Column(modifier = Modifier.padding(top = 18.dp)) {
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
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = redTeamName,
                                            onValueChange = { redTeamName = it },
                                            label = { Text("الفريق الأول") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            colors = arenaTextFieldColors(TeamRed)
                                        )
                                        OutlinedTextField(
                                            value = blueTeamName,
                                            onValueChange = { blueTeamName = it },
                                            label = { Text("الفريق الثاني") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            colors = arenaTextFieldColors(TeamBlue)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    RulePresetSelector(
                                        label = "وقت الإجابة (الأخضر)",
                                        options = listOf(3, 5, 7, 10),
                                        selected = answerSec,
                                        formatOption = { "$it ث" },
                                        accentColor = BuzzerGreenLight,
                                        onSelect = { answerSec = it }
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    RulePresetSelector(
                                        label = "وقت الانتظار (الأحمر)",
                                        options = listOf(2, 3, 5),
                                        selected = cooldownSec,
                                        formatOption = { "$it ث" },
                                        accentColor = TeamRed,
                                        onSelect = { cooldownSec = it }
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    RulePresetSelector(
                                        label = "نقاط الفوز والخسارة",
                                        options = listOf(5, 10, 15, 20),
                                        selected = targetThreshold,
                                        formatOption = { "±$it" },
                                        accentColor = GoldAccent,
                                        onSelect = { targetThreshold = it }
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    FloatingActionPill(
                                        text = "ابدأ الغرفة الآن",
                                        accentColor = GoldAccent,
                                        containerColor = GoldAccent,
                                        contentColor = Color(0xFF060913),
                                        height = 52.dp,
                                        onClick = {
                                            onStartRefereeRoom(
                                                roomName,
                                                redTeamName,
                                                blueTeamName,
                                                answerSec,
                                                cooldownSec,
                                                targetThreshold
                                            )
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("start_room_button"),
                                        leadingIcon = {
                                            Icon(
                                                Icons.Filled.PlayArrow,
                                                contentDescription = null,
                                                tint = Color(0xFF060913)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Floating Card 2: Player Join Room
                    FloatingSpaceCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_player_card"),
                        glowColor = TeamBlue,
                        floatAmplitudeDp = 4f,
                        floatPhaseOffset = 1.9f,
                        onClick = onNavigateJoinRoom
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.size(52.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = TeamBlue.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, TeamBlue.copy(alpha = 0.45f))
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.GroupAdd,
                                        contentDescription = "دخول لاعب",
                                        tint = TeamBlue,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "أنا لاعب — دخول غرفة",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "اكتب اسمك، اختر فريقك، واستعد للضغط على الجرس",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = TeamBlue
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Floating Card 3: Single-Device Practice & Sound Check
                    FloatingSpaceCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_practice_button"),
                        glowColor = BuzzerGreenLight,
                        floatAmplitudeDp = 3f,
                        floatPhaseOffset = 3.5f,
                        onClick = onNavigatePractice
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TouchApp,
                                contentDescription = null,
                                tint = BuzzerGreenLight
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "تجربة الجرس والصوت (على نفس الجهاز)",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Outlined.VolumeUp,
                                contentDescription = null,
                                tint = BuzzerGreenLight,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "تلميح: للعب الجماعي، وصّل جميع الأجهزة بنفس شبكة الواي فاي أو نقطة اتصال (Hotspot) هاتف الحكم.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        }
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
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { opt ->
                val isSelected = opt == selected
                FloatingActionPill(
                    text = formatOption(opt),
                    accentColor = if (isSelected) accentColor else Color(0xFF64748B),
                    containerColor = if (isSelected) accentColor.copy(alpha = 0.28f) else Color(0x6610192D),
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
private fun RuleChip(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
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
