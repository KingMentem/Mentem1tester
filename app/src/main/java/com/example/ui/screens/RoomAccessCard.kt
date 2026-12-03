package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.RoomConnectionMode
import com.example.ui.components.CollapsibleArenaSection
import com.example.ui.components.QrCodeImage
import com.example.ui.theme.ArenaBorder
import com.example.ui.theme.ArenaCardElevated
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeamBlue
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.ltr

/**
 * Everything the referee needs to share room access:
 *  - Single 6-digit room code (used for both Android & Safari web clients),
 *  - Shareable link + QR code (`https://.../<code>` in ONLINE mode or `http://<ip>:<port>/<code>` in LAN mode),
 *  - Team switch permission toggle.
 */
@Composable
fun RoomAccessCard(
    roomCode: String,
    shareLink: String,
    connectionMode: RoomConnectionMode,
    localIp: String?,
    webPort: Int,
    allowTeamSwitch: Boolean,
    onRegenerateCode: () -> Unit,
    onToggleAllowTeamSwitch: (Boolean) -> Unit,
    onCopyText: (label: String, text: String, toast: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(true) }
    val isOnline = connectionMode == RoomConnectionMode.ONLINE
    val modeLabel = if (isOnline) "أونلاين (أي شبكة)" else "محلي (نفس الواي فاي)"

    CollapsibleArenaSection(
        title = "كود الغرفة والدخول للآيفون",
        accentColor = BuzzerGreenLight,
        expanded = expanded,
        onToggle = { expanded = !expanded },
        modifier = modifier,
        summaryText = "كود: ${ltr(roomCode)} • $modeLabel"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onCopyText("Room Code", roomCode, "تم نسخ الكود: ${ltr(roomCode)}") }
                    .testTag("room_code_card"),
                shape = RoundedCornerShape(14.dp),
                color = BuzzerGreenLight.copy(alpha = 0.12f),
                border = BorderStroke(1.25.dp, BuzzerGreenLight.copy(alpha = 0.75f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isOnline) Icons.Filled.Cloud else Icons.Filled.Lock,
                        contentDescription = null,
                        tint = BuzzerGreenLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "كود الغرفة (6 أرقام — للأندرويد والآيفون)",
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
                                    letterSpacing = 6.sp,
                                    textDirection = TextDirection.Ltr,
                                    textAlign = TextAlign.Center
                                ),
                                color = BuzzerGreenLight,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    IconButton(onClick = onRegenerateCode, modifier = Modifier.testTag("room_code_regenerate")) {
                        Icon(Icons.Filled.Refresh, contentDescription = "كود جديد", tint = BuzzerGreenLight)
                    }
                    Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ الكود", tint = BuzzerGreenLight)
                }
            }

            if (isOnline || localIp != null) {
                Text(
                    text = "آيفون أو أي متصفح: امسح الـ QR بالكاميرا أو ابعت الرابط",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QrCodeImage(content = shareLink, modifier = Modifier.testTag("room_qr_code"))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onCopyText("Room Link", shareLink, "تم نسخ رابط الدخول") },
                            shape = RoundedCornerShape(10.dp),
                            color = ArenaCardElevated,
                            border = BorderStroke(1.dp, ArenaBorder)
                        ) {
                            Text(
                                text = shareLink,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    textDirection = TextDirection.Ltr,
                                    textAlign = TextAlign.Center
                                ),
                                color = GoldAccent,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        if (!isOnline && localIp != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Wifi,
                                    contentDescription = null,
                                    tint = TeamBlue,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "IP الحكم: ${ltr("$localIp:$webPort")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        } else {
                            Text(
                                text = "اضغط لنسخ الرابط وأرسله على واتساب — الكود مدمج فيه تلقائياً.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "شغّل الواي فاي أو الهوتسبوت ليظهر رابط وكود الدخول للآيفون",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "السماح للاعبين بتبديل فريقهم بأنفسهم",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = if (allowTeamSwitch) "مسموح في قاعة الانتظار فقط" else "الحكم وحده يغيّر الفرق",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = allowTeamSwitch,
                    onCheckedChange = onToggleAllowTeamSwitch,
                    modifier = Modifier.testTag("switch_allow_team_switch")
                )
            }
        }
    }
}
