package com.bankscope.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.luminance

private val AppleLightColors = lightColorScheme(
    primary = AppleColors.AccessibleBlue,
    onPrimary = AppleColors.LightSurface,
    primaryContainer = AppleColors.AccessibleBlue.copy(alpha = 0.14f),
    onPrimaryContainer = AppleColors.AccessibleBlue,
    secondary = AppleColors.SystemIndigo,
    tertiary = AppleColors.SystemTeal,
    error = AppleColors.AccessibleRed,
    onError = AppleColors.LightSurface,
    background = AppleColors.LightBackground,
    onBackground = AppleColors.LightOnBackground,
    surface = AppleColors.LightSurface,
    // Without these, Material falls back to its own lilac for tabs, sheets and dialogs.
    secondaryContainer = AppleColors.AccessibleBlue.copy(alpha = 0.14f),
    onSecondaryContainer = AppleColors.LightOnBackground,
    surfaceContainerLowest = AppleColors.LightSurface,
    surfaceContainerLow = AppleColors.LightSurface,
    surfaceContainer = AppleColors.LightSurface,
    surfaceContainerHigh = AppleColors.LightSurface,
    surfaceContainerHighest = AppleColors.LightSurfaceVariant,
    onSurface = AppleColors.LightOnBackground,
    surfaceVariant = AppleColors.LightSurfaceVariant,
    onSurfaceVariant = AppleColors.LightOnSurfaceVariant,
    outline = AppleColors.LightSeparator,
    outlineVariant = AppleColors.LightSeparator
)

private val AppleDarkColors = darkColorScheme(
    primary = AppleColors.SystemBlue,
    onPrimary = AppleColors.DarkBackground,
    primaryContainer = AppleColors.SystemBlue.copy(alpha = 0.22f),
    onPrimaryContainer = AppleColors.SystemBlue,
    secondary = AppleColors.SystemIndigo,
    tertiary = AppleColors.SystemTeal,
    error = AppleColors.SystemRed,
    onError = AppleColors.DarkBackground,
    background = AppleColors.DarkBackground,
    onBackground = AppleColors.DarkOnBackground,
    surface = AppleColors.DarkSurface,
    // Without these, Material falls back to its own lilac for tabs, sheets and dialogs.
    secondaryContainer = AppleColors.SystemBlue.copy(alpha = 0.28f),
    onSecondaryContainer = AppleColors.DarkOnBackground,
    surfaceContainerLowest = AppleColors.DarkSurface,
    surfaceContainerLow = AppleColors.DarkSurface,
    surfaceContainer = AppleColors.DarkSurface,
    surfaceContainerHigh = AppleColors.DarkSurface,
    surfaceContainerHighest = AppleColors.DarkSurfaceVariant,
    onSurface = AppleColors.DarkOnBackground,
    surfaceVariant = AppleColors.DarkSurfaceVariant,
    onSurfaceVariant = AppleColors.DarkOnSurfaceVariant,
    outline = AppleColors.DarkSeparator,
    outlineVariant = AppleColors.DarkSeparator
)

/** Positive/negative semantic colors that don't map cleanly onto the Material scheme. */
object AppleSemantics {
    val Positive @Composable get() = if (isLight()) AppleColors.AccessibleGreen else AppleColors.SystemGreen
    val Negative @Composable get() = if (isLight()) AppleColors.AccessibleRed else AppleColors.SystemRed
    val Warning @Composable get() = if (isLight()) AppleColors.AccessibleOrange else AppleColors.SystemOrange

    @Composable private fun isLight() = MaterialTheme.colorScheme.background.luminance() > 0.5f
}

@Composable
fun BankBalanceTheme(
    useDarkTheme: Boolean,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (useDarkTheme) AppleDarkColors else AppleLightColors,
        typography = AppleTypography,
        shapes = AppleShapes,
        content = content
    )
}
