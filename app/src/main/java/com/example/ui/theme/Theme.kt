package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ZRustDarkColorScheme = darkColorScheme(
    primary = ZArchiverGreen,
    onPrimary = AmoledBlack,
    primaryContainer = ZArchiverGreenDark,
    onPrimaryContainer = TextPrimary,
    secondary = AmberFolder,
    onSecondary = AmoledBlack,
    background = AmoledBlack,
    onBackground = TextPrimary,
    surface = CharcoalTopBar,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = SurfaceSheet,
    outlineVariant = HairlineDivider,
    error = DangerRed,
    onError = AmoledBlack
)

@Composable
fun ZRustTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ZRustDarkColorScheme,
        typography = ZRustTypography,
        content = content
    )
}
