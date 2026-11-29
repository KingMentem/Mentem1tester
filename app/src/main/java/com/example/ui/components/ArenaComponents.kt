package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BuzzerGateMode
import com.example.model.BuzzerVisualState
import com.example.model.GameConstants
import com.example.model.GameResultStatus
import com.example.model.GameStateSnapshot
import com.example.model.PlayerInfo
import com.example.model.ScoreMath
import com.example.model.TeamSide
import com.example.ui.theme.ArenaBorder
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
import com.example.ui.theme.TeamRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.BuzzerDisplayState
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

fun formatScore(score: Int): String = if (score > 0) "+$score" else "$score"

fun formatScoreUnits(units: Int): String = ScoreMath.formatUnits(units, showPlus = true)

fun formatCountdownSeconds(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val tenths = (clamped + 99L) / 100L
    val whole = tenths / 10L
    val frac = tenths % 10L
    return String.format(Locale.US, "%d.%d", whole, frac)
}

/**
 * Zero-gravity floating glassmorphic card with pointer hover lift, spring press bounce,
 * and subtle asynchronous orbital bobbing.
 */
@Composable
fun FloatingSpaceCard(
    modifier: Modifier = Modifier,
    glowColor: Color = TeamBlue,
    containerColor: Color = Color(0xBD10192D),
    cornerRadius: Dp = 22.dp,
    floatAmplitudeDp: Float = 3.5f,
    floatPhaseOffset: Float = 0f,
    enableTilt: Boolean = true,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val density = LocalDensity.current

    val shouldFloat = floatAmplitudeDp > 0f || enableTilt
    val phaseState = if (shouldFloat) {
        val floatTransition = rememberInfiniteTransition(label = "zeroG_$floatPhaseOffset")
        floatTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "zeroGPhase"
        )
    } else {
        null
    }

    val targetScale = when {
        isPressed && enabled -> 0.968f
        isHovered && enabled -> 1.022f
        else -> 1f
    }
    val scaleState = animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "hoverScale"
    )

    val borderWidth by animateDpAsState(
        targetValue = if (isHovered || isPressed) 2.dp else 1.25.dp,
        animationSpec = tween(150),
        label = "hoverBorder"
    )

    val rimColor by animateColorAsState(
        targetValue = when {
            isPressed -> glowColor
            isHovered -> glowColor.copy(alpha = 0.95f)
            else -> glowColor.copy(alpha = 0.52f)
        },
        animationSpec = tween(150),
        label = "rimColor"
    )

    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val floatAmpPx = remember(floatAmplitudeDp, density) { with(density) { floatAmplitudeDp.dp.toPx() } }
    val cardGradient = remember(glowColor, isHovered) {
        Brush.linearGradient(
            colors = listOf(
                glowColor.copy(alpha = if (isHovered) 0.16f else 0.08f),
                Color.Transparent,
                Color(0x14FFFFFF)
            )
        )
    }

    Surface(
        modifier = modifier
            .then(
                if (phaseState != null || onClick != null) {
                    Modifier.graphicsLayer {
                        if (phaseState != null) {
                            val phase = phaseState.value
                            translationY = sin(phase + floatPhaseOffset) * floatAmpPx
                            rotationZ = if (enableTilt) sin(phase * 0.7f + floatPhaseOffset) * 0.45f else 0f
                        }
                        if (onClick != null) {
                            val s = scaleState.value
                            scaleX = s
                            scaleY = s
                        }
                    }
                } else {
                    Modifier
                }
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
        color = containerColor,
        border = BorderStroke(borderWidth, rimColor),
        shadowElevation = if (isHovered) 12.dp else 0.dp
    ) {
        Box(modifier = Modifier.background(cardGradient)) {
            Column(content = content)
        }
    }
}

@Composable
fun FloatingActionPill(
    text: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = accentColor.copy(alpha = 0.18f),
    contentColor: Color = accentColor,
    height: Dp = 44.dp,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val scaleState = animateFloatAsState(
        targetValue = when {
            isPressed -> 0.94f
            isHovered -> 1.04f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pillScale"
    )

    val shape = remember { RoundedCornerShape(14.dp) }
    Surface(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .hoverable(interactionSource)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = accentColor),
                onClick = onClick
            ),
        shape = shape,
        color = if (isHovered) accentColor.copy(alpha = 0.28f) else containerColor,
        border = BorderStroke(if (isHovered) 1.5.dp else 1.dp, accentColor.copy(alpha = if (isHovered) 0.9f else 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(6.dp))
            }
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

@Composable
fun TeamScoreCompactCard(
    teamName: String,
    scoreUnits: Int,
    side: TeamSide,
    isMyTeam: Boolean = false,
    targetThreshold: Int = GameConstants.DEFAULT_TARGET_THRESHOLD,
    modifier: Modifier = Modifier
) {
    val accent = if (side == TeamSide.RED) TeamRed else TeamBlue
    val container = if (side == TeamSide.RED) Color(0xBF2E0F1B) else Color(0xBF0E213D)
    val thresholdUnits = targetThreshold * ScoreMath.SCALE

    FloatingSpaceCard(
        modifier = modifier,
        glowColor = accent,
        containerColor = container,
        cornerRadius = 20.dp,
        floatAmplitudeDp = 2.8f,
        floatPhaseOffset = if (side == TeamSide.RED) 0f else 1.8f,
        enableTilt = false
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isMyTeam) "$teamName (فريقك)" else teamName,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = formatScoreUnits(scoreUnits),
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 32.sp,
                color = when {
                    scoreUnits >= thresholdUnits -> GoldAccent
                    scoreUnits <= -thresholdUnits -> BuzzerRedGlow
                    else -> TextPrimary
                }
            )
            Spacer(modifier = Modifier.height(6.dp))
            ScoreProgressMeter(
                scoreUnits = scoreUnits,
                accentColor = accent,
                targetThreshold = targetThreshold
            )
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
    val safeThresholdUnits = (targetThreshold.coerceAtLeast(1) * ScoreMath.SCALE).toFloat()
    val normalized by animateFloatAsState(
        targetValue = ((scoreUnits + safeThresholdUnits) / (2f * safeThresholdUnits)).coerceIn(0f, 1f),
        animationSpec = spring(),
        label = "scoreMeter"
    )
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
    ) {
        drawRect(color = Color(0x33FFFFFF))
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
 * Huge Half-Screen Cosmic Buzzer Dome matching the exact user specification:
 * - READY_GRAY: Luminous floating gray ("منور رمادي")
 * - ANSWERING_GREEN: Vivid emerald green ("بينور اخضر") counting down
 * - COOLDOWN_RED: Red ("يرجع احمر") counting down before returning to gray
 * - LOCKED_RED: Red while another player answers or when locked by Referee's gateMode
 */
@Composable
fun HalfScreenBuzzerPad(
    displayState: BuzzerDisplayState,
    activeResponderName: String?,
    activeResponderTeam: TeamSide?,
    isGameOver: Boolean,
    gateMode: BuzzerGateMode = BuzzerGateMode.OPEN_ALL,
    onBuzz: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val density = LocalDensity.current

    val targetBaseColor = when (displayState.visualState) {
        BuzzerVisualState.READY_GRAY -> BuzzerGrayBase
        BuzzerVisualState.ANSWERING_GREEN -> BuzzerGreenBase
        BuzzerVisualState.COOLDOWN_RED, BuzzerVisualState.LOCKED_RED -> BuzzerRedBase
    }
    val targetGlowColor = when (displayState.visualState) {
        BuzzerVisualState.READY_GRAY -> BuzzerGrayLight
        BuzzerVisualState.ANSWERING_GREEN -> BuzzerGreenLight
        BuzzerVisualState.COOLDOWN_RED, BuzzerVisualState.LOCKED_RED -> BuzzerRedLight
    }
    val targetRimColor = when (displayState.visualState) {
        BuzzerVisualState.READY_GRAY -> BuzzerGrayRim
        BuzzerVisualState.ANSWERING_GREEN -> BuzzerGreenGlow
        BuzzerVisualState.COOLDOWN_RED, BuzzerVisualState.LOCKED_RED -> BuzzerRedGlow
    }

    val baseColor by animateColorAsState(targetBaseColor, tween(110), label = "buzzerBase")
    val glowColor by animateColorAsState(targetGlowColor, tween(110), label = "buzzerGlow")
    val rimColor by animateColorAsState(targetRimColor, tween(110), label = "buzzerRim")

    val infiniteTransition = rememberInfiniteTransition(label = "buzzerOrbital")
    val pulseState = infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.055f,
        animationSpec = infiniteRepeatable(
            animation = tween(520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )
    val orbitAngleState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(9_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitAngle"
    )
    val floatWaveState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(3_800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "buzzerFloat"
    )

    val isEnabled = displayState.visualState == BuzzerVisualState.READY_GRAY && !isGameOver
    val interactiveScaleState = animateFloatAsState(
        targetValue = when {
            isPressed && isEnabled -> 0.96f
            isHovered && isEnabled -> 1.018f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "buzzerPressScale"
    )

    val isAnswering = displayState.visualState == BuzzerVisualState.ANSWERING_GREEN
    val floatAmpPx = remember(density) { with(density) { 3.dp.toPx() } }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(24f, 18f), 0f) }
    val progress = if (displayState.totalPhaseMs > 0L) {
        (displayState.remainingMs.toFloat() / displayState.totalPhaseMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val shape = remember { RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp, bottomStart = 26.dp, bottomEnd = 26.dp) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = sin(floatWaveState.value) * floatAmpPx
                val s = interactiveScaleState.value
                scaleX = s
                scaleY = s
            }
            .hoverable(interactionSource)
            .testTag("half_screen_buzzer_button")
            .clip(shape)
            .clickable(
                enabled = isEnabled,
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = Color.White),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onBuzz()
                }
            ),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(if (isHovered && isEnabled) 3.5.dp else 2.5.dp, rimColor.copy(alpha = 0.9f)),
        shadowElevation = if (isHovered) 14.dp else 6.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(glowColor, baseColor, baseColor.copy(alpha = 0.92f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            // Rotating orbital ring + countdown ring (deferred state reads -> zero recomposition!)
            Canvas(
                modifier = Modifier
                    .size(230.dp)
                    .graphicsLayer {
                        val p = if (isAnswering) pulseState.value else 1f
                        scaleX = p
                        scaleY = p
                    }
            ) {
                // Outer dashed rotating orbital ring
                rotate(degrees = orbitAngleState.value) {
                    drawCircle(
                        color = Color(0x45FFFFFF),
                        radius = size.minDimension * 0.49f,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            pathEffect = dashEffect
                        )
                    )
                }

                if (displayState.visualState != BuzzerVisualState.READY_GRAY) {
                    val strokeWidth = 10.dp.toPx()
                    val pad = 16.dp.toPx()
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
                        color = Color(0x33FFFFFF),
                        radius = size.minDimension * 0.40f,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                    drawCircle(
                        color = Color(0x1EFFFFFF),
                        radius = size.minDimension * 0.36f
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            ) {
                when (displayState.visualState) {
                    BuzzerVisualState.READY_GRAY -> {
                        Icon(
                            imageVector = Icons.Filled.TouchApp,
                            contentDescription = "اضغط الجرس",
                            tint = Color.White,
                            modifier = Modifier.size(58.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (isGameOver) "انتهت المباراة" else "اضغط للإجابة",
                            style = MaterialTheme.typography.headlineLarge,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color(0x3D000000)
                        ) {
                            Text(
                                text = if (isGameOver) "بانتظار الحكم لجولة جديدة" else "متاح الآن • منور رمادي",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }

                    BuzzerVisualState.ANSWERING_GREEN -> {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = "دورك للإجابة",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = formatCountdownSeconds(displayState.remainingMs),
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 62.sp,
                            color = Color.White
                        )
                        Text(
                            text = "دورك! جاوب الآن",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                    }

                    BuzzerVisualState.COOLDOWN_RED -> {
                        Icon(
                            imageVector = Icons.Filled.HourglassTop,
                            contentDescription = "فترة انتظار",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = formatCountdownSeconds(displayState.remainingMs),
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 58.sp,
                            color = Color.White
                        )
                        Text(
                            text = "انتهى وقتك — انتظر ${formatCountdownSeconds(displayState.remainingMs)} ث",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                    }

                    BuzzerVisualState.LOCKED_RED -> {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "الجرس مغلق",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                        if (displayState.remainingMs == 0L && gateMode != BuzzerGateMode.OPEN_ALL) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (gateMode == BuzzerGateMode.LOCKED_ALL) "الجرس مقفل من الحكم" else "مقفل على فريقك",
                                style = MaterialTheme.typography.headlineLarge,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color(0x40000000)
                            ) {
                                Text(
                                    text = if (gateMode == BuzzerGateMode.LOCKED_ALL) {
                                        "بانتظار فتح الحكم للأزرار"
                                    } else {
                                        "فرصة سرقة للفريق الآخر الآن!"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        } else {
                            Text(
                                text = formatCountdownSeconds(displayState.remainingMs),
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 56.sp,
                                color = Color.White
                            )
                            val speaker = activeResponderName ?: "لاعب آخر"
                            Text(
                                text = "$speaker يجاوب الآن...",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (activeResponderTeam != null) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0x40000000)
                                ) {
                                    Text(
                                        text = if (activeResponderTeam == TeamSide.RED) "الفريق الأحمر" else "الفريق الأزرق",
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
    }
}

@Composable
fun GameOverBannerCard(
    snapshot: GameStateSnapshot,
    isReferee: Boolean,
    onPlayAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val winnerSide = snapshot.resultStatus.winningTeam() ?: return
    val winnerName = if (winnerSide == TeamSide.RED) snapshot.teamRedName else snapshot.teamBlueName
    val winnerColor = if (winnerSide == TeamSide.RED) TeamRed else TeamBlue
    val threshold = snapshot.targetThreshold
    val reasonText = when (snapshot.resultStatus) {
        GameResultStatus.RED_WIN_SCORE, GameResultStatus.BLUE_WIN_SCORE ->
            "وصل إلى +$threshold نقاط وحسم الفوز!"
        GameResultStatus.RED_LOSE_NEGATIVE ->
            "خسر ${snapshot.teamRedName} بوصوله إلى -$threshold نقاط!"
        GameResultStatus.BLUE_LOSE_NEGATIVE ->
            "خسر ${snapshot.teamBlueName} بوصوله إلى -$threshold نقاط!"
        GameResultStatus.PLAYING -> ""
    }
    val rankedPlayers = remember(snapshot.players) {
        snapshot.players.sortedWith(
            compareByDescending<PlayerInfo> { it.contributionUnits }
                .thenByDescending { it.correctCount }
                .thenByDescending { it.contributionCount }
        )
    }
    val mvpPlayer: PlayerInfo? = rankedPlayers.firstOrNull { it.contributionCount > 0 || it.contributionUnits != 0 }

    FloatingSpaceCard(
        modifier = modifier.fillMaxWidth(),
        glowColor = GoldAccent,
        containerColor = Color(0xD4162038),
        cornerRadius = 24.dp,
        floatAmplitudeDp = 4f
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.EmojiEvents,
                contentDescription = "الفائز",
                tint = GoldAccent,
                modifier = Modifier.size(44.dp)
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

            if (mvpPlayer != null) {
                val totalJudged = mvpPlayer.correctCount + mvpPlayer.wrongCount
                val accuracy = if (totalJudged > 0) (mvpPlayer.correctCount * 100) / totalJudged else 0
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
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

                val otherActive = rankedPlayers.filter { it.contributionCount > 0 || it.contributionUnits != 0 }.take(4)
                if (otherActive.size > 1) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        otherActive.forEachIndexed { idx, p ->
                            val teamColor = if (p.team == TeamSide.RED) TeamRed else TeamBlue
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0x7310192D),
                                border = BorderStroke(1.dp, ArenaBorder.copy(alpha = 0.6f))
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
                                            .background(teamColor)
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

            if (isReferee) {
                Spacer(modifier = Modifier.height(14.dp))
                FloatingActionPill(
                    text = "ابدأ جولة جديدة (تصفير النقاط)",
                    accentColor = GoldAccent,
                    containerColor = GoldAccent,
                    contentColor = Color(0xFF060913),
                    height = 50.dp,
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
    floatPhase: Float = 0.7f,
    modifier: Modifier = Modifier
) {
    FloatingSpaceCard(
        modifier = modifier,
        glowColor = valueColor,
        containerColor = Color(0xB8111A2E),
        cornerRadius = 16.dp,
        floatAmplitudeDp = 2.2f,
        floatPhaseOffset = floatPhase,
        enableTilt = false
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Text(
                text = value,
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = valueColor
            )
        }
    }
}
