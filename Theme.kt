package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ReplayDarkColorScheme = darkColorScheme(
    primary = HoloCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = DeepCobalt,
    onPrimaryContainer = IceCyan,
    secondary = ElectricBlue,
    onSecondary = TextPrimary,
    secondaryContainer = HudElevatedSurface,
    onSecondaryContainer = TextPrimary,
    tertiary = StateEmerald,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = DeepSpaceSurface,
    onSurface = TextPrimary,
    surfaceVariant = HudPanelSurface,
    onSurfaceVariant = TextSecondary,
    outline = HudBorder,
    outlineVariant = HudGlowBorder,
    error = StateCrimson,
    onError = TextPrimary
)

val ReplayShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun ReplayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ReplayDarkColorScheme,
        typography = ReplayTypography,
        shapes = ReplayShapes,
        content = content
    )
}
