package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.BuzzerSoundStyle
import com.example.model.TeamSide
import com.example.ui.components.CollapsibleArenaSection
import com.example.ui.components.ContributionStatPill
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.GameOverBannerCard
import com.example.ui.components.HalfScreenBuzzerPad
import com.example.ui.components.NoAnimationsToggleChip
import com.example.ui.components.SpaceCosmosBackground
import com.example.ui.components.TeamScoreCompactCard
import com.example.ui.components.formatScoreUnits
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ArenaCardElevated
import com.example.ui.theme.ArenaSurface
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.BuzzerRedGlow
import com.example.ui.theme.BuzzerRedLight
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.TeamBlue
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.QuizViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PracticeBuzzerScreen(
    viewModel: QuizViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.practiceState.collectAsStateWithLifecycle()
    val display by viewModel.practiceDisplay.collectAsStateWithLifecycle()
    val isVolumeLow by viewModel.isDeviceVolumeLow.collectAsStateWithLifecycle()
    val selectedSoundStyle by viewModel.selectedSoundStyle.collectAsStateWithLifecycle()
    val noAnimations by viewModel.noAnimations.collectAsStateWithLifecycle()

    var showScoreSection by remember { mutableStateOf(true) }
    var showToneSection by remember { mutableStateOf(true) }

    DisposableEffect(Unit) {
        viewModel.startPracticeMode()
        onDispose { viewModel.stopPracticeMode() }
    }

    val me = state.players.firstOrNull()

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("تجربة الجرس والصوت", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                },
                actions = {
                    NoAnimationsToggleChip(
                        enabled = noAnimations,
                        onToggle = { viewModel.toggleNoAnimations() },
                        compact = true
                    )
                    IconButton(onClick = { viewModel.testBuzzerSound() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "تجربة الصوت",
                            tint = BuzzerGreenLight
                        )
                    }
                    IconButton(onClick = { viewModel.practiceReset() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "تصفير")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ArenaSurface.copy(alpha = 0.92f),
                    titleContentColor = TextPrimary,
                    navigationIconContentColor = TextPrimary,
                    actionIconContentColor = TextPrimary
                )
            )
        }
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
                val pad = if (isCompactWidth) 12.dp else 16.dp

                val anyControlExpanded = showScoreSection || showToneSection
                val controlsPanel: @Composable (Modifier) -> Unit = { mod ->
                    Column(
                        modifier = mod.then(
                            if (anyControlExpanded) Modifier.verticalScroll(rememberScrollState())
                            else Modifier
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isVolumeLow) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AmberWarning.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, AmberWarning)
                            ) {
                                Text(
                                    text = "تنبيه: صوت الميديا منخفض جداً. ارفع الصوت لسماع الجرس بوضوح.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AmberWarning,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                )
                            }
                        }

                        CollapsibleArenaSection(
                            title = "نقاط التجربة",
                            accentColor = GoldAccent,
                            expanded = showScoreSection,
                            onToggle = { showScoreSection = !showScoreSection },
                            summaryText = "${state.teamRedName}: ${formatScoreUnits(state.teamRedScoreUnits)} • ${state.teamBlueName}: ${formatScoreUnits(state.teamBlueScoreUnits)}"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    TeamScoreCompactCard(
                                        teamName = state.teamRedName,
                                        scoreUnits = state.teamRedScoreUnits,
                                        side = TeamSide.RED,
                                        isMyTeam = true,
                                        targetThreshold = state.targetThreshold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TeamScoreCompactCard(
                                        teamName = state.teamBlueName,
                                        scoreUnits = state.teamBlueScoreUnits,
                                        side = TeamSide.BLUE,
                                        targetThreshold = state.targetThreshold,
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
                                        modifier = Modifier.weight(1f)
                                    )
                                    ContributionStatPill(
                                        label = "عدد المشاركات",
                                        value = "${me?.contributionCount ?: 0}",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        if (state.resultStatus.isGameOver) {
                            GameOverBannerCard(
                                snapshot = state,
                                isReferee = true,
                                onPlayAgain = { viewModel.practiceReset() }
                            )
                        } else {
                            CollapsibleArenaSection(
                                title = "نغمة الجرس وتجربة النقاط",
                                accentColor = TeamBlue,
                                expanded = showToneSection,
                                onToggle = { showToneSection = !showToneSection },
                                summaryText = "النغمة: ${selectedSoundStyle.arabicLabel}"
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "اختر نغمة الجرس وجرّبها الآن:",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    val soundPairs = remember { BuzzerSoundStyle.entries.chunked(2) }
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        soundPairs.forEach { pair ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                pair.forEach { style ->
                                                    val isSelected = style == selectedSoundStyle
                                                    FloatingActionPill(
                                                        text = style.arabicLabel,
                                                        accentColor = if (isSelected) GoldAccent else Color(0xFF64748B),
                                                        containerColor = if (isSelected) GoldAccent.copy(alpha = 0.22f) else ArenaCardElevated,
                                                        contentColor = if (isSelected) GoldAccent else TextSecondary,
                                                        height = 38.dp,
                                                        onClick = { viewModel.selectSoundStyle(style, playPreview = true) },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FloatingActionPill(
                                            text = "+1 تجربة",
                                            accentColor = BuzzerGreenLight,
                                            containerColor = BuzzerGreenLight,
                                            contentColor = Color(0xFF060913),
                                            onClick = { viewModel.practiceAdjustScore(1) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        FloatingActionPill(
                                            text = "-1 تجربة",
                                            accentColor = BuzzerRedLight,
                                            containerColor = BuzzerRedLight,
                                            contentColor = Color.White,
                                            onClick = { viewModel.practiceAdjustScore(-1) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 980.dp)
                            .padding(pad),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        controlsPanel(Modifier.weight(if (anyControlExpanded) 1f else 0.48f).fillMaxHeight())
                        HalfScreenBuzzerPad(
                            displayState = display,
                            activeResponderName = state.activeResponderName,
                            activeResponderTeam = state.activeResponderTeam,
                            isGameOver = state.resultStatus.isGameOver,
                            onBuzz = { viewModel.pressPracticeBuzzer() },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 600.dp)
                            .padding(pad),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (anyControlExpanded) {
                            controlsPanel(Modifier.weight(0.92f))
                        } else {
                            controlsPanel(Modifier.fillMaxWidth())
                        }
                        HalfScreenBuzzerPad(
                            displayState = display,
                            activeResponderName = state.activeResponderName,
                            activeResponderTeam = state.activeResponderTeam,
                            isGameOver = state.resultStatus.isGameOver,
                            onBuzz = { viewModel.pressPracticeBuzzer() },
                            modifier = Modifier.weight(if (anyControlExpanded) 1.08f else 1f)
                        )
                    }
                }
            }
        }
    }
}
