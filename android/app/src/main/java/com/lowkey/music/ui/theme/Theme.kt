package com.lowkey.music.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

@Immutable
data class LowkeyThemeOption(
    val id: String,
    val label: String,
    val modeLabel: String,
    val swatches: List<Color>
)

val lowkeyThemeOptions = listOf(
    LowkeyThemeOption(
        id = "dark",
        label = "Forest Lime",
        modeLabel = "Dark",
        swatches = listOf(Color(0xFF0C1210), Color(0xFF141D19), Color(0xFFC9EF77))
    ),
    LowkeyThemeOption(
        id = "midnight",
        label = "Midnight Indigo",
        modeLabel = "Dark",
        swatches = listOf(Color(0xFF0B101B), Color(0xFF131B2C), Color(0xFF7DD3FC))
    ),
    LowkeyThemeOption(
        id = "ember",
        label = "Warm Ember",
        modeLabel = "Dark",
        swatches = listOf(Color(0xFF140F11), Color(0xFF1F171A), Color(0xFFF4A27E))
    ),
    LowkeyThemeOption(
        id = "light",
        label = "Sage Ivory",
        modeLabel = "Light",
        swatches = listOf(Color(0xFFF3F5EF), Color(0xFFFFFFFF), Color(0xFF5B7D25))
    ),
    LowkeyThemeOption(
        id = "sand",
        label = "Warm Sand",
        modeLabel = "Light",
        swatches = listOf(Color(0xFFF7F2EA), Color(0xFFFFFDF9), Color(0xFFB85D38))
    ),
    LowkeyThemeOption(
        id = "mist",
        label = "Nordic Mist",
        modeLabel = "Light",
        swatches = listOf(Color(0xFFEEF3F8), Color(0xFFFFFFFF), Color(0xFF2B6CB0))
    )
)

@Immutable
private data class LowkeyPalette(
    val background: Color,
    val surface: Color,
    val card: Color,
    val accent: Color,
    val secondary: Color,
    val text: Color,
    val muted: Color,
    val onAccent: Color,
    val line: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val glowTop: Color,
    val playMainBg: Color,
    val playMainInk: Color,
    val isLight: Boolean
)

private val LocalLowkeyPalette = compositionLocalOf {
    LowkeyPalette(
        background = Color(0xFF0C1210),
        surface = Color(0xFF141D19),
        card = Color(0xFF1B2620),
        accent = Color(0xFFC9EF77),
        secondary = Color(0xFFA0CCC0),
        text = Color(0xFFF4F5EF),
        muted = Color(0xFFA0AAA2),
        onAccent = Color(0xFF1A2113),
        line = Color(0x1CE0EDE1),
        heroStart = Color(0xFF26352C),
        heroEnd = Color(0xFF202C24),
        glowTop = Color(0x28688B56),
        playMainBg = Color(0xFFF2F1E9),
        playMainInk = Color(0xFF191A17),
        isLight = false
    )
}

val LowkeyBg: Color
    @Composable get() = LocalLowkeyPalette.current.background
val LowkeySurface: Color
    @Composable get() = LocalLowkeyPalette.current.surface
val LowkeyCard: Color
    @Composable get() = LocalLowkeyPalette.current.card
val LowkeyLime: Color
    @Composable get() = LocalLowkeyPalette.current.accent
val LowkeyIce: Color
    @Composable get() = LocalLowkeyPalette.current.secondary
val LowkeyText: Color
    @Composable get() = LocalLowkeyPalette.current.text
val LowkeyMuted: Color
    @Composable get() = LocalLowkeyPalette.current.muted
val LowkeyOnAccent: Color
    @Composable get() = LocalLowkeyPalette.current.onAccent
val LowkeyLine: Color
    @Composable get() = LocalLowkeyPalette.current.line
val LowkeyHeroStart: Color
    @Composable get() = LocalLowkeyPalette.current.heroStart
val LowkeyHeroEnd: Color
    @Composable get() = LocalLowkeyPalette.current.heroEnd
val LowkeyGlowTop: Color
    @Composable get() = LocalLowkeyPalette.current.glowTop
val LowkeyPlayBg: Color
    @Composable get() = LocalLowkeyPalette.current.playMainBg
val LowkeyPlayInk: Color
    @Composable get() = LocalLowkeyPalette.current.playMainInk
val LowkeyIsLight: Boolean
    @Composable get() = LocalLowkeyPalette.current.isLight

private val lowkeyPalettes = mapOf(
    "dark" to LowkeyPalette(
        background = Color(0xFF0C1210),
        surface = Color(0xFF141D19),
        card = Color(0xFF1B2620),
        accent = Color(0xFFC9EF77),
        secondary = Color(0xFF9ACBB8),
        text = Color(0xFFF4F5EF),
        muted = Color(0xFFA0AAA2),
        onAccent = Color(0xFF1A2113),
        line = Color(0x1CE0EDE1),
        heroStart = Color(0xFF26352C),
        heroEnd = Color(0xFF202721),
        glowTop = Color(0x28688B56),
        playMainBg = Color(0xFFF2F1E9),
        playMainInk = Color(0xFF191A17),
        isLight = false
    ),
    "midnight" to LowkeyPalette(
        background = Color(0xFF0B101B),
        surface = Color(0xFF131B2C),
        card = Color(0xFF1B263A),
        accent = Color(0xFF7DD3FC),
        secondary = Color(0xFFA5B4FC),
        text = Color(0xFFF1F5F9),
        muted = Color(0xFF9AA9C1),
        onAccent = Color(0xFF07111A),
        line = Color(0x1EDCE8FF),
        heroStart = Color(0xFF1B2942),
        heroEnd = Color(0xFF182035),
        glowTop = Color(0x2E388BFD),
        playMainBg = Color(0xFFF1F5F9),
        playMainInk = Color(0xFF0B101B),
        isLight = false
    ),
    "ember" to LowkeyPalette(
        background = Color(0xFF140F11),
        surface = Color(0xFF1F171A),
        card = Color(0xFF2A2024),
        accent = Color(0xFFF4A27E),
        secondary = Color(0xFFF2C078),
        text = Color(0xFFF8F1EE),
        muted = Color(0xFFB7A5A1),
        onAccent = Color(0xFF24110A),
        line = Color(0x1CFFECE4),
        heroStart = Color(0xFF332123),
        heroEnd = Color(0xFF241B1E),
        glowTop = Color(0x2BD66C4E),
        playMainBg = Color(0xFFF8F1EE),
        playMainInk = Color(0xFF1D1316),
        isLight = false
    ),
    "light" to LowkeyPalette(
        background = Color(0xFFF3F5EF),
        surface = Color(0xFFFFFFFF),
        card = Color(0xFFE7EBE1),
        accent = Color(0xFF5B7D25),
        secondary = Color(0xFF52708A),
        text = Color(0xFF172018),
        muted = Color(0xFF667064),
        onAccent = Color(0xFFFFFFFF),
        line = Color(0x1A172018),
        heroStart = Color(0xFFE7EFE0),
        heroEnd = Color(0xFFDCE7D2),
        glowTop = Color(0x2EAAC482),
        playMainBg = Color(0xFF172018),
        playMainInk = Color(0xFFF3F5EF),
        isLight = true
    ),
    "sand" to LowkeyPalette(
        background = Color(0xFFF7F2EA),
        surface = Color(0xFFFFFDF9),
        card = Color(0xFFECE4D8),
        accent = Color(0xFFB85D38),
        secondary = Color(0xFF85634D),
        text = Color(0xFF2C211B),
        muted = Color(0xFF796A5F),
        onAccent = Color(0xFFFFFFFF),
        line = Color(0x1A2C211B),
        heroStart = Color(0xFFF1E4D3),
        heroEnd = Color(0xFFE8D8C2),
        glowTop = Color(0x2ED69E6C),
        playMainBg = Color(0xFF2C211B),
        playMainInk = Color(0xFFFFFDF9),
        isLight = true
    ),
    "mist" to LowkeyPalette(
        background = Color(0xFFEEF3F8),
        surface = Color(0xFFFFFFFF),
        card = Color(0xFFE1EAF3),
        accent = Color(0xFF2B6CB0),
        secondary = Color(0xFF4F7894),
        text = Color(0xFF152333),
        muted = Color(0xFF60758A),
        onAccent = Color(0xFFFFFFFF),
        line = Color(0x1A152333),
        heroStart = Color(0xFFDFEAFA),
        heroEnd = Color(0xFFD4E2F4),
        glowTop = Color(0x2E7CA8E0),
        playMainBg = Color(0xFF152333),
        playMainInk = Color(0xFFFFFFFF),
        isLight = true
    )
)

private val LowkeyTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.6).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.2).sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.1.sp
    )
)

@Composable
fun LowkeyTheme(themeId: String = "dark", content: @Composable () -> Unit) {
    val palette = lowkeyPalettes[themeId] ?: lowkeyPalettes.getValue("dark")
    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            secondary = palette.secondary,
            onSecondary = Color.White,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.card,
            onSurfaceVariant = palette.muted,
            outline = palette.line
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            secondary = palette.secondary,
            onSecondary = Color(0xFF0B111E),
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.card,
            onSurfaceVariant = palette.muted,
            outline = palette.line
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = palette.isLight
                isAppearanceLightNavigationBars = palette.isLight
            }
        }
    }

    CompositionLocalProvider(LocalLowkeyPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LowkeyTypography,
            content = content
        )
    }
}
