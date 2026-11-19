package dev.phycam.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Amber = Color(0xFFFFB300)

/** A camera is always dark so the photo stands out; amber is the one accent. */
private val Colors = darkColorScheme(
    primary = Amber,
    onPrimary = Color.Black,
    secondary = Amber,
    onSecondary = Color.Black,
    secondaryContainer = Amber,
    onSecondaryContainer = Color.Black,
    background = Color(0xFF0A0A0A),
    surface = Color(0xFF141414),
    surfaceContainerLow = Color(0xFF141414),
    outline = Color(0xFF555555),
)

@Composable
fun PhyCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
