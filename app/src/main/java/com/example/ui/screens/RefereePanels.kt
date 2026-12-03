package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.BuzzerGateMode
import com.example.model.GameMode
import com.example.model.GameStateSnapshot
import com.example.model.PlayerInfo
import com.example.model.RoomConnectionMode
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
import com.example.ui.theme.TeamPalette
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.AiWebViewLifecycleController
import com.example.util.AiWebViewTarget
import com.example.util.ltr
import java.net.URLEncoder

/**
 * Creates and owns a single persistent WebView for the "الأسئلة" tab at RefereeScreen root.
 * Pauses timers and hides visibility cleanly when switching back to "اللعبة" so neither
 * tab drops frames or freezes.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun rememberPersistentAiWebView(
    initialUrl: String,
    isTabVisible: Boolean,
    onUrlUpdated: (String) -> Unit,
    onProgressChanged: (Int) -> Unit
): WebView {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnUrlUpdated by rememberUpdatedState(onUrlUpdated)
    val currentOnProgressChanged by rememberUpdatedState(onProgressChanged)

    val webView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = false
                loadWithOverviewMode = false
                cacheMode = WebSettings.LOAD_DEFAULT
                mediaPlaybackRequiresUserGesture = true
                allowFileAccess = false
                allowContentAccess = false
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = true
                // Strip '; wv' so Google Sign-In stays logged in across restarts.
                val defaultUa = userAgentString ?: ""
                if (defaultUa.isNotBlank()) {
                    userAgentString = defaultUa
                        .replace("; wv)", ")")
                        .replace("; wv;", ";")
                        .replace("Version/4.0 ", "")
                }
            }
            val targetWebView = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(targetWebView, true)
                flush()
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val scheme = request?.url?.scheme?.lowercase()
                    return scheme != "http" && scheme != "https"
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    if (!url.isNullOrBlank()) {
                        currentOnUrlUpdated(url)
                    }
                    CookieManager.getInstance().flush()
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (!url.isNullOrBlank()) {
                        currentOnUrlUpdated(url)
                    }
                    CookieManager.getInstance().flush()
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    currentOnProgressChanged(newProgress)
                }
            }
            loadUrl(initialUrl.ifBlank { "https://www.google.com/search?udm=50" })
        }
    }

    val controller = remember(webView) {
        AiWebViewLifecycleController(
            target = object : AiWebViewTarget {
                override fun setVisible(visible: Boolean) {
                    webView.visibility = if (visible) View.VISIBLE else View.GONE
                }

                override fun onResume() {
                    webView.onResume()
                }

                override fun onPause() {
                    webView.onPause()
                }

                override fun resumeTimers() {
                    webView.resumeTimers()
                }

                override fun pauseTimers() {
                    webView.pauseTimers()
                }

                override fun flushCookies() {
                    CookieManager.getInstance().flush()
                }

                override fun saveCurrentUrl() {
                    webView.url?.let { currentOnUrlUpdated(it) }
                }
            }
        )
    }

    LaunchedEffect(controller, isTabVisible) {
        controller.onTabVisibilityChanged(isTabVisible)
    }

    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> controller.onHostResume()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> controller.onHostPauseOrStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            CookieManager.getInstance().flush()
            webView.url?.let { currentOnUrlUpdated(it) }
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.removeAllViews()
            webView.destroy()
        }
    }

    return webView
}

internal fun readKhammenPromptAsset(context: Context): String? = runCatching {
    context.assets.open("khammen_prompt.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
        .trim()
        .takeIf { it.isNotEmpty() }
}.getOrNull()

/**
 * Full-height Google Search AI Mode tab inside a plain Column (never inside a LazyColumn).
 * Stays mounted once opened and toggles visibility/timers cleanly when switching tabs.
 */
@Composable
fun GoogleAiQuestionsPane(
    webView: WebView,
    isTabVisible: Boolean,
    queryText: String,
    onQueryTextChange: (String) -> Unit,
    loadProgress: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val aiModeHomeUrl = "https://www.google.com/search?udm=50"

    fun searchInAiMode(rawQuery: String) {
        val q = rawQuery.trim()
        val url = if (q.isEmpty()) {
            aiModeHomeUrl
        } else {
            val encoded = URLEncoder.encode(q, "UTF-8")
            "https://www.google.com/search?udm=50&q=$encoded"
        }
        webView.loadUrl(url)
    }

    fun openExternalBrowser() {
        val currentUrl = webView.url ?: aiModeHomeUrl
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    fun copyKhammenPrompt() {
        val promptText = readKhammenPromptAsset(context)
        if (promptText == null) {
            Toast.makeText(
                context,
                "أضف ملف assets/khammen_prompt.txt أولاً",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("Khammen Prompt", promptText))
        Toast.makeText(context, "اتنسخ", Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = if (isTabVisible) {
            modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp))
                .background(ArenaCard)
                .border(1.25.dp, TeamBlue.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                .testTag("google_ai_questions_pane")
        } else {
            Modifier.size(0.dp)
        }
    ) {
        if (isTabVisible) {
            // Compact navigation & search bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ArenaSurface)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = { if (webView.canGoBack()) webView.goBack() },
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
                    onClick = { if (webView.canGoForward()) webView.goForward() },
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
                    onClick = { webView.reload() },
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
                    onValueChange = onQueryTextChange,
                    placeholder = {
                        Text(
                            "اسأل Google AI Mode...",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { searchInAiMode(queryText) }),
                    trailingIcon = {
                        IconButton(onClick = { searchInAiMode(queryText) }) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "بحث",
                                tint = TeamBlue,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    colors = arenaTextFieldColors(TeamBlue)
                )

                IconButton(
                    onClick = { webView.loadUrl(aiModeHomeUrl) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = "الرئيسية AI Mode",
                        tint = GoldAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Quick actions row: Open in external browser & Copy Khammen prompt
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ArenaCardElevated)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FloatingActionPill(
                    text = "افتح في المتصفح",
                    accentColor = BuzzerGreenLight,
                    containerColor = BuzzerGreenLight.copy(alpha = 0.16f),
                    contentColor = BuzzerGreenLight,
                    height = 34.dp,
                    onClick = { openExternalBrowser() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_ai_external_browser_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "افتح في المتصفح",
                            tint = BuzzerGreenLight,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                )
                FloatingActionPill(
                    text = "انسخ برومبت خمّن",
                    accentColor = GoldAccent,
                    containerColor = GoldAccent.copy(alpha = 0.16f),
                    contentColor = GoldAccent,
                    height = 34.dp,
                    onClick = { copyKhammenPrompt() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("copy_khammen_prompt_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "انسخ برومبت خمّن",
                            tint = GoldAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                )
            }

            HorizontalDivider(color = ArenaBorder)
            AiBrowserProgressBar(progressProvider = { loadProgress })
        }

        AndroidView(
            modifier = if (isTabVisible) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            } else {
                Modifier.size(0.dp)
            },
            factory = {
                (webView.parent as? ViewGroup)?.removeView(webView)
                webView.layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                webView
            },
            onRelease = { view ->
                CookieManager.getInstance().flush()
                (view.parent as? ViewGroup)?.removeView(view)
            }
        )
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
 * Live Referee Analytics HUD showing leading team, live MVP, and unassigned pool.
 */
@Composable
fun LiveAnalyticsHudCard(
    state: GameStateSnapshot,
    roomCode: String?,
    localIp: String?,
    port: Int,
    onCopyRoomCode: (String) -> Unit,
    onRefreshIp: () -> Unit,
    showRoomCodeBanner: Boolean = true,
    connectionMode: RoomConnectionMode = RoomConnectionMode.ONLINE
) {
    val isSolo = state.mode == GameMode.SOLO
    val activeTeams = state.activeTeams()
    val leader = state.leadingTeam()
    val marginUnits = state.leadMarginUnits()
    val rankedSolo = remember(state.players, state.mode) {
        if (isSolo) state.rankedPlayers() else emptyList()
    }
    val leaderText = if (isSolo) {
        val top = rankedSolo.firstOrNull()
        val second = rankedSolo.getOrNull(1)
        when {
            top == null -> "بانتظار اللاعبين"
            second == null || top.contributionUnits > second.contributionUnits ->
                "#1 ${top.name} (${formatScoreUnits(top.contributionUnits)})"
            else -> "تعادل في الصدارة (${formatScoreUnits(top.contributionUnits)})"
        }
    } else {
        val maxScore = activeTeams.maxOfOrNull { state.teamScoreUnits(it) } ?: 0
        if (leader != null) {
            "${state.teamName(leader)} متقدم بـ ${formatScoreUnits(marginUnits)}"
        } else {
            "تعادل (${formatScoreUnits(maxScore)})"
        }
    }
    val leaderColor = if (isSolo) GoldAccent else (leader?.let { TeamPalette.colorFor(it) } ?: GoldAccent)
    val mvp = state.mvpPlayer()
    val unassignedList = remember(state.players, state.teamScoresUnits, state.teamCount, state.mode) {
        if (isSolo) {
            emptyList()
        } else {
            activeTeams.mapNotNull { t ->
                val u = state.unassignedTeamUnits(t)
                if (u != 0) "${state.teamName(t)} (${formatScoreUnits(u)})" else null
            }
        }
    }
    val eliminatedNames = remember(state) {
        if (isSolo) {
            state.players.filter { state.isPlayerEliminated(it.id) }.map { it.name }
        } else {
            activeTeams.filter { state.isTeamEliminated(it) }.map { state.teamName(it) }
        }
    }

    FloatingSpaceCard(
        modifier = Modifier.fillMaxWidth(),
        glowColor = leaderColor,
        cornerRadius = 16.dp
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            val isTight = maxWidth < 340.dp
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (showRoomCodeBanner && !roomCode.isNullOrBlank()) {
                    val isOnline = connectionMode == RoomConnectionMode.ONLINE
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onCopyRoomCode(roomCode) }
                            .testTag("referee_room_code_card"),
                        shape = RoundedCornerShape(12.dp),
                        color = GoldAccent.copy(alpha = 0.14f),
                        border = BorderStroke(1.2.dp, GoldAccent.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isOnline) Icons.Filled.Cloud else Icons.Filled.Wifi,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "كود الغرفة (أعطه للاعبين):",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                                Text(
                                    text = if (isOnline || localIp == null) {
                                        ltr(roomCode)
                                    } else {
                                        "${ltr(roomCode)}  •  ${ltr("$localIp:$port")}"
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        textDirection = TextDirection.Ltr
                                    ),
                                    color = GoldAccent
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "نسخ كود الغرفة",
                                tint = GoldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else if (showRoomCodeBanner && connectionMode == RoomConnectionMode.LAN) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onRefreshIp() }
                            .testTag("referee_refresh_ip_card"),
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x33F59E0B),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Wifi,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "شغّل الواي فاي أو الهوتسبوت ليظهر كود الغرفة (اضغط للتحديث)",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFDE68A),
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "تحديث الكود",
                                tint = GoldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                val mvpLabel = if (mvp != null) {
                    "MVP: ${mvp.name} (${formatScoreUnits(mvp.contributionUnits)})"
                } else {
                    "MVP: بانتظار أول نقطة"
                }

                if (isTight) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HudBadge(
                            icon = Icons.Filled.EmojiEvents,
                            text = leaderText,
                            tint = leaderColor,
                            textColor = TextPrimary,
                            modifier = Modifier.fillMaxWidth()
                        )
                        HudBadge(
                            icon = Icons.Filled.CheckCircle,
                            text = mvpLabel,
                            tint = GoldAccent,
                            textColor = if (mvp != null) GoldAccent else TextSecondary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HudBadge(
                            icon = Icons.Filled.EmojiEvents,
                            text = leaderText,
                            tint = leaderColor,
                            textColor = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        HudBadge(
                            icon = Icons.Filled.CheckCircle,
                            text = mvpLabel,
                            tint = GoldAccent,
                            textColor = if (mvp != null) GoldAccent else TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (unassignedList.isNotEmpty()) {
                    Text(
                        text = "رصيد غير موزع للاعبين: ${unassignedList.joinToString(" • ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (eliminatedNames.isNotEmpty()) {
                    Text(
                        text = if (isSolo) {
                            "المستبعدون: ${eliminatedNames.joinToString("، ")}"
                        } else {
                            "الفرق المستبعدة: ${eliminatedNames.joinToString("، ")}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = BuzzerRedGlow,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HudBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = tint.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuzzerGateControlCard(
    gateMode: BuzzerGateMode,
    gateAllowedTeams: Set<TeamSide> = emptySet(),
    autoLockAfterTurn: Boolean,
    pointMultiplier: Int = 1,
    blockWrongPlayerForRound: Boolean = false,
    mode: GameMode = GameMode.TEAMS,
    activeTeams: List<TeamSide> = TeamSide.activeFor(2),
    teamNameProvider: (TeamSide) -> String = { it.defaultArabicName },
    onSelectGate: (BuzzerGateMode, Set<TeamSide>) -> Unit,
    onToggleAutoLock: (Boolean) -> Unit,
    onSelectMultiplier: (Int) -> Unit = {},
    onToggleBlockWrongForRound: (Boolean) -> Unit = {}
) {
    val activeColor = when (gateMode) {
        BuzzerGateMode.OPEN_ALL -> BuzzerGreenLight
        BuzzerGateMode.LOCKED_ALL -> BuzzerRedGlow
        BuzzerGateMode.TEAMS_ONLY -> gateAllowedTeams.firstOrNull { it in activeTeams }?.let {
            TeamPalette.colorFor(it)
        } ?: GoldAccent
    }
    val allowedActive = activeTeams.filter { it in gateAllowedTeams }
    val statusLabel = when (gateMode) {
        BuzzerGateMode.OPEN_ALL -> "مفتوح للجميع"
        BuzzerGateMode.LOCKED_ALL -> "مقفل على الجميع"
        BuzzerGateMode.TEAMS_ONLY -> when {
            allowedActive.isEmpty() -> "مقفل على الجميع"
            allowedActive.size == 1 -> "مفتوح لـ ${teamNameProvider(allowedActive.first())} فقط"
            else -> "مفتوح لـ ${allowedActive.joinToString(" و ") { teamNameProvider(it) }}"
        }
    }

    FloatingSpaceCard(
        modifier = Modifier.fillMaxWidth(),
        glowColor = activeColor,
        cornerRadius = 14.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (gateMode == BuzzerGateMode.OPEN_ALL) Icons.Filled.LockOpen else Icons.Filled.Lock,
                        contentDescription = null,
                        tint = activeColor,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = activeColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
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

            // Round rule: lock wrong responder until Next Question + Point Multiplier (x1/x2/x3)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ArenaCardElevated,
                border = BorderStroke(1.dp, ArenaBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "قفل المخطئ حتى السؤال التالي",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (blockWrongPlayerForRound) GoldAccent else TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = blockWrongPlayerForRound,
                            onCheckedChange = onToggleBlockWrongForRound,
                            modifier = Modifier.testTag("block_wrong_for_round_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ArenaBg,
                                checkedTrackColor = BuzzerRedGlow
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "مضاعف النقاط:",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (pointMultiplier > 1) GoldAccent else TextSecondary
                        )
                        listOf(1, 2, 3).forEach { mult ->
                            val isSelected = pointMultiplier == mult
                            val multColor = when (mult) {
                                3 -> BuzzerRedGlow
                                2 -> GoldAccent
                                else -> BuzzerGreenLight
                            }
                            FloatingActionPill(
                                text = "x$mult",
                                accentColor = if (isSelected) multColor else Color(0xFF64748B),
                                containerColor = if (isSelected) multColor.copy(alpha = 0.24f) else ArenaCard,
                                contentColor = if (isSelected) multColor else TextSecondary,
                                height = 32.dp,
                                onClick = { onSelectMultiplier(mult) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("multiplier_${mult}x")
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                GatePill(
                    label = "مفتوح للجميع",
                    selected = gateMode == BuzzerGateMode.OPEN_ALL,
                    color = BuzzerGreenLight,
                    onClick = { onSelectGate(BuzzerGateMode.OPEN_ALL, emptySet()) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gate_open_all")
                )
                GatePill(
                    label = "مقفل",
                    selected = gateMode == BuzzerGateMode.LOCKED_ALL,
                    color = BuzzerRedGlow,
                    onClick = { onSelectGate(BuzzerGateMode.LOCKED_ALL, emptySet()) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gate_locked_all")
                )
                if (mode == GameMode.TEAMS) {
                    GatePill(
                        label = "فرق محددة",
                        selected = gateMode == BuzzerGateMode.TEAMS_ONLY,
                        color = GoldAccent,
                        onClick = {
                            val defaultSet = if (allowedActive.isNotEmpty()) {
                                allowedActive.toSet()
                            } else {
                                activeTeams.take(1).toSet()
                            }
                            if (defaultSet.isNotEmpty()) {
                                onSelectGate(BuzzerGateMode.TEAMS_ONLY, defaultSet)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gate_specific_teams")
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        activeTeams.forEach { team ->
                            val isSelected = gateMode == BuzzerGateMode.TEAMS_ONLY && team in gateAllowedTeams
                            val tColor = TeamPalette.colorFor(team)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val base = if (gateMode == BuzzerGateMode.TEAMS_ONLY) {
                                        gateAllowedTeams.filterTo(mutableSetOf()) { it in activeTeams }
                                    } else {
                                        mutableSetOf()
                                    }
                                    if (!base.add(team)) {
                                        base.remove(team)
                                    }
                                    if (base.isEmpty()) {
                                        onSelectGate(BuzzerGateMode.LOCKED_ALL, emptySet())
                                    } else {
                                        onSelectGate(BuzzerGateMode.TEAMS_ONLY, base)
                                    }
                                },
                                label = {
                                    Text(
                                        text = teamNameProvider(team),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TeamPalette.darkColorFor(team),
                                    selectedLabelColor = tColor,
                                    containerColor = ArenaCardElevated,
                                    labelColor = TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = tColor.copy(alpha = 0.35f),
                                    selectedBorderColor = tColor
                                ),
                                modifier = Modifier.testTag("gate_team_${team.name.lowercase()}")
                            )
                        }
                    }
                }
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
        containerColor = if (selected) color.copy(alpha = 0.24f) else ArenaCardElevated,
        contentColor = if (selected) color else TextPrimary.copy(alpha = 0.85f),
        height = 42.dp,
        allowMultiLine = true,
        maxFontSize = 14.sp,
        onClick = onClick,
        modifier = modifier
    )
}

/**
 * Dialog to split points (including 0.5 / 0.33 / 0.25 fractions) evenly across multiple players
 * on the same team, either adding to the team score or allocating from the team's unassigned pool.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitPointsDialog(
    state: GameStateSnapshot,
    initialTeam: TeamSide,
    onDismiss: () -> Unit,
    onConfirmSplit: (team: TeamSide, playerIds: List<String>, totalUnits: Int, addToTeamScore: Boolean) -> Unit
) {
    val activeTeams = remember(state.teamCount) { TeamSide.activeFor(state.teamCount) }
    var team by remember(activeTeams) {
        mutableStateOf(if (initialTeam in activeTeams) initialTeam else activeTeams.first())
    }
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
                Icon(Icons.AutoMirrored.Filled.CallSplit, contentDescription = null, tint = GoldAccent)
                Spacer(modifier = Modifier.width(8.dp))
                Text("تقسيم النقاط بين أكثر من لاعب", color = TextPrimary)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    activeTeams.forEach { t ->
                        val tColor = TeamPalette.colorFor(t)
                        FilterChip(
                            selected = team == t,
                            onClick = { team = t },
                            label = {
                                Text(
                                    text = state.teamName(t),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TeamPalette.darkColorFor(t),
                                selectedLabelColor = tColor
                            )
                        )
                    }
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
                        containerColor = if (addToTeamScore) GoldAccent.copy(alpha = 0.22f) else ArenaCardElevated,
                        contentColor = if (addToTeamScore) GoldAccent else TextSecondary,
                        height = 38.dp,
                        onClick = { addToTeamScore = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                    FloatingActionPill(
                        text = "توزيع من الرصيد الحر للفريق (المتاح: ${formatScoreUnits(unassigned)})",
                        accentColor = if (!addToTeamScore) TeamBlue else Color(0xFF64748B),
                        containerColor = if (!addToTeamScore) TeamBlue.copy(alpha = 0.22f) else ArenaCardElevated,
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
                            .height(140.dp),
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
 * Custom player adjustment dialog enforcing strict Team-vs-Player consistency.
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

                // 2x3 grid for presets so text never clips on compact screens
                val presetRows = remember { listOf(listOf(-200, -100, -50), listOf(50, 100, 200)) }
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

                FloatingActionPill(
                    text = "تعديل اللاعب والفريق معاً (تطابق تلقائي)",
                    accentColor = if (applyToTeamToo) GoldAccent else Color(0xFF64748B),
                    containerColor = if (applyToTeamToo) GoldAccent.copy(alpha = 0.22f) else ArenaCardElevated,
                    contentColor = if (applyToTeamToo) GoldAccent else TextSecondary,
                    height = 38.dp,
                    onClick = { applyToTeamToo = true },
                    modifier = Modifier.fillMaxWidth()
                )
                FloatingActionPill(
                    text = "نسب من الرصيد الحر للفريق فقط (المتاح: ${formatScoreUnits(unassignedTeamUnits)})",
                    accentColor = if (!applyToTeamToo) TeamBlue else Color(0xFF64748B),
                    containerColor = if (!applyToTeamToo) TeamBlue.copy(alpha = 0.22f) else ArenaCardElevated,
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
