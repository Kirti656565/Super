package com.jinda.photostudio.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Gold = Color(0xFFE8B44C)
val Ink = Color(0xFF0E0E10)
val Panel = Color(0xFF17171B)
val PanelHi = Color(0xFF222228)

private val scheme = darkColorScheme(
    primary = Gold,
    onPrimary = Ink,
    secondary = Color(0xFF8AB4F8),
    background = Ink,
    onBackground = Color(0xFFEDEDED),
    surface = Panel,
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = PanelHi,
    onSurfaceVariant = Color(0xFFB8B8C0),
    outline = Color(0xFF3A3A42),
)

@Composable
fun JindaTheme(content: @Composable () -> Unit) {
    // The studio is always dark: a neutral dark canvas keeps colour judgement honest.
    MaterialTheme(colorScheme = scheme, content = content)
}
