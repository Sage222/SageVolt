package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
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
import com.example.data.local.ThemeMode

@Immutable
data class TelemetryAccentColors(
    val cyan: Color,
    val emerald: Color,
    val amber: Color,
    val coral: Color,
    val violet: Color,
    val cardBorder: Color
)

val LocalTelemetryAccents = staticCompositionLocalOf {
    TelemetryAccentColors(
        cyan = ElectricCyan,
        emerald = VoltEmerald,
        amber = SignalAmber,
        coral = AlertCoral,
        violet = KernelViolet,
        cardBorder = ObsidianOutline
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = ElectricCyanDim,
    onPrimaryContainer = Color(0xFF9CF4FF),
    secondary = VoltEmerald,
    onSecondary = ObsidianVoid,
    secondaryContainer = VoltEmeraldDim,
    onSecondaryContainer = Color(0xFF9BFFBD),
    tertiary = SignalAmber,
    onTertiary = ObsidianVoid,
    tertiaryContainer = SignalAmberDim,
    onTertiaryContainer = Color(0xFFFFDF8E),
    error = AlertCoral,
    onError = ObsidianVoid,
    errorContainer = AlertCoralDim,
    onErrorContainer = Color(0xFFFFDAD6),
    background = ObsidianVoid,
    onBackground = IceTextPrimary,
    surface = ObsidianSurface,
    onSurface = IceTextPrimary,
    surfaceVariant = ObsidianSurfaceContainer,
    onSurfaceVariant = IceTextSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceContainer,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF1E2936)
)

private val LightColorScheme = lightColorScheme(
    primary = DeepCyan,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC5F3FC),
    onPrimaryContainer = Color(0xFF002A33),
    secondary = DeepEmerald,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC2F5D8),
    onSecondaryContainer = Color(0xFF002B15),
    tertiary = DeepAmber,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE5A8),
    onTertiaryContainer = Color(0xFF331F00),
    error = Color(0xFFC62828),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = PaperCanvas,
    onBackground = InkPrimary,
    surface = PaperSurface,
    onSurface = InkPrimary,
    surfaceVariant = PaperSurfaceContainer,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = PaperCanvas,
    surfaceContainer = PaperSurfaceContainer,
    surfaceContainerHigh = PaperSurfaceHigh,
    outline = PaperOutline,
    outlineVariant = Color(0xFFD5DFEA)
)

private val VoltPulseShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VoltPulseTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val accents = if (isDark) {
        TelemetryAccentColors(
            cyan = ElectricCyan,
            emerald = VoltEmerald,
            amber = SignalAmber,
            coral = AlertCoral,
            violet = KernelViolet,
            cardBorder = ObsidianOutline
        )
    } else {
        TelemetryAccentColors(
            cyan = DeepCyan,
            emerald = DeepEmerald,
            amber = DeepAmber,
            coral = Color(0xFFD32F2F),
            violet = Color(0xFF673AB7),
            cardBorder = PaperOutline
        )
    }

    CompositionLocalProvider(LocalTelemetryAccents provides accents) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = VoltPulseShapes,
            content = content
        )
    }
}
