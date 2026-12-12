package com.mobilemcphost.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Accent = Color(0xFF68D2FF)
private val Background = Color(0xFF101318)
private val Surface = Color(0xFF181C23)
private val SurfaceVariant = Color(0xFF232A36)
private val OnSurface = Color(0xFFE3E7EE)
private val OnSurfaceVariant = Color(0xFFB9C2D0)

private val DarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF001A26),
    primaryContainer = Color(0xFF133B52),
    onPrimaryContainer = Color(0xFFCDEBFF),
    secondary = Color(0xFF8BD8B0),
    onSecondary = Color(0xFF002014),
    secondaryContainer = Color(0xFF1E4636),
    onSecondaryContainer = Color(0xFFCFF5DF),
    background = Background,
    onBackground = OnSurface,
    surface = Surface,
    onSurface = OnSurface,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = OnSurfaceVariant,
    error = Color(0xFFFF8A7A),
    onError = Color(0xFF3B0902),
    errorContainer = Color(0xFF5C1A10),
    onErrorContainer = Color(0xFFFFDAD2),
    outline = Color(0xFF3A4250),
    outlineVariant = Color(0xFF2A3140),
)

/** Dark-first theme (the app is dark-only for now, matching the product brief). */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content,
    )
}
