package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val IranianDiagDarkColorScheme = darkColorScheme(
    primary = DiagCyan,
    onPrimary = OnDiagCyan,
    primaryContainer = DiagCyanContainer,
    onPrimaryContainer = DiagCyan,
    secondary = MotoAmber,
    onSecondary = OnMotoAmber,
    secondaryContainer = MotoAmberContainer,
    onSecondaryContainer = MotoAmber,
    tertiary = SkyTelemetry,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateSurfaceVariant,
    surfaceContainerHigh = ElevatedCard,
    surfaceContainerHighest = HighestSurface,
    outline = HairlineBorder,
    outlineVariant = SubtleGrid,
    error = FaultRed,
    onError = ObsidianBg,
    errorContainer = FaultRedContainer,
    onErrorContainer = OnFaultRed,
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun IranianDiagTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = IranianDiagDarkColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
