package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SaarthiDarkColorScheme = darkColorScheme(
    primary = SaarthiPrimary,
    onPrimary = SaarthiOnPrimary,
    primaryContainer = SaarthiPrimaryContainer,
    onPrimaryContainer = SaarthiOnPrimaryContainer,
    secondary = SaarthiSecondary,
    onSecondary = SaarthiOnSecondary,
    secondaryContainer = SaarthiSecondaryContainer,
    onSecondaryContainer = SaarthiOnSecondaryContainer,
    tertiary = SaarthiTertiary,
    onTertiary = SaarthiOnTertiary,
    tertiaryContainer = SaarthiTertiaryContainer,
    onTertiaryContainer = SaarthiOnTertiaryContainer,
    error = SaarthiError,
    onError = SaarthiOnError,
    errorContainer = SaarthiErrorContainer,
    onErrorContainer = SaarthiOnErrorContainer,
    background = SaarthiBackground,
    onBackground = SaarthiOnBackground,
    surface = SaarthiSurface,
    onSurface = SaarthiOnSurface,
    surfaceVariant = SaarthiSurfaceVariant,
    onSurfaceVariant = SaarthiOnSurfaceVariant,
    surfaceDim = SaarthiSurfaceDim,
    surfaceBright = SaarthiSurfaceBright,
    surfaceContainerLowest = SaarthiSurfaceContainerLowest,
    surfaceContainerLow = SaarthiSurfaceContainerLow,
    surfaceContainer = SaarthiSurfaceContainer,
    surfaceContainerHigh = SaarthiSurfaceContainerHigh,
    surfaceContainerHighest = SaarthiSurfaceContainerHighest,
    outline = SaarthiOutline,
    outlineVariant = SaarthiOutlineVariant,
    inverseSurface = SaarthiInverseSurface,
    inverseOnSurface = SaarthiInverseOnSurface,
    inversePrimary = SaarthiInversePrimary,
    scrim = SaarthiScrim
)

val SaarthiShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SaarthiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SaarthiDarkColorScheme,
        typography = SaarthiTypography,
        shapes = SaarthiShapes,
        content = content
    )
}

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) = SaarthiTheme(content = content)
