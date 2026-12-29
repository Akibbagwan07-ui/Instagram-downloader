package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ReelGrabLightColorScheme = lightColorScheme(
    primary = ObsidianInk,
    onPrimary = PureWhite,
    primaryContainer = SubtleSurface,
    onPrimaryContainer = ObsidianInk,
    secondary = ReelCoral,
    onSecondary = PureWhite,
    secondaryContainer = ReelCoralContainer,
    onSecondaryContainer = OnReelCoralContainer,
    tertiary = SuccessGreen,
    onTertiary = PureWhite,
    tertiaryContainer = SuccessContainer,
    onTertiaryContainer = OnSuccessContainer,
    background = PureWhite,
    onBackground = ObsidianInk,
    surface = PureWhite,
    onSurface = ObsidianInk,
    surfaceVariant = SoftAlabaster,
    onSurfaceVariant = SecondaryInk,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = SoftAlabaster,
    surfaceContainer = SoftAlabaster,
    surfaceContainerHigh = SubtleSurface,
    surfaceContainerHighest = SubtleSurface,
    outline = StrongOutline,
    outlineVariant = HairlineOutline,
    error = ErrorRed,
    onError = PureWhite,
    errorContainer = ErrorContainer,
    onErrorContainer = ErrorRed
)

val ReelGrabShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ReelGrabTheme(content: @Composable () -> Unit) {
    // Intentionally enforce the requested minimal, clean white theme.
    MaterialTheme(
        colorScheme = ReelGrabLightColorScheme,
        typography = ReelGrabTypography,
        shapes = ReelGrabShapes,
        content = content
    )
}
