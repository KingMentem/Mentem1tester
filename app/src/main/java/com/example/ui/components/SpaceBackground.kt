package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class StarFieldArrays(count: Int) {
    val xFrac = FloatArray(count)
    val yFrac = FloatArray(count)
    val radiusDp = FloatArray(count)
    val depth = FloatArray(count)
    val twinkleOffset = FloatArray(count)
    val twinkleSpeed = FloatArray(count)
    val colors = Array(count) { Color.White }

    init {
        val rng = Random(4209)
        val palette = arrayOf(
            Color(0xFFFFFFFF),
            Color(0xFFBFDBFE),
            Color(0xFFFDE68A),
            Color(0xFFA7F3D0),
            Color(0xFFDDD6FE)
        )
        for (i in 0 until count) {
            xFrac[i] = rng.nextFloat()
            yFrac[i] = rng.nextFloat()
            radiusDp[i] = 0.8f + rng.nextFloat() * 1.9f
            depth[i] = 0.25f + (i % 4) * 0.22f
            twinkleOffset[i] = rng.nextFloat() * 6.28318f
            twinkleSpeed[i] = 1.4f + rng.nextFloat() * 2.8f
            colors[i] = palette[i % palette.size]
        }
    }
}

private class CosmicDustParticles(count: Int) {
    val xFrac = FloatArray(count)
    val yFrac = FloatArray(count)
    val speedX = FloatArray(count)
    val speedY = FloatArray(count)
    val radiusDp = FloatArray(count)
    val baseAlpha = FloatArray(count)
    val colors = Array(count) { Color.White }

    init {
        val rng = Random(9187)
        val dustPalette = arrayOf(
            Color(0xFF60A5FA),
            Color(0xFF34D399),
            Color(0xFFA78BFA),
            Color(0xFFFBBF24)
        )
        for (i in 0 until count) {
            xFrac[i] = rng.nextFloat()
            yFrac[i] = rng.nextFloat()
            speedX[i] = (rng.nextFloat() - 0.5f) * 0.6f
            speedY[i] = 0.55f + rng.nextFloat() * 1.25f
            radiusDp[i] = 1.1f + rng.nextFloat() * 2.1f
            baseAlpha[i] = 0.14f + rng.nextFloat() * 0.26f
            colors[i] = dustPalette[i % dustPalette.size]
        }
    }
}

private data class GalaxySpec(
    val xFrac: Float,
    val yFrac: Float,
    val baseRadiusDp: Float,
    val coreColor: Color,
    val armColor: Color,
    val driftSpeed: Float,
    val phase: Float
)

/**
 * Zero-recomposition, zero-allocation 60-120fps animated space particles & stars Canvas.
 * Uses primitive arrays + drawWithCache so Brushes are cached once per layout size
 * and animated State values are read strictly inside onDrawBehind (Render Phase only).
 */
@Composable
fun SpaceCosmosBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val stars = remember { StarFieldArrays(68) }
    val particles = remember { CosmicDustParticles(26) }
    val galaxies = remember {
        arrayOf(
            GalaxySpec(0.18f, 0.18f, 96f, Color(0x383B82F6), Color(0x168B5CF6), 1f, 0.4f),
            GalaxySpec(0.84f, 0.36f, 78f, Color(0x3310B981), Color(0x1406B6D4), -0.8f, 2.1f),
            GalaxySpec(0.32f, 0.78f, 110f, Color(0x2EFF3B5C), Color(0x147C3AED), 0.6f, 4.2f)
        )
    }

    val spaceTransition = rememberInfiniteTransition(label = "spaceCosmos")
    val cosmicCycleState = spaceTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 48_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "cosmicCycle"
    )
    val twinkleCycleState = spaceTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7_500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "twinkleCycle"
    )

    val bgBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF040712),
                Color(0xFF091126),
                Color(0xFF050814)
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val densityPx = density

                    // Pre-allocate galaxy radial brushes centered at origin (0,0) once per size change
                    val galaxyBrushes = Array(galaxies.size) { i ->
                        val r = galaxies[i].baseRadiusDp * densityPx
                        Brush.radialGradient(
                            colors = listOf(galaxies[i].coreColor, galaxies[i].armColor, Color.Transparent),
                            center = Offset.Zero,
                            radius = r.coerceAtLeast(1f)
                        )
                    }
                    val galaxyRadii = FloatArray(galaxies.size) { i ->
                        galaxies[i].baseRadiusDp * densityPx
                    }
                    val galaxyCoreRadius = 2.2f * densityPx
                    val meteorTailLen = 58f * densityPx
                    val meteorStroke = 2f * densityPx
                    val driftAmpX = 18f * densityPx
                    val driftAmpY = 14f * densityPx
                    val twoPi = (2.0 * PI).toFloat()

                    onDrawBehind {
                        if (w <= 0f || h <= 0f) return@onDrawBehind

                        val cosmicCycle = cosmicCycleState.value
                        val twinkleCycle = twinkleCycleState.value

                        // 1. Distant mini-galaxies (zero shader allocation via translate+rotate)
                        for (i in galaxies.indices) {
                            val g = galaxies[i]
                            val r = galaxyRadii[i]
                            val angle = cosmicCycle * 360f * g.driftSpeed
                            val phaseAngle = cosmicCycle * twoPi + g.phase
                            val cx = w * g.xFrac + sin(phaseAngle) * driftAmpX
                            val cy = h * g.yFrac + cos(phaseAngle) * driftAmpY

                            translate(left = cx, top = cy) {
                                rotate(degrees = angle, pivot = Offset.Zero) {
                                    drawOval(
                                        brush = galaxyBrushes[i],
                                        topLeft = Offset(-r, -r * 0.52f),
                                        size = Size(r * 2f, r * 1.04f)
                                    )
                                    drawCircle(
                                        color = Color(0x55FFFFFF),
                                        radius = galaxyCoreRadius,
                                        center = Offset.Zero
                                    )
                                }
                            }
                        }

                        // 2. Parallax twinkling stars (primitive arrays, zero alloc)
                        val starCount = stars.xFrac.size
                        for (i in 0 until starCount) {
                            val depth = stars.depth[i]
                            var yNorm = (stars.yFrac[i] + cosmicCycle * depth) % 1f
                            if (yNorm < 0f) yNorm += 1f
                            var xNorm = (stars.xFrac[i] + cosmicCycle * depth * 0.15f) % 1f
                            if (xNorm < 0f) xNorm += 1f

                            val cx = xNorm * w
                            val cy = yNorm * h
                            val twinkle = 0.35f + 0.65f *
                                ((sin(twinkleCycle * stars.twinkleSpeed[i] + stars.twinkleOffset[i]) + 1f) * 0.5f)
                            val radiusPx = stars.radiusDp[i] * densityPx
                            val baseColor = stars.colors[i]

                            drawCircle(
                                color = baseColor.copy(alpha = twinkle * 0.85f),
                                radius = radiusPx,
                                center = Offset(cx, cy)
                            )
                            if (stars.radiusDp[i] > 2.1f) {
                                drawCircle(
                                    color = baseColor.copy(alpha = twinkle * 0.22f),
                                    radius = radiusPx * 2.5f,
                                    center = Offset(cx, cy)
                                )
                            }
                        }

                        // 3. Drifting luminous cosmic dust particles
                        val dustCount = particles.xFrac.size
                        for (i in 0 until dustCount) {
                            var px = (particles.xFrac[i] + cosmicCycle * particles.speedX[i]) % 1f
                            if (px < 0f) px += 1f
                            var py = (particles.yFrac[i] + cosmicCycle * particles.speedY[i]) % 1f
                            if (py < 0f) py += 1f

                            val cx = px * w
                            val cy = py * h
                            val pRadius = particles.radiusDp[i] * densityPx
                            val pulse = 0.6f + 0.4f * sin(twinkleCycle + i)
                            val alpha = particles.baseAlpha[i] * pulse

                            drawCircle(
                                color = particles.colors[i].copy(alpha = alpha),
                                radius = pRadius,
                                center = Offset(cx, cy)
                            )
                        }

                        // 4. Subtle shooting star
                        val meteorProgress = (cosmicCycle * 5f) % 1f
                        if (meteorProgress < 0.16f) {
                            val t = meteorProgress / 0.16f
                            val startX = w * 0.85f - t * w * 0.55f
                            val startY = h * 0.08f + t * h * 0.26f
                            val alpha = (1f - t) * 0.72f
                            drawLine(
                                color = Color.White.copy(alpha = alpha),
                                start = Offset(startX, startY),
                                end = Offset(startX + meteorTailLen * 0.35f, startY - meteorTailLen * 0.16f),
                                strokeWidth = meteorStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = Color(0xFF60A5FA).copy(alpha = alpha * 0.45f),
                                start = Offset(startX + meteorTailLen * 0.35f, startY - meteorTailLen * 0.16f),
                                end = Offset(startX + meteorTailLen, startY - meteorTailLen * 0.45f),
                                strokeWidth = meteorStroke * 0.75f,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
        )

        content()
    }
}
