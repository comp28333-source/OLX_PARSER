package com.parser.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Immutable
object AppColors {
    val Bg = Color(0xFF12151B)
    val Surface = Color(0xFF1A1F28)
    val SurfaceAlt = Color(0xFF232936)
    val Primary = Color(0xFF22D3EE)
    val Secondary = Color(0xFF10B981)
    val Warning = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF94A3B8)
    val Border = Color(0xFF2E3646)
    val LocalBadge = Color(0xFF0EA5E9)
    val UkraineBadge = Color(0xFFEAB308)
}

private val DarkScheme = darkColorScheme(
    primary = AppColors.Primary,
    onPrimary = Color(0xFF061319),
    secondary = AppColors.Secondary,
    onSecondary = Color(0xFF041911),
    background = AppColors.Bg,
    onBackground = AppColors.TextPrimary,
    surface = AppColors.Surface,
    onSurface = AppColors.TextPrimary,
    surfaceVariant = AppColors.SurfaceAlt,
    onSurfaceVariant = AppColors.TextMuted,
    error = AppColors.Danger,
    outline = AppColors.Border
)

@Composable
fun OParserTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkScheme, content = content)
}
