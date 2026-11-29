package io.github.frigatecompanion.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5CC8FF),
    onPrimary = Color(0xFF00344D),
    primaryContainer = Color(0xFF004C6E),
    onPrimaryContainer = Color(0xFFC7E7FF),
    secondary = Color(0xFFB6C9D8),
    secondaryContainer = Color(0xFF26343F),
    onSecondaryContainer = Color(0xFFD2E5F4),
    background = Color(0xFF0E1215),
    surface = Color(0xFF0E1215),
    surfaceVariant = Color(0xFF1C2329),
    surfaceContainer = Color(0xFF161B20),
    surfaceContainerHigh = Color(0xFF1E252B),
    onSurfaceVariant = Color(0xFFA9B4BD),
    error = Color(0xFFFF8A80),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF00658F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC7E7FF),
    onPrimaryContainer = Color(0xFF001E2E),
    secondary = Color(0xFF4F616E),
    background = Color(0xFFF7F9FC),
    surface = Color(0xFFF7F9FC),
)

@Composable
fun CompanionTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
