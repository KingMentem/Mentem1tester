package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.ArenaBg

/**
 * Ultra-light, power-saving ambient glow Arena backdrop.
 * - Uses a single slow 9-second sinusoidal alpha modulation (GPU-only drawRect alpha,
 *   zero brush reallocations, zero recomposition) when animations are enabled.
 * - Completely disables animation loops when [LocalNoAnimations] is true (0% CPU/GPU overhead).
 */
@Composable
fun SpaceCosmosBackground(
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val noAnimations = LocalNoAnimations.current
    val shouldAnimate = animate && !noAnimations

    val glowPhase = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "ambientGlow")
        val anim by transition.animateFloat(
            initialValue = 0.58f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 9000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "ambientAlpha"
        )
        anim
    } else {
        0.78f
    }

    val baseGradient = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF060A13),
                ArenaBg,
                Color(0xFF0B1222)
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseGradient)
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val cornerRadius = maxOf(w, h).coerceAtLeast(1f) * 0.65f

                    val redCornerBrush = Brush.radialGradient(
                        colors = listOf(Color(0x2EFF3B5C), Color(0x0EFF3B5C), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = cornerRadius
                    )
                    val blueCornerBrush = Brush.radialGradient(
                        colors = listOf(Color(0x2E2B8CFF), Color(0x0E2B8CFF), Color.Transparent),
                        center = Offset(w, 0f),
                        radius = cornerRadius
                    )
                    val centerBottomBrush = Brush.radialGradient(
                        colors = listOf(Color(0x1E10B981), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.92f),
                        radius = cornerRadius * 0.85f
                    )
                    val topCenterGlowBrush = Brush.radialGradient(
                        colors = listOf(Color(0x14FACC15), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.14f),
                        radius = cornerRadius * 0.55f
                    )

                    onDrawBehind {
                        if (w <= 0f || h <= 0f) return@onDrawBehind
                        val inversePhase = (1.58f - glowPhase).coerceIn(0.55f, 1.0f)
                        drawRect(brush = redCornerBrush, alpha = glowPhase)
                        drawRect(brush = blueCornerBrush, alpha = inversePhase)
                        drawRect(brush = topCenterGlowBrush, alpha = 0.55f + (glowPhase - 0.58f) * 0.8f)
                        drawRect(brush = centerBottomBrush, alpha = 0.72f + (inversePhase - 0.55f) * 0.5f)
                    }
                }
        )

        content()
    }
}
