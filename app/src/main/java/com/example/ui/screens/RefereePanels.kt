package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.BuzzerGateMode
import com.example.model.GameStateSnapshot
import com.example.model.PlayerInfo
import com.example.model.ScoreMath
import com.example.model.TeamSide
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.FloatingSpaceCard
import com.example.ui.components.formatScoreUnits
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
import com.example.ui.theme.TeamBlueDark
import com.example.ui.theme.TeamRed
import com.example.ui.theme.TeamRedDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.net.URLEncoder

/**
 * Embedded Google Search AI Mode question browser so the Referee can read/ask AI Mode
 * questions in the top half while running buzzers and scores in the bottom half.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleAiQuestionsPane(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val aiModeHomeUrl = "https://www.google.com/search?udm=50"
    var queryText by remember { mutableStateOf("") }
    var loadProgress by remember { mutableIntStateOf(100) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun searchInAiMode(rawQuery: String) {
        val q = rawQuery.trim()
        val url = if (q.isEmpty()) {
            aiModeHomeUrl
        } else {
            val encoded = URLEncoder.encode(q, "UTF-8")
            "https://www.google.com/search?udm=50&q=$encoded"
        }
        webViewRef?.loadUrl(url)
    }

    FloatingSpaceCard(
        modifier = modifier.fillMaxWidth(),
        glowColor = TeamBlue,
        cornerRadius = 18.dp,
        floatAmplitudeDp = 0f,
        enableTilt = false
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact browser controls bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xCC0D1528))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = { webViewRef?.goBack() },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "رجوع في المتصفح",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { webViewRef?.goForward() },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "تقدم في المتصفح",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { webViewRef?.reload() },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "تحديث",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                OutlinedTextField(
                    value = queryText,
                    onValueChange = { queryText = it },
                    placeholder = { Text("اكتب موضوع الأسئلة في AI Mode...", style = MaterialTheme.typography.labelSmall) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { searchInAiMode(queryText) }),
                    trailingIcon = {
                        IconButton(onClick = { searchInAiMode(queryText) }) {
                            Icon(Icons.Filled.Search, contentDescription = "بحث", tint = TeamBlue, modifier = Modifier.size(18.dp))
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = arenaTextFieldColors(TeamBlue)
                )

                IconButton(
                    onClick = { webViewRef?.loadUrl(aiModeHomeUrl) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = "الرئيسية AI Mode",
                        tint = GoldAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = {
                        val currentUrl = webViewRef?.url ?: aiModeHomeUrl
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
                        }
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "فتح في متصفح خارجي",
                        tint = BuzzerGreenLight,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AiBrowserProgressBar(progressProvider = { loadProgress })

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        CookieManager.getInstance().setAcceptCookie(true)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val scheme = request?.url?.scheme?.lowercase()
                                return scheme != "http" && scheme != "https"
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                            }
                        }
                        loadUrl(aiModeHomeUrl)
                        webViewRef = this
                    }
                },
                onRelease = { view ->
                    view.stopLoading()
                    view.clearHistory()
                    view.removeAllViews()
                    view.destroy()
                }
            )
        }
    }
}

@Composable
private fun AiBrowserProgressBar(progressProvider: () -> Int) {
    val progress = progressProvider()
    if (progress in 1..99) {
        LinearProgressIndicator(
            progress = { progress / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp),
            color = TeamBlue,
            trackColor = Color.Transparent
        )
    }
}

/**
 * Live Referee Analytics HUD showing leading team, live MVP, unassigned pool,
 * and cross-platform iPhone/Browser Safari join URL.
 */
@Composable
fun LiveAnalyticsHudCard(
    state: GameStateSnapshot,
    webJoinUrl: String?,
    onCopyWebUrl: (String) -> Unit
) {
    val leader = state.leadingTeam()
    val marginUnits = state.leadMarginUnits()
    val leaderText = when (leader) {
        TeamSide.RED -> "${state.teamRedName} متقدم بـ ${formatScoreUnits(marginUnits)}"
        TeamSide.BLUE -> "${state.teamBlueName} متقدم بـ ${formatScoreUnits(marginUnits)}"
        null -> "تعادل بين الفريقين (${formatScoreUnits(state.teamRedScoreUnits)})"
    }
    val leaderColor = when (leader) {
        TeamSide.RED -> TeamRed
        TeamSide.BLUE -> TeamBlue
        null -> GoldAccent
    }
    val mvp = state.mvpPlayer()
    val unassignedRed = state.unassignedTeamUnits(TeamSide.RED)
    val unassignedBlue = state.unassignedTeamUnits(TeamSide.BLUE)

    FloatingSpaceCard(
        modifier = Modifier.fillMaxWidth(),
        glowColor = leaderColor,
        cornerRadius = 18.dp,
        floatAmplitudeDp = 2.0f,
        floatPhaseOffset = 0.5f,
        enableTilt = false
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = leaderColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, leaderColor.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EmojiEvents,
                            contentDescription = null,
                            tint = leaderColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = leaderText,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = GoldAccent.copy(alpha = 0.13f),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = GoldAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        val mvpLabel = if (mvp != null) {
                            "MVP: ${mvp.name} (${formatScoreUnits(mvp.contributionUnits)})"
                        } else {
                            "MVP: بانتظار أول نقطة"
                        }
                        Text(
                            text = mvpLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (mvp != null) GoldAccent else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (unassignedRed != 0 || unassignedBlue != 0) {
                Text(
                    text = "رصيد غير موزع للاعبين: ${state.teamRedName} (${formatScoreUnits(unassignedRed)}) • ${state.teamBlueName} (${formatScoreUnits(unassignedBlue)})",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (webJoinUrl != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onCopyWebUrl(webJoinUrl) },
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0x7310192D),
                    border = BorderStroke(1.dp, TeamBlue.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhoneIphone,
                            contentDescription = null,
                            tint = TeamBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "رابط الآيفون وأي جهاز (افتحه في Safari/المتصفح):",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            Text(
                                text = webJoinUrl,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                color = TeamBlue
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "نسخ الرابط",
                            tint = TeamBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 4-Mode Direct Buzzer Gate Controller + Auto-Lock After Turn Switch.
 */
@Composable
fun BuzzerGateControlCard(
    gateMode: BuzzerGateMode,
    autoLockAfterTurn: Boolean,
    redName: String,
    blueName: String,
    onSelectGate: (BuzzerGateMode) -> Unit,
    onToggleAutoLock: (Boolean) -> Unit
) {
    val activeColor = when (gateMode) {
        BuzzerGateMode.OPEN_ALL -> BuzzerGreenLight
        BuzzerGateMode.LOCKED_ALL -> BuzzerRedGlow
        BuzzerGateMode.RED_ONLY -> TeamRed
        BuzzerGateMode.BLUE_ONLY -> TeamBlue
    }

    FloatingSpaceCard(
        modifier = Modifier.fillMaxWidth(),
        glowColor = activeColor,
        cornerRadius = 18.dp,
        floatAmplitudeDp = 1.8f,
        floatPhaseOffset = 0.8f,
        enableTilt = false
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (gateMode == BuzzerGateMode.OPEN_ALL) Icons.Filled.LockOpen else Icons.Filled.Lock,
                        contentDescription = null,
                        tint = activeColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "التحكم في الجرس: ${gateMode.arabicLabel}",
                        style = MaterialTheme.typography.labelLarge,
                        color = activeColor
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "قفل تلقائي",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Switch(
                        checked = autoLockAfterTurn,
                        onCheckedChange = onToggleAutoLock,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ArenaBg,
                            checkedTrackColor = GoldAccent
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GatePill(
                    label = "فتح للكل",
                    selected = gateMode == BuzzerGateMode.OPEN_ALL,
                    color = BuzzerGreenLight,
                    onClick = { onSelectGate(BuzzerGateMode.OPEN_ALL) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gate_open_all")
                )
                GatePill(
                    label = "قفل للكل",
                    selected = gateMode == BuzzerGateMode.LOCKED_ALL,
                    color = BuzzerRedGlow,
                    onClick = { onSelectGate(BuzzerGateMode.LOCKED_ALL) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gate_locked_all")
                )
                GatePill(
                    label = "${redName.take(8)} فقط",
                    selected = gateMode == BuzzerGateMode.RED_ONLY,
                    color = TeamRed,
                    onClick = { onSelectGate(BuzzerGateMode.RED_ONLY) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gate_red_only")
                )
                GatePill(
                    label = "${blueName.take(8)} فقط",
                    selected = gateMode == BuzzerGateMode.BLUE_ONLY,
                    color = TeamBlue,
                    onClick = { onSelectGate(BuzzerGateMode.BLUE_ONLY) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gate_blue_only")
                )
            }
        }
    }
}

@Composable
private fun GatePill(
    label: String,
    selected: Boolean,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingActionPill(
        text = label,
        accentColor = if (selected) color else Color(0xFF64748B),
        containerColor = if (selected) color.copy(alpha = 0.28f) else Color(0x6610192D),
        contentColor = if (selected) color else TextSecondary,
        height = 38.dp,
        onClick = onClick,
        modifier = modifier
    )
}

/**
 * Dialog to split points (including 0.5 / 0.33 / 0.25 fractions) evenly across multiple players
 * on the same team, either adding to the team score or allocating from the team's unassigned pool.
 */
@Composable
fun SplitPointsDialog(
    state: GameStateSnapshot,
    initialTeam: TeamSide,
    onDismiss: () -> Unit,
    onConfirmSplit: (team: TeamSide, playerIds: List<String>, totalUnits: Int, addToTeamScore: Boolean) -> Unit
) {
    var team by remember { mutableStateOf(initialTeam) }
    val teamPlayers = remember(state.players, team) {
        state.players.filter { it.team == team }
    }
    val selectedIds = remember(team) {
        mutableStateListOf<String>().apply {
            addAll(state.players.filter { it.team == team }.take(2).map { it.id })
        }
    }
    var totalUnits by remember { mutableIntStateOf(100) } // Default +1.00
    var addToTeamScore by remember { mutableStateOf(true) }

    val unassigned = state.unassignedTeamUnits(team)
    val poolValid = addToTeamScore || (totalUnits > 0 && totalUnits <= unassigned)
    val canApply = selectedIds.isNotEmpty() && totalUnits != 0 && poolValid

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ArenaSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CallSplit, contentDescription = null, tint = GoldAccent)
                Spacer(modifier = Modifier.width(8.dp))
                Text("تقسيم نقطة بين أكثر من لاعب", color = TextPrimary)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = team == TeamSide.RED,
                        onClick = { team = TeamSide.RED },
                        label = { Text(state.teamRedName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TeamRedDark,
                            selectedLabelColor = TeamRed
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = team == TeamSide.BLUE,
                        onClick = { team = TeamSide.BLUE },
                        label = { Text(state.teamBlueName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TeamBlueDark,
                            selectedLabelColor = TeamBlue
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Point value stepper & presets (0.5 steps)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    IconButton(
                        onClick = { totalUnits -= 50 },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(BuzzerRedLight.copy(alpha = 0.2f))
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = "إنقاص 0.5", tint = BuzzerRedGlow)
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = formatScoreUnits(totalUnits),
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp,
                        color = if (totalUnits >= 0) BuzzerGreenLight else BuzzerRedGlow
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    IconButton(
                        onClick = { totalUnits += 50 },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(BuzzerGreenLight.copy(alpha = 0.2f))
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "زيادة 0.5", tint = BuzzerGreenLight)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(-100, 50, 100, 200, 300).forEach { preset ->
                        FloatingActionPill(
                            text = formatScoreUnits(preset),
                            accentColor = if (preset > 0) BuzzerGreenLight else BuzzerRedGlow,
                            contentColor = if (preset > 0) BuzzerGreenLight else BuzzerRedGlow,
                            height = 34.dp,
                            onClick = { totalUnits = preset },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Consistency mode selector
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FloatingActionPill(
                        text = "إضافة للفريق وتقسيمها على المختارين",
                        accentColor = if (addToTeamScore) GoldAccent else Color(0xFF64748B),
                        containerColor = if (addToTeamScore) GoldAccent.copy(alpha = 0.24f) else Color(0x6610192D),
                        contentColor = if (addToTeamScore) GoldAccent else TextSecondary,
                        height = 38.dp,
                        onClick = { addToTeamScore = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                    FloatingActionPill(
                        text = "توزيع من الرصيد الحر للفريق (المتاح: ${formatScoreUnits(unassigned)})",
                        accentColor = if (!addToTeamScore) TeamBlue else Color(0xFF64748B),
                        containerColor = if (!addToTeamScore) TeamBlue.copy(alpha = 0.24f) else Color(0x6610192D),
                        contentColor = if (!addToTeamScore) TeamBlue else TextSecondary,
                        height = 38.dp,
                        onClick = { addToTeamScore = false },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!poolValid) {
                    Text(
                        text = "لا يمكن توزيع أكثر من الرصيد الحر للفريق (${formatScoreUnits(unassigned)}).",
                        style = MaterialTheme.typography.labelSmall,
                        color = BuzzerRedGlow
                    )
                }

                if (teamPlayers.isEmpty()) {
                    Text("لا يوجد لاعبون في هذا الفريق بعد.", color = TextSecondary)
                } else {
                    Text(
                        text = "اختر اللاعبين المشاركين (${selectedIds.size}):",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(teamPlayers, key = { it.id }) { p ->
                            val isChecked = selectedIds.contains(p.id)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isChecked) ArenaCardElevated else ArenaCard,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (isChecked) selectedIds.remove(p.id) else selectedIds.add(p.id)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            if (checked) {
                                                if (!selectedIds.contains(p.id)) selectedIds.add(p.id)
                                            } else {
                                                selectedIds.remove(p.id)
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = GoldAccent)
                                    )
                                    Text(
                                        text = p.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = formatScoreUnits(p.contributionUnits),
                                        fontFamily = MonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    if (selectedIds.isNotEmpty() && totalUnits != 0) {
                        val approxShare = totalUnits / selectedIds.size
                        Text(
                            text = "نصيب كل لاعب ≈ ${formatScoreUnits(approxShare)} نقطة",
                            style = MaterialTheme.typography.labelSmall,
                            color = BuzzerGreenLight,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (canApply) onConfirmSplit(team, selectedIds.toList(), totalUnits, addToTeamScore)
                },
                enabled = canApply,
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = ArenaBg)
            ) {
                Text("تطبيق التقسيم")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = TextPrimary)
            }
        }
    )
}

/**
 * Custom player adjustment dialog enforcing strict Team-vs-Player consistency:
 * Referee chooses between adjusting BOTH Player+Team together, OR attributing from the
 * team's unassigned pool (strictly capped so a player never exceeds available team points).
 */
@Composable
fun PlayerCustomUnitsDialog(
    player: PlayerInfo,
    teamScoreUnits: Int,
    unassignedTeamUnits: Int,
    onDismiss: () -> Unit,
    onConfirmBoth: (deltaUnits: Int) -> Unit,
    onConfirmFromPool: (deltaUnits: Int) -> Unit
) {
    var deltaUnits by remember { mutableIntStateOf(100) } // +1.0
    var applyToTeamToo by remember { mutableStateOf(true) }

    val poolAllowed = applyToTeamToo || (
        deltaUnits != 0 && (
            deltaUnits < 0 ||
                (deltaUnits <= unassignedTeamUnits && (teamScoreUnits < 0 || player.contributionUnits + deltaUnits <= teamScoreUnits))
            )
        )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ArenaSurface,
        title = { Text("تعديل مساهمة ${player.name}", color = TextPrimary) },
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
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(BuzzerRedLight.copy(alpha = 0.2f))
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = "إنقاص 0.5", tint = BuzzerRedGlow)
                    }

                    Text(
                        text = formatScoreUnits(deltaUnits),
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 32.sp,
                        color = if (deltaUnits >= 0) BuzzerGreenLight else BuzzerRedGlow
                    )

                    IconButton(
                        onClick = { deltaUnits += 50 },
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(BuzzerGreenLight.copy(alpha = 0.2f))
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "زيادة 0.5", tint = BuzzerGreenLight)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(-200, -100, -50, 50, 100, 200).forEach { preset ->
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

                FloatingActionPill(
                    text = "تعديل اللاعب والفريق معاً (تطابق تلقائي)",
                    accentColor = if (applyToTeamToo) GoldAccent else Color(0xFF64748B),
                    containerColor = if (applyToTeamToo) GoldAccent.copy(alpha = 0.24f) else Color(0x6610192D),
                    contentColor = if (applyToTeamToo) GoldAccent else TextSecondary,
                    height = 38.dp,
                    onClick = { applyToTeamToo = true },
                    modifier = Modifier.fillMaxWidth()
                )
                FloatingActionPill(
                    text = "نسب من الرصيد الحر للفريق فقط (المتاح: ${formatScoreUnits(unassignedTeamUnits)})",
                    accentColor = if (!applyToTeamToo) TeamBlue else Color(0xFF64748B),
                    containerColor = if (!applyToTeamToo) TeamBlue.copy(alpha = 0.24f) else Color(0x6610192D),
                    contentColor = if (!applyToTeamToo) TeamBlue else TextSecondary,
                    height = 38.dp,
                    onClick = { applyToTeamToo = false },
                    modifier = Modifier.fillMaxWidth()
                )

                if (!poolAllowed) {
                    Text(
                        text = "غير متاح: يجب ألا تتجاوز مساهمة اللاعب رصيد الفريق (${formatScoreUnits(teamScoreUnits)}) أو الرصيد الحر (${formatScoreUnits(unassignedTeamUnits)}).",
                        style = MaterialTheme.typography.labelSmall,
                        color = BuzzerRedGlow,
                        textAlign = TextAlign.Center
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (deltaUnits != 0 && poolAllowed) {
                        if (applyToTeamToo) onConfirmBoth(deltaUnits) else onConfirmFromPool(deltaUnits)
                    }
                },
                enabled = deltaUnits != 0 && poolAllowed,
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
