package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class SemanticColors(
    val connected: Color,
    val connectedContainer: Color,
    val connecting: Color,
    val connectingContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val rx: Color,
    val tx: Color,
    val borderSubtle: Color,
    val cardElevated: Color
)

val LocalSemanticColors = staticCompositionLocalOf {
    SemanticColors(
        connected = NeonGreen,
        connectedContainer = NeonGreenContainerDark,
        connecting = AmberSignal,
        connectingContainer = AmberContainerDark,
        error = CrimsonSignal,
        errorContainer = CrimsonContainerDark,
        rx = ElectricBlue,
        tx = IndigoSignal,
        borderSubtle = ObsidianBorder,
        cardElevated = ObsidianSurfaceHigh
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = NeonGreen,
    onPrimary = Color(0xFF021A0D),
    primaryContainer = NeonGreenContainerDark,
    onPrimaryContainer = NeonGreen,
    secondary = ElectricBlue,
    onSecondary = Color(0xFF021926),
    secondaryContainer = ElectricBlueContainerDark,
    onSecondaryContainer = ElectricBlue,
    tertiary = IndigoSignal,
    onTertiary = Color(0xFF101032),
    background = ObsidianBg,
    onBackground = ObsidianText,
    surface = ObsidianSurface,
    onSurface = ObsidianText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = ObsidianTextMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF182231),
    error = CrimsonSignal,
    onError = Color.White,
    errorContainer = CrimsonContainerDark,
    onErrorContainer = CrimsonSignal
)

private val LightColorScheme = lightColorScheme(
    primary = NeonGreenLight,
    onPrimary = Color.White,
    primaryContainer = NeonGreenContainerLight,
    onPrimaryContainer = Color(0xFF034424),
    secondary = ElectricBlueLight,
    onSecondary = Color.White,
    secondaryContainer = ElectricBlueContainerLight,
    onSecondaryContainer = Color(0xFF073B59),
    tertiary = IndigoLight,
    onTertiary = Color.White,
    background = PorcelainBg,
    onBackground = InkText,
    surface = PorcelainSurface,
    onSurface = InkText,
    surfaceVariant = PorcelainSurfaceHigh,
    onSurfaceVariant = InkTextMuted,
    surfaceContainerLowest = PorcelainSurface,
    surfaceContainerLow = PorcelainBg,
    surfaceContainer = PorcelainSurfaceHigh,
    surfaceContainerHigh = PorcelainSurfaceHighest,
    outline = PorcelainBorder,
    outlineVariant = Color(0xFFE0E8F2),
    error = CrimsonLight,
    onError = Color.White,
    errorContainer = CrimsonContainerLight,
    onErrorContainer = Color(0xFF881337)
)

private val DarkSemantic = SemanticColors(
    connected = NeonGreen,
    connectedContainer = NeonGreenContainerDark,
    connecting = AmberSignal,
    connectingContainer = AmberContainerDark,
    error = CrimsonSignal,
    errorContainer = CrimsonContainerDark,
    rx = ElectricBlue,
    tx = IndigoSignal,
    borderSubtle = ObsidianBorder,
    cardElevated = ObsidianSurfaceHigh
)

private val LightSemantic = SemanticColors(
    connected = NeonGreenLight,
    connectedContainer = NeonGreenContainerLight,
    connecting = AmberLight,
    connectingContainer = AmberContainerLight,
    error = CrimsonLight,
    errorContainer = CrimsonContainerLight,
    rx = ElectricBlueLight,
    tx = IndigoLight,
    borderSubtle = PorcelainBorder,
    cardElevated = PorcelainSurfaceHigh
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun PingXTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semantic = if (darkTheme) DarkSemantic else LightSemantic

    CompositionLocalProvider(LocalSemanticColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

object AegisTheme {
    val semantic: SemanticColors
        @Composable get() = LocalSemanticColors.current
}
