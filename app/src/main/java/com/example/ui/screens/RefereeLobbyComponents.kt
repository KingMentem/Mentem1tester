package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.util.ltr
import com.example.model.BuzzerSoundStyle
import com.example.model.GameMode
import com.example.model.GameStateSnapshot
import com.example.model.PlayerInfo
import com.example.model.RoomConnectionMode
import com.example.model.TeamSide
import com.example.network.RelayHostStatus
import com.example.ui.components.AutoFitText
import com.example.ui.components.CollapsibleArenaSection
import com.example.ui.components.FloatingActionPill
import com.example.ui.components.FloatingSpaceCard
import com.example.ui.theme.AmberWarning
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

/**
 * Pre-Match Lobby shown ONLY before the Referee taps "ابدأ المباراة".
 * Features a 6-digit code hero card, uneven-team support, 1-tap team move,
 * 2-player team swap, and side-by-side responsive team columns.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RefereeLobbyContent(
    state: GameStateSnapshot,
    roomCode: String?,
    localIp: String?,
    port: Int,
    onCopyRoomCode: (String) -> Unit,
    onRefreshIp: () -> Unit,
    onStartMatch: () -> Unit,
    onOpenAddPlayer: () -> Unit,
    onOpenSwapTwoPlayers: () -> Unit,
    onShuffleTeams: () -> Unit = {},
    onMovePlayerTeam: (String, TeamSide) -> Unit,
    onRemovePlayer: (String) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(bottom = 14.dp),
    connectionMode: RoomConnectionMode = RoomConnectionMode.ONLINE,
    relayStatus: RelayHostStatus = RelayHostStatus.IDLE,
    relayStatusMessage: String? = null,
    accessItem: (@Composable () -> Unit)? = null
) {
    val isSolo = state.mode == GameMode.SOLO
    val activeTeams = remember(state.teamCount, state.mode) { state.activeTeams() }
    val canSwapTwo = !isSolo && activeTeams.count { team -> state.players.any { it.team == team } } >= 2
    val canShuffle = !isSolo && state.players.size >= 2

    var showCodeSection by remember { mutableStateOf(true) }
    var showTeamsSection by remember { mutableStateOf(true) }
    val expandedTeams = remember { mutableStateMapOf<TeamSide, Boolean>() }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val useSideBySideTeams = maxWidth >= 340.dp

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Collapsible Hero 5-Digit Code Card + Start Match CTA
            item(key = "lobby_code_section") {
                CollapsibleArenaSection(
                    title = "قاعة الانتظار وبدء المباراة",
                    accentColor = GoldAccent,
                    expanded = showCodeSection,
                    onToggle = { showCodeSection = !showCodeSection },
                    summaryText = if (roomCode != null) "كود: ${ltr(roomCode)} • ${state.players.size} لاعبين" else "${state.players.size} لاعبين"
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "شارك الكود ثم اضغط ابدأ",
                                style = MaterialTheme.typography.labelLarge,
                                color = GoldAccent
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = ArenaCardElevated,
                                border = BorderStroke(1.dp, ArenaBorder)
                            ) {
                                Text(
                                    text = "${state.mode.arabicLabel} • ${state.players.size} لاعب",
                                    fontFamily = MonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        val isOnline = connectionMode == RoomConnectionMode.ONLINE
                        if (!roomCode.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onCopyRoomCode(roomCode) }
                                    .testTag("lobby_room_code_card"),
                                shape = RoundedCornerShape(14.dp),
                                color = GoldAccent.copy(alpha = 0.14f),
                                border = BorderStroke(1.25.dp, GoldAccent.copy(alpha = 0.78f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isOnline) Icons.Filled.Cloud else Icons.Filled.Wifi,
                                        contentDescription = null,
                                        tint = GoldAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "كود الغرفة (6 أرقام)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary
                                        )
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                            Text(
                                                text = roomCode,
                                                style = MaterialTheme.typography.headlineMedium.copy(
                                                    fontFamily = MonoFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 28.sp,
                                                    letterSpacing = 5.sp,
                                                    textDirection = TextDirection.Ltr,
                                                    textAlign = TextAlign.Center
                                                ),
                                                color = GoldAccent,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        if (isOnline) {
                                            val (badgeText, badgeColor) = when (relayStatus) {
                                                RelayHostStatus.CONNECTED -> "متصل بالسيرفر" to BuzzerGreenLight
                                                RelayHostStatus.CONNECTING,
                                                RelayHostStatus.RECONNECTING -> (relayStatusMessage ?: "جاري الاتصال بالسيرفر…") to AmberWarning
                                                RelayHostStatus.ERROR -> (relayStatusMessage ?: "تعذر الاتصال بالسيرفر") to BuzzerRedGlow
                                                RelayHostStatus.IDLE -> "وضع الأونلاين" to TextSecondary
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = badgeColor.copy(alpha = 0.16f),
                                                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.6f)),
                                                modifier = Modifier.align(Alignment.CenterHorizontally)
                                            ) {
                                                Text(
                                                    text = badgeText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = badgeColor,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                                )
                                            }
                                        } else if (localIp != null) {
                                            Text(
                                                text = "$localIp:$port",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = MonoFontFamily,
                                                    textDirection = TextDirection.Ltr,
                                                    textAlign = TextAlign.Center
                                                ),
                                                color = TextSecondary,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "نسخ كود الغرفة",
                                        tint = GoldAccent
                                    )
                                }
                            }
                        }

                        if (!isOnline && (roomCode.isNullOrBlank() || localIp == null)) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onRefreshIp() }
                                    .testTag("lobby_refresh_ip_card"),
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0x33F59E0B),
                                border = BorderStroke(1.2.dp, Color(0xFFF59E0B))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Wifi, contentDescription = null, tint = GoldAccent)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "شغّل الواي فاي أو نقطة الاتصال ليظهر عنوان الغرفة المحلي (اضغط للتحديث)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFFFDE68A),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Filled.Refresh, contentDescription = "تحديث", tint = GoldAccent)
                                }
                            }
                        }

                        FloatingActionPill(
                            text = "ابدأ المباراة الآن (${state.players.size} لاعبين)",
                            accentColor = BuzzerGreenLight,
                            containerColor = BuzzerGreenLight,
                            contentColor = ArenaBg,
                            height = 50.dp,
                            onClick = onStartMatch,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lobby_start_match_button"),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = ArenaBg,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        )
                    }
                }
            }

            // 1b. Secret PIN, iPhone link + QR, privacy switches
            if (accessItem != null) {
                item(key = "lobby_access_item") {
                    accessItem()
                }
            }

            // 2. Collapsible Team Rosters (or Single Player List in SOLO) + Management Actions
            item(key = "lobby_rosters_section") {
                val rosterSummary = if (isSolo) {
                    "${state.players.size} لاعب جاهز"
                } else {
                    activeTeams.joinToString(" • ") { team ->
                        val cnt = state.players.count { it.team == team }
                        "${state.teamName(team)} ($cnt)"
                    }
                }
                CollapsibleArenaSection(
                    title = if (isSolo) "اللاعبون (${state.players.size})" else "الفرق واللاعبون (${state.players.size})",
                    accentColor = if (isSolo) GoldAccent else TeamBlue,
                    expanded = showTeamsSection,
                    onToggle = { showTeamsSection = !showTeamsSection },
                    summaryText = rosterSummary
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FloatingActionPill(
                                text = "إضافة لاعب",
                                accentColor = BuzzerGreenLight,
                                height = 42.dp,
                                onClick = onOpenAddPlayer,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("lobby_add_player_button"),
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.PersonAdd,
                                        contentDescription = null,
                                        tint = BuzzerGreenLight,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                            if (!isSolo) {
                                FloatingActionPill(
                                    text = "تبديل شخصين",
                                    accentColor = if (canSwapTwo) GoldAccent else Color(0xFF64748B),
                                    containerColor = if (canSwapTwo) GoldAccent.copy(alpha = 0.2f) else ArenaCardElevated,
                                    contentColor = if (canSwapTwo) GoldAccent else TextSecondary,
                                    height = 42.dp,
                                    onClick = { if (canSwapTwo) onOpenSwapTwoPlayers() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("lobby_swap_two_players_button"),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.SwapHoriz,
                                            contentDescription = null,
                                            tint = if (canSwapTwo) GoldAccent else TextSecondary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                )
                                FloatingActionPill(
                                    text = "توزيع عشوائي",
                                    accentColor = if (canShuffle) TeamBlue else Color(0xFF64748B),
                                    containerColor = if (canShuffle) TeamBlue.copy(alpha = 0.2f) else ArenaCardElevated,
                                    contentColor = if (canShuffle) TeamBlue else TextSecondary,
                                    height = 42.dp,
                                    onClick = { if (canShuffle) onShuffleTeams() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("lobby_shuffle_teams_button"),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Shuffle,
                                            contentDescription = null,
                                            tint = if (canShuffle) TeamBlue else TextSecondary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                )
                            }
                        }

                        if (isSolo) {
                            SoloLobbyPlayerList(
                                players = state.players,
                                onRemovePlayer = onRemovePlayer
                            )
                        } else if (useSideBySideTeams) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                activeTeams.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        pair.forEach { team ->
                                            val teamPlayers = state.players.filter { it.team == team }
                                            LobbyTeamRosterColumn(
                                                teamSide = team,
                                                teamName = state.teamName(team),
                                                otherTeams = activeTeams.filter { it != team },
                                                teamNameProvider = { state.teamName(it) },
                                                players = teamPlayers,
                                                expanded = expandedTeams[team] ?: true,
                                                onToggleExpand = {
                                                    expandedTeams[team] = !(expandedTeams[team] ?: true)
                                                },
                                                onMovePlayerTeam = onMovePlayerTeam,
                                                onRemovePlayer = onRemovePlayer,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (pair.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                activeTeams.forEach { team ->
                                    val teamPlayers = state.players.filter { it.team == team }
                                    LobbyTeamRosterColumn(
                                        teamSide = team,
                                        teamName = state.teamName(team),
                                        otherTeams = activeTeams.filter { it != team },
                                        teamNameProvider = { state.teamName(it) },
                                        players = teamPlayers,
                                        expanded = expandedTeams[team] ?: true,
                                        onToggleExpand = {
                                            expandedTeams[team] = !(expandedTeams[team] ?: true)
                                        },
                                        onMovePlayerTeam = onMovePlayerTeam,
                                        onRemovePlayer = onRemovePlayer,
                                        modifier = Modifier.fillMaxWidth()
                                    )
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
private fun SoloLobbyPlayerList(
    players: List<PlayerInfo>,
    onRemovePlayer: (String) -> Unit
) {
    FloatingSpaceCard(
        modifier = Modifier.fillMaxWidth(),
        glowColor = GoldAccent,
        containerColor = ArenaCardElevated,
        cornerRadius = 16.dp,
        showTopAccent = true
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (players.isEmpty()) {
                Text(
                    text = "بانتظار دخول اللاعبين...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                )
            } else {
                players.forEach { p ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ArenaCard,
                        border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            p.isManual -> GoldAccent
                                            p.isConnected -> BuzzerGreenLight
                                            else -> BuzzerRedLight
                                        }
                                    )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = p.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onRemovePlayer(p.id) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "حذف اللاعب",
                                    tint = BuzzerRedGlow,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LobbyTeamRosterColumn(
    teamSide: TeamSide,
    teamName: String,
    otherTeams: List<TeamSide>,
    teamNameProvider: (TeamSide) -> String,
    players: List<PlayerInfo>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onMovePlayerTeam: (String, TeamSide) -> Unit,
    onRemovePlayer: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = TeamPalette.colorFor(teamSide)
    val container = TeamPalette.darkColorFor(teamSide)

    FloatingSpaceCard(
        modifier = modifier,
        glowColor = accent,
        containerColor = container.copy(alpha = 0.72f),
        cornerRadius = 16.dp,
        showTopAccent = true
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onToggleExpand() }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AutoFitText(
                    text = teamName,
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                    maxFontSize = 15.sp,
                    minFontSize = 10.sp,
                    maxLines = 2,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accent.copy(alpha = 0.22f)
                ) {
                    Text(
                        text = "${players.size}",
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "طي القائمة" else "فتح القائمة",
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (expanded) {
                if (players.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ArenaCard,
                        border = BorderStroke(1.dp, ArenaBorder)
                    ) {
                        Text(
                            text = "بانتظار لاعبين...",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp, horizontal = 8.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        players.forEach { p ->
                            var showMoveMenu by remember(p.id, teamSide) { mutableStateOf(false) }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ArenaCard,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        p.isManual -> GoldAccent
                                                        p.isConnected -> BuzzerGreenLight
                                                        else -> BuzzerRedLight
                                                    }
                                                )
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = p.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            val moveColor = otherTeams.firstOrNull()?.let { TeamPalette.colorFor(it) } ?: GoldAccent
                                            FloatingActionPill(
                                                text = "نقل إلى",
                                                accentColor = moveColor,
                                                contentColor = moveColor,
                                                height = 32.dp,
                                                onClick = {
                                                    if (otherTeams.size == 1) {
                                                        onMovePlayerTeam(p.id, otherTeams.first())
                                                    } else if (otherTeams.isNotEmpty()) {
                                                        showMoveMenu = true
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Filled.SwapHoriz,
                                                        contentDescription = "نقل لفريق آخر",
                                                        tint = moveColor,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            )
                                            DropdownMenu(
                                                expanded = showMoveMenu,
                                                onDismissRequest = { showMoveMenu = false },
                                                containerColor = ArenaSurface
                                            ) {
                                                otherTeams.forEach { target ->
                                                    val tColor = TeamPalette.colorFor(target)
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                text = teamNameProvider(target),
                                                                color = TextPrimary,
                                                                style = MaterialTheme.typography.bodyMedium
                                                            )
                                                        },
                                                        leadingIcon = {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(10.dp)
                                                                    .clip(CircleShape)
                                                                    .background(tColor)
                                                            )
                                                        },
                                                        onClick = {
                                                            showMoveMenu = false
                                                            onMovePlayerTeam(p.id, target)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = BuzzerRedLight.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, BuzzerRedLight.copy(alpha = 0.4f)),
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onRemovePlayer(p.id) }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Filled.DeleteOutline,
                                                    contentDescription = "حذف اللاعب",
                                                    tint = BuzzerRedGlow,
                                                    modifier = Modifier.size(16.dp)
                                                )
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

/**
 * Dialog allowing the Referee to swap two players across any two active teams in one tap.
 * Available both in the Waiting Lobby and during the live Match.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SwapTwoPlayersDialog(
    state: GameStateSnapshot,
    onDismiss: () -> Unit,
    onConfirmSwap: (playerAId: String, playerBId: String) -> Unit
) {
    val activeTeams = remember(state.teamCount) { TeamSide.activeFor(state.teamCount) }
    val teamsWithPlayers = remember(state.players, activeTeams) {
        activeTeams.filter { t -> state.players.any { it.team == t } }
    }
    var teamA by remember(teamsWithPlayers) {
        mutableStateOf(teamsWithPlayers.getOrNull(0) ?: activeTeams.first())
    }
    var teamB by remember(teamsWithPlayers) {
        mutableStateOf(teamsWithPlayers.getOrNull(1) ?: activeTeams.last())
    }

    val playersA = remember(state.players, teamA) { state.players.filter { it.team == teamA } }
    val playersB = remember(state.players, teamB) { state.players.filter { it.team == teamB } }
    var selectedAId by remember(playersA) { mutableStateOf(playersA.firstOrNull()?.id) }
    var selectedBId by remember(playersB) { mutableStateOf(playersB.firstOrNull()?.id) }

    val selectedA = playersA.find { it.id == selectedAId }
    val selectedB = playersB.find { it.id == selectedBId }
    val canSwap = teamA != teamB && selectedA != null && selectedB != null

    val colorA = TeamPalette.colorFor(teamA)
    val darkA = TeamPalette.darkColorFor(teamA)
    val colorB = TeamPalette.colorFor(teamB)
    val darkB = TeamPalette.darkColorFor(teamB)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ArenaSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = GoldAccent)
                Spacer(modifier = Modifier.width(8.dp))
                Text("تبديل بين شخصين", color = TextPrimary)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (teamsWithPlayers.size < 2) {
                    Text(
                        text = "يجب وجود لاعب واحد على الأقل في فريقين مختلفين لإجراء تبديل بين شخصين. يمكنك استخدام زر النقل الفردي لنقل أي لاعب من فريق لآخر.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                } else {
                    if (teamsWithPlayers.size > 2) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            teamsWithPlayers.forEach { t ->
                                val tColor = TeamPalette.colorFor(t)
                                FilterChip(
                                    selected = t == teamA,
                                    onClick = {
                                        if (t == teamB) {
                                            teamB = teamA
                                        }
                                        teamA = t
                                    },
                                    label = { Text(state.teamName(t), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = TeamPalette.darkColorFor(t),
                                        selectedLabelColor = tColor
                                    )
                                )
                            }
                        }
                    }

                    Text(
                        text = "اختر لاعباً من ${state.teamName(teamA)}:",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorA
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(playersA, key = { "swap_a_${it.id}" }) { p ->
                            val isSel = p.id == selectedAId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSel) darkA else ArenaCard,
                                border = BorderStroke(
                                    width = if (isSel) 1.5.dp else 1.dp,
                                    color = if (isSel) colorA else colorA.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectedAId = p.id }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = p.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSel) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colorA, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (teamsWithPlayers.size > 2) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            teamsWithPlayers.filter { it != teamA }.forEach { t ->
                                val tColor = TeamPalette.colorFor(t)
                                FilterChip(
                                    selected = t == teamB,
                                    onClick = { teamB = t },
                                    label = { Text(state.teamName(t), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = TeamPalette.darkColorFor(t),
                                        selectedLabelColor = tColor
                                    )
                                )
                            }
                        }
                    }

                    Text(
                        text = "اختر لاعباً من ${state.teamName(teamB)}:",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorB
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(playersB, key = { "swap_b_${it.id}" }) { p ->
                            val isSel = p.id == selectedBId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSel) darkB else ArenaCard,
                                border = BorderStroke(
                                    width = if (isSel) 1.5.dp else 1.dp,
                                    color = if (isSel) colorB else colorB.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectedBId = p.id }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = p.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSel) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colorB, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (selectedA != null && selectedB != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = GoldAccent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = "سيتم تبديل ${selectedA.name} ↔ ${selectedB.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedA != null && selectedB != null) {
                        onConfirmSwap(selectedA.id, selectedB.id)
                    }
                },
                enabled = canSwap,
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = ArenaBg)
            ) {
                Text("تنفيذ التبديل")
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
 * Player-side Waiting Lobby shown before the Referee starts the match.
 */
@Composable
fun PlayerLobbyContent(
    gameState: GameStateSnapshot,
    myTeam: TeamSide?,
    selectedSoundStyle: BuzzerSoundStyle,
    onSwitchTeam: (TeamSide) -> Unit,
    onSelectSoundStyle: (BuzzerSoundStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    val isSolo = gameState.mode == GameMode.SOLO
    val activeTeams = remember(gameState.teamCount, gameState.mode) { gameState.activeTeams() }

    var showStatusSection by remember { mutableStateOf(true) }
    var showRostersSection by remember { mutableStateOf(true) }
    var showSoundSection by remember { mutableStateOf(true) }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val sideBySide = maxWidth >= 340.dp

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "player_lobby_status") {
                CollapsibleArenaSection(
                    title = if (isSolo) "قاعة الانتظار" else "قاعة الانتظار وفريقك",
                    accentColor = GoldAccent,
                    expanded = showStatusSection,
                    onToggle = { showStatusSection = !showStatusSection },
                    summaryText = when {
                        isSolo -> "وضع فردي • ${gameState.players.size} لاعبين"
                        myTeam != null -> "فريقك: ${gameState.teamName(myTeam)}"
                        else -> "بانتظار بدء الحكم"
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.HourglassTop,
                            contentDescription = null,
                            tint = GoldAccent,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "قاعة الانتظار",
                            style = MaterialTheme.typography.headlineMedium,
                            color = GoldAccent,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "بانتظار دخول باقي اللاعبين وضغط الحكم على (ابدأ المباراة)...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        if (isSolo) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = GoldAccent.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = "الوضع الفردي — كل لاعب ينافس بنقاطه الخاصة",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = GoldAccent,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        } else if (myTeam != null) {
                            val nextTeam = myTeam.next(gameState.teamCount)
                            val myTeamName = gameState.teamName(myTeam)
                            val myColor = TeamPalette.colorFor(myTeam)
                            val oppositeColor = TeamPalette.colorFor(nextTeam)
                            AutoFitText(
                                text = "فريقك الحالي: $myTeamName",
                                style = MaterialTheme.typography.titleMedium,
                                color = myColor,
                                maxFontSize = 16.sp,
                                minFontSize = 11.sp,
                                maxLines = 2
                            )
                            if (gameState.allowTeamSwitch) {
                                FloatingActionPill(
                                    text = "الانتقال إلى ${gameState.teamName(nextTeam)}",
                                    accentColor = oppositeColor,
                                    contentColor = oppositeColor,
                                    height = 40.dp,
                                    allowMultiLine = true,
                                    onClick = { onSwitchTeam(nextTeam) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("player_lobby_switch_team"),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.SwapHoriz,
                                            contentDescription = null,
                                            tint = oppositeColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Team Rosters (or single player list in SOLO)
            item(key = "player_lobby_rosters") {
                val rostersSummary = if (isSolo) {
                    "${gameState.players.size} لاعبين"
                } else {
                    activeTeams.joinToString(" • ") { t ->
                        "${gameState.teamName(t)} (${gameState.players.count { it.team == t }})"
                    }
                }
                CollapsibleArenaSection(
                    title = if (isSolo) "اللاعبون في القاعة (${gameState.players.size})" else "تشكيلة الفرق (${gameState.players.size})",
                    accentColor = myTeam?.let { TeamPalette.colorFor(it) } ?: GoldAccent,
                    expanded = showRostersSection,
                    onToggle = { showRostersSection = !showRostersSection },
                    summaryText = rostersSummary
                ) {
                    if (isSolo) {
                        PlayerLobbyTeamCard(
                            teamName = "المشاركون",
                            players = gameState.players,
                            accent = GoldAccent,
                            container = Color(0xFF1F1A10),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else if (sideBySide) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeTeams.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { team ->
                                        PlayerLobbyTeamCard(
                                            teamName = gameState.teamName(team),
                                            players = gameState.players.filter { it.team == team },
                                            accent = TeamPalette.colorFor(team),
                                            container = TeamPalette.darkColorFor(team),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeTeams.forEach { team ->
                                PlayerLobbyTeamCard(
                                    teamName = gameState.teamName(team),
                                    players = gameState.players.filter { it.team == team },
                                    accent = TeamPalette.colorFor(team),
                                    container = TeamPalette.darkColorFor(team),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // Sound style 2x2 picker while waiting
            item(key = "player_lobby_sound") {
                CollapsibleArenaSection(
                    title = "نغمة الجرس على جهازك",
                    accentColor = TeamBlue,
                    expanded = showSoundSection,
                    onToggle = { showSoundSection = !showSoundSection },
                    summaryText = "المختارة: ${selectedSoundStyle.arabicLabel}"
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val pairs = remember { BuzzerSoundStyle.entries.chunked(2) }
                        pairs.forEach { pair ->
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
                                        onClick = { onSelectSoundStyle(style) },
                                        modifier = Modifier.weight(1f)
                                    )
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
private fun PlayerLobbyTeamCard(
    teamName: String,
    players: List<PlayerInfo>,
    accent: Color,
    container: Color,
    modifier: Modifier = Modifier
) {
    FloatingSpaceCard(
        modifier = modifier,
        glowColor = accent,
        containerColor = container.copy(alpha = 0.72f),
        cornerRadius = 16.dp,
        showTopAccent = true
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AutoFitText(
                    text = teamName,
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                    maxFontSize = 15.sp,
                    minFontSize = 10.sp,
                    maxLines = 2,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accent.copy(alpha = 0.2f)
                ) {
                    Text(
                        text = "${players.size}",
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            if (players.isEmpty()) {
                Text(
                    text = "بانتظار لاعبين...",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            } else {
                players.forEach { p ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ArenaCard
                    ) {
                        Text(
                            text = p.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
