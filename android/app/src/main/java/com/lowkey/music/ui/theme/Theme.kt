package com.lowkey.music.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val LowkeyBg = Color(0xFF0E1117)
val LowkeySurface = Color(0xFF161B24)
val LowkeyCard = Color(0xFF1D2430)
val LowkeyLime = Color(0xFFC9F270)
val LowkeyIce = Color(0xFF8FB3FF)
val LowkeyText = Color(0xFFF3F6FB)
val LowkeyMuted = Color(0xFF9BA7B8)

private val LowkeyColorScheme = darkColorScheme(
    primary = LowkeyLime,
    onPrimary = Color(0xFF10130B),
    secondary = LowkeyIce,
    onSecondary = Color(0xFF0B111E),
    background = LowkeyBg,
    onBackground = LowkeyText,
    surface = LowkeySurface,
    onSurface = LowkeyText,
    surfaceVariant = LowkeyCard,
    onSurfaceVariant = LowkeyMuted
)

@Composable
fun LowkeyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LowkeyColorScheme,
        content = content
    )
}
