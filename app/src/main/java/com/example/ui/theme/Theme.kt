package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val CameraObsidianScheme = darkColorScheme(
    primary = ProAmber,
    onPrimary = Color.Black,
    primaryContainer = ProAmberSoft,
    onPrimaryContainer = ProAmber,
    secondary = GlassInk,
    onSecondary = Color.Black,
    secondaryContainer = ChromeElevated,
    onSecondaryContainer = GlassInk,
    tertiary = InfoCyan,
    onTertiary = Color.Black,
    background = ObsidianBlack,
    onBackground = GlassInk,
    surface = ChromeBg,
    onSurface = GlassInk,
    surfaceVariant = ChromeElevated,
    onSurfaceVariant = GlassInkDim,
    outline = BorderStrong,
    outlineVariant = BorderSubtle,
    error = RecordingRed,
    onError = Color.White
)

@Composable
fun CameraProTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CameraObsidianScheme,
        typography = CameraTypography,
        content = content
    )
}
