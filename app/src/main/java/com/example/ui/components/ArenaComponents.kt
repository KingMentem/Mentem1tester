package com.example.ui.components

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BuzzerGateMode
import com.example.model.BuzzerVisualState
import com.example.model.GameConstants
import com.example.model.GameEndReason
import com.example.model.GameMode
import com.example.model.GameResultStatus
import com.example.model.GameStateSnapshot
import com.example.model.PlayerInfo
import com.example.model.ScoreMath
import com.example.model.TeamSide
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ArenaBorder
import com.example.ui.theme.ArenaCard
import com.example.ui.theme.ArenaCardElevated
import com.example.ui.theme.BuzzerGrayBase
import com.example.ui.theme.BuzzerGrayLight
import com.example.ui.theme.BuzzerGrayRim
import com.example.ui.theme.BuzzerGreenBase
import com.example.ui.theme.BuzzerGreenGlow
import com.example.ui.theme.BuzzerGreenLight
import com.example.ui.theme.BuzzerRedBase
import com.example.ui.theme.BuzzerRedGlow
import com.example.ui.theme.BuzzerRedLight
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeamBlue
import com.example.ui.theme.TeamPalette
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.BuzzerDisplayState
import java.util.Locale

fun formatScore(score: Int): String = if (score > 0) "+$score" else "$score"

fun formatScoreUnits(units: Int): String = ScoreMath.formatUnits(units, showPlus = true)

fun formatCountdownSeconds(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val tenths = (clamped + 99L) / 100L
    val whole = tenths / 10L
    val frac = tenths % 10L
    return String.format(Locale.US, "%d.%d", whole, frac)
}

val LocalNoAnimations = compositionLocalOf { false }

@Composable
fun NoAnimationsToggleChip(
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val label = when {
        compact && enabled -> "No Anim ✓"
        compact -> "No Anim"
        enabled -> "No Animations ✓"
        else -> "No Animations"
    }
    FloatingActionPill(
        text = label,
        accentColor = if (enabled) BuzzerGreenLight else Color(0xFF94A3B8),
        containerColor = if (enabled) BuzzerGreenLight.copy(alpha = 0.22f) else ArenaCardElevated,
        contentColor = if (enabled) BuzzerGreenLight else TextSecondary,
        height = 34.dp,
        onClick = onToggle,
        modifier = modifier,
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Bolt,
                contentDescription = "إيقاف أو تشغيل الأنيميشن",
                tint = if (enabled) BuzzerGreenLight else TextSecondary,
                modifier = Modifier.size(14.dp)
            )
        }
    )
}

/**
 * Crisp architectural Arena Card with hairline border, clean top accent bar,
 * zero idle infinite animations for ultra-smooth 120fps scrolling, and snappy tap feedback.
 */
@Composable
fun FloatingSpaceCard(
    modifier: Modifier = Modifier,
    glowColor: Color = TeamBlue,
    containerColor: Color = ArenaCard,
    cornerRadius: Dp = 16.dp,
    @Suppress("UNUSED_PARAMETER") floatAmplitudeDp: Float = 0f,
    @Suppress("UNUSED_PARAMETER") floatPhaseOffset: Float = 0f,
    @Suppress("UNUSED_PARAMETER") enableTilt: Boolean = false,
    showTopAccent: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val noAnimations = LocalNoAnimations.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val targetBorderColor = when {
        isPressed && enabled -> glowColor
        isHovered && enabled -> glowColor.copy(alpha = 0.92f)
        else -> glowColor.copy(alpha = 0.36f)
    }
    val borderColor = if (noAnimations) {
        targetBorderColor
    } else {
        animateColorAsState(targetBorderColor, tween(120), label = "cardHoverBorder").value
    }

    val targetScale = when {
        noAnimations -> 1f
        onClick != null && isPressed && enabled -> 0.985f
        isHovered && enabled -> 1.008f
        else -> 1f
    }
    val scale = if (noAnimations) {
        1f
    } else {
        animateFloatAsState(targetValue = targetScale, animationSpec = tween(110), label = "cardHoverScale").value
    }

    val effectiveContainer = if (isHovered && enabled) {
        Color(
            red = (containerColor.red * 0.92f + glowColor.red * 0.08f).coerceIn(0f, 1f),
            green = (containerColor.green * 0.92f + glowColor.green * 0.08f).coerceIn(0f, 1f),
            blue = (containerColor.blue * 0.92f + glowColor.blue * 0.08f).coerceIn(0f, 1f),
            alpha = containerColor.alpha
        )
    } else {
        containerColor
    }

    Surface(
        modifier = modifier
            .then(
                if (!noAnimations && (isPressed || isHovered)) {
                    Modifier.graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                } else Modifier
            )
            .hoverable(interactionSource = interactionSource)
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        enabled = enabled,
                        interactionSource = interactionSource,
                        indication = ripple(bounded = true, color = glowColor),
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            ),
        shape = shape,
        color = effectiveContainer,
        border = BorderStroke(if (isHovered || isPressed) 1.5.dp else 1.dp, borderColor),
        shadowElevation = 0.dp
    ) {
        Column {
            if (showTopAccent) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(glowColor.copy(alpha = if (isHovered) 1f else 0.9f))
                )
            }
            Column(content = content)
        }
    }
}

/**
 * Auto-shrinking, multi-line-capable Text that dynamically lowers font size if a long team
 * name would overflow, so full names always remain readable without truncation.
 */
@Composable
fun AutoFitText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    maxFontSize: TextUnit = 14.sp,
    minFontSize: TextUnit = 9.5.sp,
    maxLines: Int = 2,
    textAlign: TextAlign = TextAlign.Center
) {
    var fontSizeSp by remember(text, maxFontSize) { mutableFloatStateOf(maxFontSize.value) }
    Text(
        text = text,
        color = color,
        style = style.copy(
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.2f).sp
        ),
        maxLines = maxLines,
        softWrap = true,
        textAlign = textAlign,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result ->
            if (result.hasVisualOverflow && fontSizeSp > minFontSize.value) {
                fontSizeSp = (fontSizeSp - 1.2f).coerceAtLeast(minFontSize.value)
            }
        },
        modifier = modifier
    )
}

/**
 * Reusable Collapsible Section Card giving every app section a sleek Hide/Show control
 * that collapses down to a compact 1-line summary bar to save screen space.
 */
@Composable
fun CollapsibleArenaSection(
    title: String,
    accentColor: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    summaryText: String? = null,
    headerActions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    FloatingSpaceCard(
        modifier = modifier.fillMaxWidth(),
        glowColor = accentColor,
        containerColor = ArenaCard,
        cornerRadius = 16.dp,
        showTopAccent = expanded
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (expanded) TextPrimary else accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!expanded && !summaryText.isNullOrBlank()) {
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (headerActions != null) {
                    headerActions()
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accentColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (expanded) "إخفاء" else "إظهار",
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = if (expanded) "إخفاء القسم" else "إظهار القسم",
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
fun FloatingActionPill(
    text: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = accentColor.copy(alpha = 0.16f),
    contentColor: Color = accentColor,
    height: Dp = 42.dp,
    allowMultiLine: Boolean = false,
    maxFontSize: TextUnit = 14.sp,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val noAnimations = LocalNoAnimations.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val hoverScale = if (noAnimations) {
        1f
    } else {
        animateFloatAsState(
            targetValue = when {
                isPressed -> 0.975f
                isHovered -> 1.014f
                else -> 1f
            },
            animationSpec = tween(90),
            label = "pillHoverScale"
        ).value
    }

    val shape = remember { RoundedCornerShape(12.dp) }
    Surface(
        modifier = modifier
            .then(
                if (allowMultiLine) Modifier.heightIn(min = height)
                else Modifier.height(height)
            )
            .then(
                if (!noAnimations && (isHovered || isPressed)) {
                    Modifier.graphicsLayer {
                        scaleX = hoverScale
                        scaleY = hoverScale
                    }
                } else Modifier
            )
            .hoverable(interactionSource)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = accentColor),
                onClick = onClick
            ),
        shape = shape,
        color = when {
            isPressed -> accentColor.copy(alpha = 0.34f)
            isHovered -> accentColor.copy(alpha = 0.26f)
            else -> containerColor
        },
        border = BorderStroke(
            width = if (isHovered || isPressed) 1.5.dp else 1.dp,
            color = accentColor.copy(alpha = if (isHovered || isPressed) 0.95f else 0.45f)
        )
    ) {
        Row(
            modifier = Modifier
                .then(if (allowMultiLine) Modifier.fillMaxWidth() else Modifier.fillMaxHeight())
                .padding(horizontal = 10.dp, vertical = if (allowMultiLine) 7.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(6.dp))
            }
            if (allowMultiLine) {
                AutoFitText(
                    text = text,
                    color = contentColor,
                    style = MaterialTheme.typography.labelLarge,
                    maxFontSize = maxFontSize,
                    minFontSize = 10.sp,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                )
            } else {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TeamScoreCompactCard(
    teamName: String,
    scoreUnits: Int,
    side: TeamSide,
    isMyTeam: Boolean = false,
    isEliminated: Boolean = false,
    targetThreshold: Int = GameConstants.DEFAULT_TARGET_THRESHOLD,
    modifier: Modifier = Modifier
) {
    val accent = if (isEliminated) BuzzerRedGlow else TeamPalette.colorFor(side)
    val container = TeamPalette.darkColorFor(side)
    val thresholdUnits = targetThreshold * ScoreMath.SCALE

    FloatingSpaceCard(
        modifier = modifier,
        glowColor = accent,
        containerColor = container,
        cornerRadius = 16.dp,
        showTopAccent = true
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            val isTight = maxWidth < 155.dp
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(TeamPalette.colorFor(side))
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    AutoFitText(
                        text = if (isMyTeam) "$teamName (فريقك)" else teamName,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isEliminated) TextSecondary else TextPrimary,
                        maxFontSize = if (isTight) 13.sp else 15.sp,
                        minFontSize = 9.5.sp,
                        maxLines = 2
                    )
                }
                if (isEliminated) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = BuzzerRedGlow.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, BuzzerRedGlow.copy(alpha = 0.65f))
                    ) {
                        Text(
                            text = "مستبعد",
                            style = MaterialTheme.typography.labelSmall,
                            color = BuzzerRedGlow,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = formatScoreUnits(scoreUnits),
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isTight) 24.sp else 30.sp,
                    color = when {
                        scoreUnits >= thresholdUnits -> GoldAccent
                        scoreUnits <= -thresholdUnits || isEliminated -> BuzzerRedGlow
                        else -> TextPrimary
                    }
                )
                Spacer(modifier = Modifier.height(5.dp))
                ScoreProgressMeter(
                    scoreUnits = scoreUnits,
                    accentColor = TeamPalette.colorFor(side),
                    targetThreshold = targetThreshold
                )
            }
        }
    }
}

@Composable
fun ScoreProgressMeter(
    scoreUnits: Int,
    accentColor: Color,
    targetThreshold: Int = GameConstants.DEFAULT_TARGET_THRESHOLD,
    modifier: Modifier = Modifier
) {
    val noAnimations = LocalNoAnimations.current
    val safeThresholdUnits = (targetThreshold.coerceAtLeast(1) * ScoreMath.SCALE).toFloat()
    val targetNormalized = ((scoreUnits + safeThresholdUnits) / (2f * safeThresholdUnits)).coerceIn(0f, 1f)
    val normalized = if (noAnimations) {
        targetNormalized
    } else {
        animateFloatAsState(
            targetValue = targetNormalized,
            animationSpec = spring(),
            label = "scoreMeter"
        ).value
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
    ) {
        drawRect(color = Color(0x28FFFFFF))
        val midX = size.width / 2f
        val targetX = size.width * normalized
        val barColor = if (scoreUnits >= 0) accentColor else BuzzerRedLight
        val left = minOf(midX, targetX)
        val width = kotlin.math.abs(targetX - midX).coerceAtLeast(4f)
        drawRect(
            color = barColor,
            topLeft = Offset(left, 0f),
            size = Size(width, size.height)
        )
        drawLine(
            color = Color(0xBBFFFFFF),
            start = Offset(midX, 0f),
            end = Offset(midX, size.height),
            strokeWidth = 2f
        )
    }
}

/**
 * Responsive Half-Screen Arena Buzzer Dome that scales cleanly across compact, standard,
 * and tablet/landscape screens without clipping or wasted loops.
 */
@Composable
fun HalfScreenBuzzerPad(
    displayState: BuzzerDisplayState,
    activeResponderName: String?,
    activeResponderTeam: TeamSide?,
    isGameOver: Boolean,
    gateMode: BuzzerGateMode = BuzzerGateMode.OPEN_ALL,
    pointMultiplier: Int = 1,
    isRoundBlocked: Boolean = false,
    isSolo: Boolean = false,
    isEliminated: Boolean = false,
    activeResponderTeamName: String? = null,
    hasPendingBuzz: Boolean = false,
    isTechTie: Boolean = false,
    isExpiredAwaitingJudge: Boolean = false,
    isHostOffline: Boolean = false,
    isStealOpen: Boolean = false,
    isResumeGuardActive: Boolean = false,
    onBuzz: (touchNs: Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var isTouchPressed by remember { mutableStateOf(false) }

    var prevHapticState by remember { mutableStateOf(displayState.visualState) }
    LaunchedEffect(displayState.visualState) {
        val next = displayState.visualState
        if (next != prevHapticState) {
            when (next) {
                BuzzerVisualState.ANSWERING_GREEN ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                BuzzerVisualState.COOLDOWN_RED, BuzzerVisualState.LOCKED_RED ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                BuzzerVisualState.READY_GRAY -> Unit
            }
            prevHapticState = next
        }
    }

    LaunchedEffect(isGameOver) {
        if (isGameOver) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(90L)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val targetBaseColor = when {
        isHostOffline -> Color(0xFF3E2908)
        isTechTie -> BuzzerRedBase
        displayState.visualState == BuzzerVisualState.READY_GRAY -> BuzzerGrayBase
        displayState.visualState == BuzzerVisualState.ANSWERING_GREEN -> BuzzerGreenBase
        else -> BuzzerRedBase
    }
    val targetGlowColor = when {
        isHostOffline -> Color(0xFF784B0A)
        isTechTie -> BuzzerRedLight
        displayState.visualState == BuzzerVisualState.READY_GRAY -> BuzzerGrayLight
        displayState.visualState == BuzzerVisualState.ANSWERING_GREEN -> BuzzerGreenLight
        else -> BuzzerRedLight
    }
    val targetRimColor = when {
        isHostOffline -> AmberWarning
        isTechTie -> BuzzerRedGlow
        displayState.visualState == BuzzerVisualState.READY_GRAY -> BuzzerGrayRim
        displayState.visualState == BuzzerVisualState.ANSWERING_GREEN -> BuzzerGreenGlow
        else -> BuzzerRedGlow
    }

    val noAnimations = LocalNoAnimations.current
    val baseColor = if (noAnimations) targetBaseColor else animateColorAsState(targetBaseColor, tween(60), label = "buzzerBase").value
    val glowColor = if (noAnimations) targetGlowColor else animateColorAsState(targetGlowColor, tween(60), label = "buzzerGlow").value
    val rimColor = if (noAnimations) targetRimColor else animateColorAsState(targetRimColor, tween(60), label = "buzzerRim").value

    val isEnabled = displayState.visualState == BuzzerVisualState.READY_GRAY &&
        !isGameOver &&
        !isTechTie &&
        !isHostOffline &&
        !isResumeGuardActive
    val isAnswering = !isHostOffline && displayState.visualState == BuzzerVisualState.ANSWERING_GREEN

    val progress = if (displayState.totalPhaseMs > 0L) {
        (displayState.remainingMs.toFloat() / displayState.totalPhaseMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val shape = remember { RoundedCornerShape(26.dp) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val scale = when {
                    noAnimations -> 1f
                    isTouchPressed && isEnabled -> 0.975f
                    isHovered && isEnabled -> 1.015f
                    else -> 1f
                }
                scaleX = scale
                scaleY = scale
            }
            .hoverable(interactionSource)
            .testTag("half_screen_buzzer_button")
            .clip(shape)
            .pointerInput(isEnabled) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (isEnabled) {
                        val ageMs = SystemClock.uptimeMillis() - down.uptimeMillis
                        val touchNs = System.nanoTime() - ageMs * 1_000_000L
                        isTouchPressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onBuzz(touchNs)
                        waitForUpOrCancellation()
                        isTouchPressed = false
                    }
                }
            },
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(
            width = if (isAnswering || (isHovered && isEnabled)) 3.dp else 2.dp,
            color = rimColor.copy(alpha = 0.95f)
        ),
        shadowElevation = 0.dp
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(glowColor, baseColor, baseColor.copy(alpha = 0.94f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            val minDim = minOf(maxWidth, maxHeight)
            val isCompactPad = maxHeight < 210.dp || maxWidth < 260.dp
            val ringSize = (minDim * 0.78f).coerceIn(132.dp, 240.dp)
            val iconSize = if (isCompactPad) 34.dp else 52.dp
            val timerFontSize = if (isCompactPad) 42.sp else 58.sp

            Canvas(modifier = Modifier.size(ringSize)) {
                drawCircle(
                    color = Color(0x38FFFFFF),
                    radius = size.minDimension * 0.48f,
                    style = Stroke(width = 2.dp.toPx())
                )

                if (!isHostOffline && displayState.visualState != BuzzerVisualState.READY_GRAY) {
                    val strokeWidth = (if (isCompactPad) 7.dp else 10.dp).toPx()
                    val pad = (if (isCompactPad) 12.dp else 16.dp).toPx()
                    val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                    drawArc(
                        color = Color(0x33FFFFFF),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = arcSize,
                        style = Stroke(width = strokeWidth)
                    )
                    drawArc(
                        color = Color.White,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                } else {
                    drawCircle(
                        color = Color(0x28FFFFFF),
                        radius = size.minDimension * 0.40f,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    drawCircle(
                        color = Color(0x16FFFFFF),
                        radius = size.minDimension * 0.35f
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 20.dp)
            ) {
                if (isHostOffline) {
                    Icon(
                        imageVector = Icons.Filled.HourglassTop,
                        contentDescription = "الحكم فصل",
                        tint = AmberWarning,
                        modifier = Modifier.size(iconSize)
                    )
                    Spacer(modifier = Modifier.height(if (isCompactPad) 4.dp else 10.dp))
                    Text(
                        text = "الحكم فصل، بنستناه",
                        style = if (isCompactPad) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0x40000000)
                    ) {
                        Text(
                            text = "سيعود الجرس تلقائياً عند عودة الحكم",
                            style = MaterialTheme.typography.labelLarge,
                            color = AmberWarning,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                } else {
                    when (displayState.visualState) {
                        BuzzerVisualState.READY_GRAY -> {
                            Icon(
                                imageVector = Icons.Filled.TouchApp,
                                contentDescription = "اضغط الجرس",
                                tint = Color.White,
                                modifier = Modifier.size(iconSize)
                            )
                            Spacer(modifier = Modifier.height(if (isCompactPad) 4.dp else 10.dp))
                            val displayTitle = when {
                                isTechTie -> "تعادل تقني… الحكم بيقرر"
                                hasPendingBuzz -> "اتسجّل ✓"
                                isGameOver -> "انتهت المباراة"
                                isResumeGuardActive -> "لحظة…"
                                isStealOpen -> "الجرس مفتوح — خطف!"
                                else -> "اضغط للإجابة"
                            }
                            Text(
                                text = displayTitle,
                                style = if (isCompactPad) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color(0x3D000000)
                            ) {
                                Text(
                                    text = when {
                                        isTechTie -> "بانتظار قرار الحكم"
                                        hasPendingBuzz -> "قيد التحقق السريع…"
                                        isGameOver -> "بانتظار الحكم لجولة جديدة"
                                        isResumeGuardActive -> "تم تفعيل حماية العودة السريعة"
                                        isStealOpen -> "فرصة خطف السؤال الآن"
                                        else -> "متاح الآن"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFFE2E8F0),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }

                        BuzzerVisualState.ANSWERING_GREEN -> {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = "دورك للإجابة",
                                tint = Color.White,
                                modifier = Modifier.size(if (isCompactPad) 24.dp else 32.dp)
                            )
                            Text(
                                text = formatCountdownSeconds(displayState.remainingMs),
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = timerFontSize,
                                color = Color.White
                            )
                            Text(
                                text = "دورك! جاوب الآن",
                                style = if (isCompactPad) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }

                        BuzzerVisualState.COOLDOWN_RED -> {
                            Icon(
                                imageVector = Icons.Filled.HourglassTop,
                                contentDescription = "فترة انتظار",
                                tint = Color.White,
                                modifier = Modifier.size(if (isCompactPad) 24.dp else 30.dp)
                            )
                            Text(
                                text = formatCountdownSeconds(displayState.remainingMs),
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = timerFontSize,
                                color = Color.White
                            )
                            Text(
                                text = "انتظر ${formatCountdownSeconds(displayState.remainingMs)} ث",
                                style = if (isCompactPad) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }

                        BuzzerVisualState.LOCKED_RED -> {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "الجرس مغلق",
                                tint = Color.White,
                                modifier = Modifier.size(if (isCompactPad) 24.dp else 32.dp)
                            )
                            if (isEliminated) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "خرجت من المباراة",
                                    style = if (isCompactPad) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge,
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0x40000000)
                                ) {
                                    Text(
                                        text = if (isSolo) "وصلت للحد السلبي" else "تم استبعاد فريقك عند الحد السلبي",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            } else if (isExpiredAwaitingJudge && displayState.remainingMs == 0L) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "خلص وقتك — الحكم بيقرر",
                                    style = if (isCompactPad) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge,
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0x40000000)
                                ) {
                                    Text(
                                        text = "بانتظار قرار الحكم (صح / غلط / تجاهل)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            } else if (displayState.remainingMs == 0L && (isRoundBlocked || gateMode != BuzzerGateMode.OPEN_ALL)) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = when {
                                        isRoundBlocked -> "مقفل عليك لباقي السؤال"
                                        gateMode == BuzzerGateMode.LOCKED_ALL -> "الجرس مقفل من الحكم"
                                        else -> "مقفل على فريقك"
                                    },
                                    style = if (isCompactPad) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge,
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0x40000000)
                                ) {
                                    Text(
                                        text = when {
                                            isRoundBlocked -> "سيفتح تلقائياً عند السؤال التالي"
                                            gateMode == BuzzerGateMode.LOCKED_ALL -> "بانتظار فتح الحكم للأزرار"
                                            else -> "فرصة لباقي الفرق الآن!"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            } else {
                                Text(
                                    text = formatCountdownSeconds(displayState.remainingMs),
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = timerFontSize,
                                    color = Color.White
                                )
                                val speaker = activeResponderName ?: "لاعب آخر"
                                Text(
                                    text = "$speaker يجاوب الآن...",
                                    style = if (isCompactPad) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!isSolo && activeResponderTeam != null && !isCompactPad) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = TeamPalette.colorFor(activeResponderTeam).copy(alpha = 0.28f),
                                        border = BorderStroke(1.dp, TeamPalette.colorFor(activeResponderTeam).copy(alpha = 0.7f))
                                    ) {
                                        Text(
                                            text = activeResponderTeamName ?: activeResponderTeam.defaultArabicName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (pointMultiplier > 1) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = GoldAccent,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                ) {
                    Text(
                        text = "سؤال مضاعف x$pointMultiplier",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF060913),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

fun buildMatchRecapText(snapshot: GameStateSnapshot): String {
    val isSolo = snapshot.mode == GameMode.SOLO
    val mvp = snapshot.mvpPlayer()
    val topPlayers = snapshot.players
        .filter { it.contributionCount > 0 || it.contributionUnits != 0 }
        .sortedWith(
            compareByDescending<PlayerInfo> { it.contributionUnits }
                .thenByDescending { it.correctCount }
                .thenByDescending { it.contributionCount }
        )
        .take(5)

    return buildString {
        if (isSolo) {
            val winnerPlayer = snapshot.winnerPlayer()
            appendLine("🏆 ملخص مباراة Mentem Vs (${snapshot.mode.arabicLabel}) — ${snapshot.roomName}")
            if (winnerPlayer != null) {
                appendLine("🥇 الفائز: ${winnerPlayer.name}")
            }
            val ranked = snapshot.rankedPlayers()
            if (ranked.isNotEmpty()) {
                appendLine("📊 الترتيب النهائي:")
                ranked.forEachIndexed { idx, p ->
                    val judged = p.correctCount + p.wrongCount
                    val acc = if (judged > 0) (p.correctCount * 100) / judged else 0
                    val elimTag = if (snapshot.isPlayerEliminated(p.id)) " [مستبعد]" else ""
                    appendLine("${idx + 1}. ${p.name}: ${formatScoreUnits(p.contributionUnits)} (دقة $acc%)$elimTag")
                }
            }
            val eliminatedNames = snapshot.players.filter { snapshot.isPlayerEliminated(it.id) }.map { it.name }
            if (eliminatedNames.isNotEmpty()) {
                appendLine("🚫 المستبعدون: ${eliminatedNames.joinToString("، ")}")
            }
        } else {
            val winnerSide = snapshot.winningTeam()
            val winnerName = winnerSide?.let { snapshot.teamName(it) } ?: "تعادل"
            appendLine("🏆 ملخص مباراة Mentem Vs — ${snapshot.roomName}")
            if (winnerSide != null) {
                appendLine("🥇 الفائز: $winnerName")
            }
            appendLine("📊 النتيجة النهائية:")
            snapshot.activeTeams().forEach { side ->
                val teamPlayers = snapshot.players.filter { it.team == side }
                val judged = teamPlayers.sumOf { it.correctCount + it.wrongCount }
                val acc = if (judged > 0) (teamPlayers.sumOf { it.correctCount } * 100) / judged else 0
                val elimTag = if (snapshot.isTeamEliminated(side)) " [مستبعد]" else ""
                appendLine("• ${snapshot.teamName(side)}: ${formatScoreUnits(snapshot.teamScoreUnits(side))} (دقة $acc%)$elimTag")
            }
            val eliminatedTeams = snapshot.activeTeams().filter { snapshot.isTeamEliminated(it) }.map { snapshot.teamName(it) }
            if (eliminatedTeams.isNotEmpty()) {
                appendLine("🚫 الفرق المستبعدة: ${eliminatedTeams.joinToString("، ")}")
            }
        }
        if (mvp != null) {
            val mvpJudged = mvp.correctCount + mvp.wrongCount
            val mvpAcc = if (mvpJudged > 0) (mvp.correctCount * 100) / mvpJudged else 0
            appendLine("⭐ أفضل لاعب (MVP): ${mvp.name} (${formatScoreUnits(mvp.contributionUnits)} نقطة • دقة $mvpAcc%)")
        }
        if (!isSolo && topPlayers.isNotEmpty()) {
            appendLine("📋 أبرز المشاركين:")
            topPlayers.forEachIndexed { i, p ->
                appendLine("${i + 1}. ${p.name}: ${formatScoreUnits(p.contributionUnits)} (${p.correctCount}✓ ${p.wrongCount}✗)")
            }
        }
    }.trim()
}

@Composable
fun GameOverBannerCard(
    snapshot: GameStateSnapshot,
    isReferee: Boolean,
    onPlayAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isSolo = snapshot.mode == GameMode.SOLO
    val winnerSide = snapshot.winningTeam()
    val winnerPlayer = snapshot.winnerPlayer()
    if (isSolo && winnerPlayer == null) return
    if (!isSolo && winnerSide == null) return

    val winnerName = if (isSolo) {
        winnerPlayer?.name ?: ""
    } else {
        winnerSide?.let { snapshot.teamName(it) } ?: ""
    }
    val winnerColor = if (isSolo) GoldAccent else TeamPalette.colorFor(winnerSide!!)
    val threshold = snapshot.targetThreshold
    val reasonText = when (snapshot.endReason) {
        GameEndReason.SCORE ->
            "وصل إلى +$threshold نقاط وحسم الفوز!"
        GameEndReason.ELIMINATION ->
            if (isSolo) {
                "فاز بعد إقصاء باقي اللاعبين عند -$threshold نقاط!"
            } else {
                "فاز بعد إقصاء باقي الفرق عند -$threshold نقاط!"
            }
        GameEndReason.NONE -> ""
    }
    val rankedPlayers = remember(snapshot.players) {
        snapshot.players.sortedWith(
            compareByDescending<PlayerInfo> { it.contributionUnits }
                .thenByDescending { it.correctCount }
                .thenByDescending { it.contributionCount }
        )
    }
    val mvpPlayer: PlayerInfo? = rankedPlayers.firstOrNull { it.contributionCount > 0 || it.contributionUnits != 0 }
    val eliminatedLabels = remember(snapshot) {
        if (isSolo) {
            snapshot.players.filter { snapshot.isPlayerEliminated(it.id) }.map { it.name }
        } else {
            snapshot.activeTeams().filter { snapshot.isTeamEliminated(it) }.map { snapshot.teamName(it) }
        }
    }

    FloatingSpaceCard(
        modifier = modifier.fillMaxWidth(),
        glowColor = GoldAccent,
        containerColor = Color(0xFF151E32),
        cornerRadius = 18.dp,
        showTopAccent = true
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.EmojiEvents,
                contentDescription = "الفائز",
                tint = GoldAccent,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "فوز $winnerName!",
                style = MaterialTheme.typography.headlineLarge,
                color = winnerColor,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = reasonText,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )

            if (eliminatedLabels.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BuzzerRedGlow.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, BuzzerRedGlow.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = if (isSolo) {
                            "المستبعدون: ${eliminatedLabels.joinToString("، ")}"
                        } else {
                            "الفرق المستبعدة: ${eliminatedLabels.joinToString("، ")}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = BuzzerRedGlow,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (mvpPlayer != null) {
                val totalJudged = mvpPlayer.correctCount + mvpPlayer.wrongCount
                val accuracy = if (totalJudged > 0) (mvpPlayer.correctCount * 100) / totalJudged else 0
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = GoldAccent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.65f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "أفضل لاعب في الجولة (MVP): ${mvpPlayer.name}",
                                style = MaterialTheme.typography.titleMedium,
                                color = GoldAccent,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${formatScoreUnits(mvpPlayer.contributionUnits)} نقطة • ${mvpPlayer.correctCount} صح • ${mvpPlayer.wrongCount} خطأ • دقة $accuracy%",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                val otherActive = rankedPlayers.filter { it.contributionCount > 0 || it.contributionUnits != 0 }.take(5)
                if (otherActive.size > 1) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        otherActive.forEachIndexed { idx, p ->
                            val dotColor = if (isSolo) GoldAccent else TeamPalette.colorFor(p.team)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ArenaCardElevated,
                                border = BorderStroke(1.dp, ArenaBorder)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        fontFamily = MonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (idx == 0) GoldAccent else TextSecondary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = p.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${p.correctCount}✓ ${p.wrongCount}✗",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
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
            }

            if (!isSolo) {
                val activeTeams = snapshot.activeTeams()
                val anyJudged = activeTeams.any { side ->
                    snapshot.players.any { it.team == side && (it.correctCount + it.wrongCount) > 0 }
                }
                if (anyJudged) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        activeTeams.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { side ->
                                    val tPlayers = snapshot.players.filter { it.team == side }
                                    val totalJudged = tPlayers.sumOf { it.correctCount + it.wrongCount }
                                    val correct = tPlayers.sumOf { it.correctCount }
                                    val acc = if (totalJudged > 0) (correct * 100) / totalJudged else 0
                                    val tColor = TeamPalette.colorFor(side)
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        color = tColor.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, tColor.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = "${snapshot.teamName(side)}: $correct✓ ($acc%)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tColor,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                        )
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

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FloatingActionPill(
                    text = "مشاركة النتيجة",
                    accentColor = BuzzerGreenLight,
                    containerColor = BuzzerGreenLight.copy(alpha = 0.2f),
                    contentColor = BuzzerGreenLight,
                    height = 42.dp,
                    onClick = {
                        val recap = buildMatchRecapText(snapshot)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, recap)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(shareIntent, "مشاركة ملخص المباراة"))
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("share_match_recap_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = null,
                            tint = BuzzerGreenLight,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FloatingActionPill(
                    text = "نسخ الملخص",
                    accentColor = TeamBlue,
                    containerColor = TeamBlue.copy(alpha = 0.2f),
                    contentColor = TeamBlue,
                    height = 42.dp,
                    onClick = {
                        val recap = buildMatchRecapText(snapshot)
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("Mentem Vs Recap", recap))
                        Toast.makeText(context, "تم نسخ ملخص المباراة!", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("copy_match_recap_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = null,
                            tint = TeamBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            if (isReferee) {
                Spacer(modifier = Modifier.height(10.dp))
                FloatingActionPill(
                    text = "ابدأ جولة جديدة (تصفير النقاط)",
                    accentColor = GoldAccent,
                    containerColor = GoldAccent,
                    contentColor = Color(0xFF060913),
                    height = 48.dp,
                    onClick = onPlayAgain,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("play_again_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = Color(0xFF060913)
                        )
                    }
                )
            }
        }
    }
}

@Composable
fun ContributionStatPill(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    @Suppress("UNUSED_PARAMETER") floatPhase: Float = 0.7f,
    modifier: Modifier = Modifier
) {
    FloatingSpaceCard(
        modifier = modifier,
        glowColor = valueColor,
        containerColor = ArenaCard,
        cornerRadius = 14.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = valueColor
            )
        }
    }
}
