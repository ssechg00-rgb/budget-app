package com.kosh.budget.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.kosh.budget.data.AppSettings
import com.kosh.budget.domain.Money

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
    val danger: Color,
    val accent: Color,
    val onAccent: Color,
    /** Top app bar colour and the slightly darker strip behind the status bar. */
    val header: Color,
    val headerStatus: Color,
    /** The round + button in the middle of the bottom bar. */
    val fab: Color
)

object Accents {
    val keys = listOf("purple", "periwinkle", "teal", "saffron", "rose", "green")

    fun name(key: String): String = when (key) {
        "purple" -> "Purple"
        "teal" -> "Teal"
        "saffron" -> "Saffron"
        "rose" -> "Rose"
        "green" -> "Green"
        else -> "Periwinkle"
    }

    fun dark(key: String): Color = when (key) {
        "purple" -> Color(0xFFA98FE8)
        "teal" -> Color(0xFF4FD1C5)
        "saffron" -> Color(0xFFF5B547)
        "rose" -> Color(0xFFF48FB1)
        "green" -> Color(0xFF7BD88F)
        "periwinkle" -> Color(0xFF8EA2FF)
        else -> Color(0xFFA98FE8)
    }

    fun light(key: String): Color = when (key) {
        "purple" -> Color(0xFF7456CF)
        "teal" -> Color(0xFF0F766E)
        "saffron" -> Color(0xFFA15C00)
        "rose" -> Color(0xFFBE185D)
        "green" -> Color(0xFF2F7D3B)
        "periwinkle" -> Color(0xFF4A5BD9)
        else -> Color(0xFF7456CF)
    }
}

private val fabColor = Color(0xFFFFB83D)

private fun onAccentFor(c: Color): Color = if (c.luminance() > 0.45f) Color(0xFF14152A) else Color(0xFFFFFFFF)

fun paletteFor(mode: String, accentKey: String): Palette {
    val dark = mode != "light"
    val accent = if (dark) Accents.dark(accentKey) else Accents.light(accentKey)
    val header = accent
    val status = lerp(accent, Color.Black, 0.14f)
    return when (mode) {
        "light" -> Palette(
            isDark = false,
            bg = Color(0xFFF1F0F8),
            surface = Color(0xFFFFFFFF),
            surface2 = Color(0xFFE9E7F5),
            line = Color(0xFFE0DDF0),
            text = Color(0xFF1B1A2E),
            muted = Color(0xFF55546E),
            faint = Color(0xFF6E6D88),
            income = Color(0xFF2E8B3E),
            spend = Color(0xFFD35400),
            invest = Color(0xFF4A5BD9),
            saved = Color(0xFF2E8B3E),
            warn = Color(0xFF9A7B00),
            danger = Color(0xFFC62300),
            accent = accent,
            onAccent = onAccentFor(accent),
            header = header,
            headerStatus = status,
            fab = fabColor
        )
        "black" -> Palette(
            isDark = true,
            bg = Color(0xFF000000),
            surface = Color(0xFF15162B),
            surface2 = Color(0xFF23254A),
            line = Color(0xFF2A2C52),
            text = Color(0xFFF4F5FB),
            muted = Color(0xFFB9BBD3),
            faint = Color(0xFF9496B3),
            income = Color(0xFF66D45E),
            spend = Color(0xFFFF7A1A),
            invest = Color(0xFF8EA2FF),
            saved = Color(0xFF66D45E),
            warn = Color(0xFFFFEE77),
            danger = Color(0xFFDD2600),
            accent = accent,
            onAccent = onAccentFor(accent),
            header = header,
            headerStatus = status,
            fab = fabColor
        )
        else -> Palette(
            isDark = true,
            bg = Color(0xFF1A1A2E),
            surface = Color(0xFF2E3055),
            surface2 = Color(0xFF3B3E68),
            line = Color(0xFF3C3F68),
            text = Color(0xFFF4F5FB),
            muted = Color(0xFFB9BBD3),
            faint = Color(0xFF9496B3),
            income = Color(0xFF66D45E),
            spend = Color(0xFFFF7A1A),
            invest = Color(0xFF8EA2FF),
            saved = Color(0xFF66D45E),
            warn = Color(0xFFFFEE77),
            danger = Color(0xFFDD2600),
            accent = accent,
            onAccent = onAccentFor(accent),
            header = header,
            headerStatus = status,
            fab = fabColor
        )
    }
}

val LocalPalette = staticCompositionLocalOf { paletteFor("dark", "purple") }

/** Changes whenever the number format or decimals setting changes, so every screen redraws its amounts. */
val LocalMoneyFormat = staticCompositionLocalOf { 0 }

@Composable
fun KoshTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    Money.alwaysDecimals = settings.showDecimals
    Money.indian = settings.numberFormat == "indian"
    val moneyCode = (if (Money.indian) 1 else 0) + (if (settings.showDecimals) 2 else 0)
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
    CompositionLocalProvider(LocalPalette provides p, LocalMoneyFormat provides moneyCode) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
