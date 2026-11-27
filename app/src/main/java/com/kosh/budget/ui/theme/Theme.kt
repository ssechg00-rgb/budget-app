package com.kosh.budget.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.kosh.budget.data.AppSettings

/** App colours for the current theme. Read with LocalPalette.current. */
data class Palette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val income: Color,
    val spend: Color,
    val invest: Color,
    val saved: Color,
    val warn: Color,
    val accent: Color,
    val onAccent: Color
)

object Accents {
    val keys = listOf("periwinkle", "teal", "saffron", "rose", "green")

    fun name(key: String): String = when (key) {
        "teal" -> "Teal"
        "saffron" -> "Saffron"
        "rose" -> "Rose"
        "green" -> "Green"
        else -> "Periwinkle"
    }

    fun dark(key: String): Color = when (key) {
        "teal" -> Color(0xFF4FD1C5)
        "saffron" -> Color(0xFFF5B547)
        "rose" -> Color(0xFFF48FB1)
        "green" -> Color(0xFF7BD88F)
        else -> Color(0xFF8EA2FF)
    }

    fun light(key: String): Color = when (key) {
        "teal" -> Color(0xFF0F766E)
        "saffron" -> Color(0xFFA15C00)
        "rose" -> Color(0xFFBE185D)
        "green" -> Color(0xFF2F7D3B)
        else -> Color(0xFF4A5BD9)
    }
}

fun paletteFor(mode: String, accentKey: String): Palette = when (mode) {
    "light" -> Palette(
        isDark = false,
        bg = Color(0xFFEEF0F7),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFE6E9F3),
        line = Color(0xFFE1E4EE),
        text = Color(0xFF161A2E),
        muted = Color(0xFF4E546C),
        faint = Color(0xFF646A88),
        income = Color(0xFF0B7A5A),
        spend = Color(0xFFB3380A),
        invest = Color(0xFF4A5BD9),
        saved = Color(0xFF1FA37C),
        warn = Color(0xFFA15C00),
        accent = Accents.light(accentKey),
        onAccent = Color(0xFFFFFFFF)
    )
    "black" -> Palette(
        isDark = true,
        bg = Color(0xFF000000),
        surface = Color(0xFF111216),
        surface2 = Color(0xFF1B1D24),
        line = Color(0xFF25272F),
        text = Color(0xFFF1F2F6),
        muted = Color(0xFFA6A9B5),
        faint = Color(0xFF8A8E9C),
        income = Color(0xFF5DD6B0),
        spend = Color(0xFFFF8A65),
        invest = Color(0xFF8EA2FF),
        saved = Color(0xFF5DD6B0),
        warn = Color(0xFFF5B547),
        accent = Accents.dark(accentKey),
        onAccent = Color(0xFF0E1220)
    )
    else -> Palette(
        isDark = true,
        bg = Color(0xFF0E1220),
        surface = Color(0xFF171B2E),
        surface2 = Color(0xFF232845),
        line = Color(0xFF262B45),
        text = Color(0xFFECEEF7),
        muted = Color(0xFFA3A9C2),
        faint = Color(0xFF8389A6),
        income = Color(0xFF5DD6B0),
        spend = Color(0xFFFF8A65),
        invest = Color(0xFF8EA2FF),
        saved = Color(0xFF5DD6B0),
        warn = Color(0xFFF5B547),
        accent = Accents.dark(accentKey),
        onAccent = Color(0xFF0E1220)
    )
}

val LocalPalette = staticCompositionLocalOf { paletteFor("dark", "periwinkle") }

@Composable
fun KoshTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val mode = when (settings.theme) {
        "light", "dark", "black" -> settings.theme
        else -> if (systemDark) "dark" else "light"
    }
    val p = paletteFor(mode, settings.accent)
    val scheme = if (p.isDark) {
        darkColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            secondary = p.accent,
            onSecondary = p.onAccent,
            background = p.bg,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.surface2,
            onSurfaceVariant = p.muted,
            surfaceTint = p.surface,
            outline = p.faint,
            outlineVariant = p.line,
            error = p.spend,
            surfaceContainerLowest = p.bg,
            surfaceContainerLow = p.surface,
            surfaceContainer = p.surface,
            surfaceContainerHigh = p.surface2,
            surfaceContainerHighest = p.surface2
        )
    } else {
        lightColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            secondary = p.accent,
            onSecondary = p.onAccent,
            background = p.bg,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.surface2,
            onSurfaceVariant = p.muted,
            surfaceTint = p.surface,
            outline = p.faint,
            outlineVariant = p.line,
            error = p.spend,
            surfaceContainerLowest = p.surface,
            surfaceContainerLow = p.surface,
            surfaceContainer = p.surface,
            surfaceContainerHigh = p.surface,
            surfaceContainerHighest = p.surface2
        )
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
