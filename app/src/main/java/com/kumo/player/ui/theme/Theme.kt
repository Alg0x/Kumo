package com.kumo.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val KumoAmoledColorScheme = darkColorScheme(
    primary = KumoAccent,
    onPrimary = KumoOnAccent,
    secondary = KumoAccent,
    onSecondary = KumoOnAccent,
    background = AmoledBlack,
    onBackground = KumoTextPrimary,
    surface = KumoSurface,
    onSurface = KumoTextPrimary,
    surfaceVariant = KumoSurfaceElevated,
    onSurfaceVariant = KumoTextSecondary,
    outline = KumoBorder,
    error = KumoError,
    onError = AmoledBlack
)

@Composable
fun KumoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KumoAmoledColorScheme,
        typography = KumoTypography,
        content = content
    )
}
