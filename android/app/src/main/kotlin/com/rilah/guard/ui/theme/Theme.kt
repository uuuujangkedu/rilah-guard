package com.rilah.guard.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val RilahGuardColorScheme = darkColorScheme(
    primary = AccentCobalt,
    onPrimary = TextPrimary,
    primaryContainer = AccentCobaltMuted,
    onPrimaryContainer = TextPrimary,
    secondary = TextSecondary,
    onSecondary = InkBackground,
    background = InkBackground,
    onBackground = TextPrimary,
    surface = InkCard,
    onSurface = TextPrimary,
    surfaceVariant = InkRaised,
    onSurfaceVariant = TextSecondary,
    outline = InkHairline,
    outlineVariant = InkHairline,
    error = StatusCrit,
    onError = TextPrimary
)

@Composable
fun RilahGuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RilahGuardColorScheme,
        typography = RilahTypography,
        content = content
    )
}
