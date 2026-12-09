package com.poseidon.browser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.poseidon.browser.data.ThemeMode

val OceanBlue = Color(0xFF0A6EA8)
val NightBlue = Color(0xFF0A1931)
val Turquoise = Color(0xFF1FC8C2)
val DeepTeal = Color(0xFF0E8C88)
val Foam = Color(0xFFF2F8FC)

private val LightColors = lightColorScheme(
    primary = OceanBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDE7F7),
    onPrimaryContainer = Color(0xFF00324F),
    secondary = DeepTeal,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC4F1EE),
    onSecondaryContainer = Color(0xFF00302E),
    tertiary = Turquoise,
    background = Foam,
    onBackground = NightBlue,
    surface = Color.White,
    onSurface = NightBlue,
    surfaceVariant = Color(0xFFE1ECF4),
    onSurfaceVariant = Color(0xFF3E5468),
    surfaceContainer = Color(0xFFEAF3F9),
    surfaceContainerHigh = Color(0xFFE2EEF6),
    outline = Color(0xFF7D93A6)
)

private val DarkColors = darkColorScheme(
    primary = Turquoise,
    onPrimary = Color(0xFF00302E),
    primaryContainer = Color(0xFF0B4A6E),
    onPrimaryContainer = Color(0xFFCDE7F7),
    secondary = Color(0xFF6FC6F2),
    onSecondary = Color(0xFF00324F),
    secondaryContainer = Color(0xFF12405C),
    onSecondaryContainer = Color(0xFFCDE7F7),
    tertiary = Color(0xFF6FC6F2),
    background = Color(0xFF061224),
    onBackground = Color(0xFFDCEAF5),
    surface = Color(0xFF0A1931),
    onSurface = Color(0xFFDCEAF5),
    surfaceVariant = Color(0xFF16304D),
    onSurfaceVariant = Color(0xFFA9C0D3),
    surfaceContainer = Color(0xFF0E2140),
    surfaceContainerHigh = Color(0xFF132A4C),
    outline = Color(0xFF5F7C96)
)

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun PoseidonTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isDark(mode)) DarkColors else LightColors, content = content)
}
