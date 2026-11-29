package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ArenaDarkColorScheme = darkColorScheme(
    primary = TeamBlue,
    onPrimary = TextPrimary,
    primaryContainer = TeamBlueDark,
    onPrimaryContainer = TextPrimary,
    secondary = BuzzerGreenLight,
    onSecondary = ArenaBg,
    secondaryContainer = Color(0xFF0A2E22),
    onSecondaryContainer = BuzzerGreenGlow,
    tertiary = GoldAccent,
    onTertiary = ArenaBg,
    error = BuzzerRedLight,
    onError = TextPrimary,
    background = ArenaBg,
    onBackground = TextPrimary,
    surface = ArenaSurface,
    onSurface = TextPrimary,
    surfaceVariant = ArenaCard,
    onSurfaceVariant = TextSecondary,
    outline = ArenaBorder
)

@Composable
fun QuizBuzzerTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ArenaDarkColorScheme,
        typography = Typography,
        content = content
    )
}
