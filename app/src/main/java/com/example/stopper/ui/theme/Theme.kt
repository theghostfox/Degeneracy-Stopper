package com.example.stopper.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Farben haben feste Bedeutungen: Grün = geschützt / Hauptaktion, Rot = ungeschützt / Löschen,
 * Gelb = gesperrt oder Hinweis, Blau = Information.
 */
object StopperColors {
    val Background = Color(0xFF0B0F17)
    val Surface = Color(0xFF131A27)
    val SurfaceElevated = Color(0xFF1D2738)
    val Outline = Color(0xFF2A3650)
    val Green = Color(0xFF34D399)
    val GreenSoft = Color(0x2634D399)
    val GreenTrack = Color(0xFF059669)
    val Red = Color(0xFFF87171)
    val RedSoft = Color(0x26F87171)
    val RedButton = Color(0xFFB91C1C)
    val Amber = Color(0xFFFBBF24)
    val AmberSoft = Color(0x26FBBF24)
    val Blue = Color(0xFF7DB4FF)
    val BlueSoft = Color(0x267DB4FF)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFFA3B1C6)
}

private val Scheme = darkColorScheme(
    primary = StopperColors.Green,
    onPrimary = Color(0xFF03291D),
    primaryContainer = Color(0xFF0B3B2C),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = StopperColors.Blue,
    onSecondary = Color(0xFF0A1F3D),
    secondaryContainer = Color(0xFF0F3A2D),
    onSecondaryContainer = StopperColors.Green,
    tertiary = StopperColors.Amber,
    onTertiary = Color(0xFF291802),
    error = StopperColors.Red,
    onError = Color(0xFF3B0A0A),
    background = StopperColors.Background,
    onBackground = StopperColors.TextPrimary,
    surface = StopperColors.Surface,
    onSurface = StopperColors.TextPrimary,
    surfaceVariant = StopperColors.SurfaceElevated,
    onSurfaceVariant = StopperColors.TextSecondary,
    surfaceContainerLowest = StopperColors.Background,
    surfaceContainerLow = StopperColors.Surface,
    surfaceContainer = StopperColors.Surface,
    surfaceContainerHigh = StopperColors.Surface,
    surfaceContainerHighest = StopperColors.SurfaceElevated,
    inverseSurface = StopperColors.SurfaceElevated,
    inverseOnSurface = StopperColors.TextPrimary,
    outline = Color(0xFF52617D),
    outlineVariant = StopperColors.Outline
)

private val Type = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = bodyLarge.copy(fontWeight = FontWeight.Medium)
    )
}

private val CornerShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun StopperTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, shapes = CornerShapes, content = content)
}
