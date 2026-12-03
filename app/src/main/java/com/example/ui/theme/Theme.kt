package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TexteractDarkScheme = darkColorScheme(
    primary = VioletPrimary,
    onPrimary = TextPrimary,
    primaryContainer = VioletContainer,
    onPrimaryContainer = VioletOnContainer,
    secondary = VioletBright,
    onSecondary = TexteractBg,
    secondaryContainer = TexteractSurfaceHighest,
    onSecondaryContainer = TextPrimary,
    tertiary = StatusSuccess,
    onTertiary = TexteractBg,
    background = TexteractBg,
    onBackground = TextPrimary,
    surface = TexteractSurface,
    onSurface = TextPrimary,
    surfaceVariant = TexteractSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = TexteractBg,
    surfaceContainerLow = TexteractSurface,
    surfaceContainer = TexteractSurfaceElevated,
    surfaceContainerHigh = TexteractSurfaceHighest,
    outline = TexteractBorder,
    outlineVariant = TexteractBorder,
    error = StatusError,
    onError = TextPrimary,
    errorContainer = StatusErrorBg,
    onErrorContainer = TextPrimary
)

val TexteractShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TexteractTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TexteractDarkScheme,
        typography = TexteractTypography,
        shapes = TexteractShapes,
        content = content
    )
}
