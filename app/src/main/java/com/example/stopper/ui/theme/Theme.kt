package com.example.stopper.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object StopperColors {
    val Background = Color(0xFF0B0F17)
    val Surface = Color(0xFF131926)
    val SurfaceElevated = Color(0xFF1B2335)
    val Outline = Color(0xFF28334A)
    val Crimson = Color(0xFFEF4444)
    val CrimsonSoft = Color(0x2AEF4444)
    val Emerald = Color(0xFF10B981)
    val EmeraldSoft = Color(0x2610B981)
    val Amber = Color(0xFFF59E0B)
    val AmberSoft = Color(0x26F59E0B)
    val Blue = Color(0xFF3B82F6)
    val BlueSoft = Color(0x263B82F6)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
}

private val DarkScheme = darkColorScheme(
    primary = StopperColors.Crimson,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B151B),
    onPrimaryContainer = Color(0xFFFCA5A5),
    secondary = StopperColors.Emerald,
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF0D2E25),
    onSecondaryContainer = Color(0xFF6EE7B7),
    tertiary = StopperColors.Amber,
    onTertiary = Color(0xFF291802),
    background = StopperColors.Background,
    onBackground = StopperColors.TextPrimary,
    surface = StopperColors.Surface,
    onSurface = StopperColors.TextPrimary,
    surfaceVariant = StopperColors.SurfaceElevated,
    onSurfaceVariant = StopperColors.TextSecondary,
    outline = StopperColors.Outline,
    outlineVariant = StopperColors.Outline
)

@Composable
fun StopperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}
