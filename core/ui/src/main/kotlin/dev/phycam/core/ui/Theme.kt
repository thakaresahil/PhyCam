package dev.phycam.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Amber = Color(0xFFFFB300)
private val DeepAmber = Color(0xFFB26A00)

private val DarkColors = darkColorScheme(primary = Amber, secondary = Amber)
private val LightColors = lightColorScheme(primary = DeepAmber, secondary = DeepAmber)

@Composable
fun PhyCamTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
