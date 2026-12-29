package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val BlockPulseDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldOnContainer,
    secondary = DiamondCyan,
    onSecondary = DiamondOnSecondary,
    secondaryContainer = DiamondContainer,
    onSecondaryContainer = DiamondOnContainer,
    tertiary = AmberTorch,
    onTertiary = AmberOnTertiary,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberOnContainer,
    error = RedstoneError,
    onError = RedstoneOnError,
    errorContainer = RedstoneContainer,
    onErrorContainer = RedstoneOnContainer,
    background = ObsidianBackground,
    onBackground = TextPrimaryDark,
    surface = BasaltSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = BasaltSurfaceContainer,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = BasaltSurface,
    surfaceContainer = BasaltSurfaceContainer,
    surfaceContainerHigh = BasaltSurfaceElevated,
    outline = BasaltOutline,
    outlineVariant = BasaltOutlineVariant,
)

private val BlockPulseLightColorScheme = lightColorScheme(
    primary = ForestEmerald,
    onPrimary = WhiteSurface,
    primaryContainer = ForestEmeraldContainer,
    onPrimaryContainer = ForestOnContainer,
    secondary = CobaltSecondary,
    onSecondary = WhiteSurface,
    secondaryContainer = CobaltContainer,
    onSecondaryContainer = CobaltOnContainer,
    tertiary = OchreTertiary,
    onTertiary = WhiteSurface,
    tertiaryContainer = OchreContainer,
    onTertiaryContainer = OchreOnContainer,
    error = CrimsonError,
    onError = WhiteSurface,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonOnContainer,
    background = MistBackground,
    onBackground = TextPrimaryLight,
    surface = WhiteSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = SageSurfaceContainer,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = WhiteSurface,
    surfaceContainerLow = MistBackground,
    surfaceContainer = SageSurfaceContainer,
    outline = SageOutline,
)

val BlockPulseShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun BlockPulseTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) BlockPulseDarkColorScheme else BlockPulseLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = BlockPulseShapes,
        content = content,
    )
}
