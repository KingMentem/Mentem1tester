package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dialpad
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.GameConstants
import com.example.model.GameMode
import com.example.model.TeamSide
import com.example.network.DiscoveryLookupResult
import com.example.network.RoomInfo
import com.example.network.mapDeniedReasonToArabic
import com.example.ui.components.AutoFitText
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.FloatingSpaceCard
import com.example.ui.components.SpaceCosmosBackground
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ArenaBg
import com.example.ui.theme.ArenaBorder
import com.example.ui.theme.ArenaCardElevated
import com.example.ui.theme.ArenaSurface
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.BuzzerRedGlow
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeamBlue
import com.example.ui.theme.TeamPalette
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.QuizViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinRoomScreen(
    viewModel: QuizViewModel,
    onBack: () -> Unit,
    onJoinedRoom: () -> Unit
) {
    val isCheckingRelayWakeup by viewModel.isCheckingRelayWakeup.collectAsStateWithLifecycle()

    var playerName by remember { mutableStateOf(viewModel.savedPlayerName) }
    var codeText by remember { mutableStateOf("") }
    var showManualHost by remember { mutableStateOf(false) }
    var manualHostText by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var isChecking by remember { mutableStateOf(false) }
    var lookupResult by remember { mutableStateOf<DiscoveryLookupResult?>(null) }
    val scope = rememberCoroutineScope()

    fun teamOf(id: String): TeamSide? = runCatching { TeamSide.valueOf(id) }.getOrNull()

    fun resolvedRoomInfo(): RoomInfo? = when (val res = lookupResult) {
        is DiscoveryLookupResult.FoundLan -> res.info
        is DiscoveryLookupResult.FoundRelay -> res.info
        else -> null
    }

    fun performJoin(team: TeamSide) {
        val code = codeText.trim()
        when (val res = lookupResult) {
            is DiscoveryLookupResult.FoundLan -> {
                viewModel.joinRoom(
                    host = res.host,
                    port = res.port,
                    code = code,
                    playerName = playerName,
                    team = team
                )
                onJoinedRoom()
            }
            is DiscoveryLookupResult.FoundRelay -> {
                viewModel.joinRelayRoom(
                    relayUrl = res.relayUrl,
                    code = code,
                    playerName = playerName,
                    team = team
                )
                onJoinedRoom()
            }
            else -> Unit
        }
    }

    fun checkRoom() {
        if (isChecking) return
        if (playerName.trim().isEmpty()) {
            validationError = "من فضلك اكتب اسمك أولاً"
            return
        }
        val cleanCode = codeText.trim()
        if (cleanCode.length != GameConstants.ROOM_CODE_LENGTH) {
            validationError = "اكتب كود الغرفة المكوّن من 6 أرقام"
            return
        }
        val manual = if (showManualHost) manualHostText.trim().takeIf { it.isNotEmpty() } else null
        isChecking = true
        validationError = null
        lookupResult = null
        scope.launch {
            val res = viewModel.checkRoomByCode(cleanCode, manual)
            isChecking = false
            when (res) {
                is DiscoveryLookupResult.FoundLan, is DiscoveryLookupResult.FoundRelay -> {
                    lookupResult = res
                }
                is DiscoveryLookupResult.Denied -> {
                    validationError = mapDeniedReasonToArabic(res.reason, res.lockSec)
                }
                DiscoveryLookupResult.Unreachable -> {
                    validationError =
                        "تعذّر العثور على الغرفة. بعض شبكات الواي فاي بتمنع الأجهزة تشوف بعضها — تأكد من الكود أو اكتب IP الحكم يدوياً تحت «مش لاقي الغرفة؟»."
                }
            }
        }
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
                    containerColor = ArenaSurface.copy(alpha = 0.92f),
                    titleContentColor = TextPrimary,
                    navigationIconContentColor = TextPrimary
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
                val isCompactWidth = maxWidth < 360.dp
                val hPad = if (isCompactWidth) 14.dp else 18.dp

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 540.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = hPad, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    FloatingSpaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        glowColor = GoldAccent,
                        showTopAccent = true
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = playerName,
                                onValueChange = {
                                    playerName = it
                                    viewModel.savePlayerName(it)
                                    validationError = null
                                },
                                label = { Text("اسمك في المسابقة") },
                                placeholder = { Text("مثال: أحمد") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("player_name_input"),
                                colors = arenaTextFieldColors()
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Dialpad,
                                    contentDescription = null,
                                    tint = GoldAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "كود الغرفة (6 أرقام من شاشة الحكم)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextSecondary
                                )
                            }

                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                OutlinedTextField(
                                    value = codeText,
                                    onValueChange = { raw ->
                                        codeText = raw.filter { it.isDigit() }.take(GameConstants.ROOM_CODE_LENGTH)
                                        lookupResult = null
                                        validationError = null
                                    },
                                    label = { Text("كود الغرفة") },
                                    placeholder = { Text("482915") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 6.sp,
                                        textDirection = TextDirection.Ltr,
                                        textAlign = TextAlign.Center
                                    ),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Number,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(onDone = { checkRoom() }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("room_code_input"),
                                    colors = arenaTextFieldColors(GoldAccent)
                                )
                            }

                            Text(
                                text = if (showManualHost) "إخفاء إدخال IP الحكم" else "مش لاقي الغرفة؟",
                                style = MaterialTheme.typography.labelMedium,
                                color = TeamBlue,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        showManualHost = !showManualHost
                                        lookupResult = null
                                        validationError = null
                                    }
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                                    .testTag("toggle_manual_host_link")
                            )

                            if (showManualHost) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    OutlinedTextField(
                                        value = manualHostText,
                                        onValueChange = { raw ->
                                            manualHostText = raw.filter { it.isDigit() || it == '.' || it == ':' }
                                            lookupResult = null
                                            validationError = null
                                        },
                                        label = { Text("IP الحكم (اختياري للواي فاي المحلي)") },
                                        placeholder = { Text("192.168.1.5") },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                                            fontFamily = MonoFontFamily,
                                            textDirection = TextDirection.Ltr,
                                            textAlign = TextAlign.Center
                                        ),
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Uri,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(onDone = { checkRoom() }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("manual_host_input"),
                                        colors = arenaTextFieldColors(TeamBlue)
                                    )
                                }
                            }

                            if (isChecking && isCheckingRelayWakeup) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = AmberWarning.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.65f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = AmberWarning
                                        )
                                        Text(
                                            text = "بنصحّي السيرفر… (لحد دقيقة)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = AmberWarning
                                        )
                                    }
                                }
                            }

                            FloatingActionPill(
                                text = if (isChecking) "جاري البحث..." else "ادخل",
                                accentColor = GoldAccent,
                                containerColor = GoldAccent,
                                contentColor = ArenaBg,
                                height = 50.dp,
                                onClick = { checkRoom() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("verify_room_button"),
                                leadingIcon = {
                                    if (isChecking) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = ArenaBg
                                        )
                                    } else {
                                        Icon(
                                            Icons.AutoMirrored.Filled.Login,
                                            contentDescription = null,
                                            tint = ArenaBg
                                        )
                                    }
                                }
                            )
                        }
                    }

                    validationError?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BuzzerRedGlow.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, BuzzerRedGlow.copy(alpha = 0.7f))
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

                    resolvedRoomInfo()?.let { info ->
                        val isRelay = lookupResult is DiscoveryLookupResult.FoundRelay
                        FloatingSpaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            glowColor = BuzzerGreenLight,
                            showTopAccent = true
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = info.roomName,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = BuzzerGreenLight,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = (if (isRelay) BuzzerGreenLight else TeamBlue).copy(alpha = 0.16f),
                                            border = BorderStroke(
                                                1.dp,
                                                (if (isRelay) BuzzerGreenLight else TeamBlue).copy(alpha = 0.55f)
                                            )
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isRelay) Icons.Filled.Cloud else Icons.Filled.Wifi,
                                                    contentDescription = null,
                                                    tint = if (isRelay) BuzzerGreenLight else TeamBlue,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Text(
                                                    text = if (isRelay) "أونلاين" else "محلي",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isRelay) BuzzerGreenLight else TeamBlue
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = GoldAccent.copy(alpha = 0.18f),
                                            border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.55f))
                                        ) {
                                            Text(
                                                text = info.mode.arabicLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = GoldAccent,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                if (info.mode == GameMode.SOLO) {
                                    FloatingActionPill(
                                        text = "ادخل الآن",
                                        accentColor = BuzzerGreenLight,
                                        containerColor = BuzzerGreenLight,
                                        contentColor = ArenaBg,
                                        height = 50.dp,
                                        onClick = { performJoin(TeamSide.RED) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("join_by_code_button"),
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, tint = ArenaBg)
                                        }
                                    )
                                } else {
                                    Text(
                                        text = "اضغط على فريقك للدخول مباشرة:",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        info.teams.chunked(2).forEach { pair ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                pair.forEach { t ->
                                                    val side = teamOf(t.id)
                                                    if (side != null) {
                                                        val parsedAccent = remember(t.colorHex) {
                                                            runCatching {
                                                                Color(android.graphics.Color.parseColor(t.colorHex))
                                                            }.getOrNull()
                                                        }
                                                        val accent = parsedAccent ?: TeamPalette.colorFor(side)
                                                        val bg = TeamPalette.darkColorFor(side)
                                                        TeamSelectCard(
                                                            title = "${t.name} (${t.count})",
                                                            accent = accent,
                                                            containerBg = bg,
                                                            onClick = { performJoin(side) },
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .testTag("select_team_${t.id.lowercase()}")
                                                        )
                                                    } else {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                    }
                                                }
                                                if (pair.size == 1) {
                                                    Spacer(modifier = Modifier.weight(1f))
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
        }
    }
}

@Composable
private fun TeamSelectCard(
    title: String,
    accent: Color,
    containerBg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingSpaceCard(
        modifier = modifier.height(62.dp),
        glowColor = accent,
        containerColor = containerBg,
        cornerRadius = 14.dp,
        showTopAccent = true,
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
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(modifier = Modifier.width(8.dp))
            AutoFitText(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
                maxFontSize = 15.sp,
                minFontSize = 10.sp,
                maxLines = 2
            )
        }
    }
}
