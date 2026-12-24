package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorMixHighest = androidx.compose.ui.graphics.Color(0xFF1D2C4D)

private val FlowDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = OnElectricBlue,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = ElectricBlueBright,
    secondary = ElectricBlueDeep,
    onSecondary = TextPrimary,
    secondaryContainer = SurfaceHighest,
    onSecondaryContainer = TextPrimary,
    tertiary = StatusConnected,
    onTertiary = OnElectricBlue,
    tertiaryContainer = StatusConnectedContainer,
    onTertiaryContainer = StatusConnected,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SurfaceDark,
    surfaceContainer = SurfaceElevated,
    surfaceContainerHigh = SurfaceHighest,
    surfaceContainerHighest = ColorMixHighest,
    outline = HairlineBorder,
    outlineVariant = HairlineBorderBright,
    error = StatusError,
    onError = TextPrimary,
    errorContainer = StatusErrorContainer,
    onErrorContainer = StatusError
)

val FlowShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun FlowVpnXTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FlowDarkColorScheme,
        typography = FlowTypography,
        shapes = FlowShapes,
        content = content
    )
}
