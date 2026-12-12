package com.streamdock.pro.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Estilos de interfaz disponibles para la app Android, armonizados con el servidor PC:
 * - [MAC_STUDIO]: Opción 1 — Espejo fiel de Stream Dock Pro Desktop Studio (MacDark / MacLight).
 * - [GRAPHITE_ZEN]: Opción 5 — Minimal Graphite Zen (barra única superior, ~90% de pantalla para el deck).
 */
enum class AppUiStyle(val code: String) {
    MAC_STUDIO("mac_studio"),
    GRAPHITE_ZEN("graphite_zen"),
    ;

    companion object {
        fun fromCode(code: String?): AppUiStyle {
            return entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) }
                ?: MAC_STUDIO
        }
    }
}

/**
 * Modo de color: Oscuro, Claro o Automático según el sistema Android.
 */
enum class AppThemeMode(val code: String) {
    DARK("dark"),
    LIGHT("light"),
    SYSTEM("system"),
    ;

    companion object {
        fun fromCode(code: String?): AppThemeMode {
            return entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) }
                ?: DARK
        }

        fun resolveIsDark(mode: AppThemeMode, systemIsDark: Boolean): Boolean = when (mode) {
            DARK -> true
            LIGHT -> false
            SYSTEM -> systemIsDark
        }
    }
}

@Immutable
data class StreamDockColors(
    val isDark: Boolean,
    val windowBg: Color,
    val titleBarBg: Color,
    val sidebarBg: Color,
    val deckWellBg: Color,
    val cardBg: Color,
    val cardElevatedBg: Color,
    val tileEmptyBg: Color,
    val controlBg: Color,
    val hairline: Color,
    val subtleBorder: Color,
    val tileRim: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentTint: Color,
    val accentGreen: Color,
    val accentAmber: Color,
    val accentRed: Color,
    val accentPurple: Color,
    val accentCyan: Color,
    val navIndicatorBg: Color,
)

// Opción 1 — macOS Studio Dark (1:1 con pc-companion-winui/Themes/MacDark.xaml)
val MacStudioDarkColors = StreamDockColors(
    isDark = true,
    windowBg = Color(0xFF161618),
    titleBarBg = Color(0xFF1E1E21),
    sidebarBg = Color(0xFF1C1C1F),
    deckWellBg = Color(0xFF111113),
    cardBg = Color(0xFF242428),
    cardElevatedBg = Color(0xFF2C2C31),
    tileEmptyBg = Color(0xFF1A1A1E),
    controlBg = Color(0xFF18181B),
    hairline = Color(0xFF2F2F35),
    subtleBorder = Color(0xFF38383E),
    tileRim = Color(0x2EFFFFFF),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFF98989F),
    textTertiary = Color(0xFF686870),
    accent = Color(0xFF0A84FF),
    accentTint = Color(0x2E0A84FF),
    accentGreen = Color(0xFF30D158),
    accentAmber = Color(0xFFFF9F0A),
    accentRed = Color(0xFFFF453A),
    accentPurple = Color(0xFFBF5AF2),
    accentCyan = Color(0xFF64D2FF),
    navIndicatorBg = Color(0x330A84FF),
)

// Opción 1 — macOS Studio Light (1:1 con pc-companion-winui/Themes/MacLight.xaml)
val MacStudioLightColors = StreamDockColors(
    isDark = false,
    windowBg = Color(0xFFF2F2F7),
    titleBarBg = Color(0xFFF7F7FA),
    sidebarBg = Color(0xFFECECF0),
    deckWellBg = Color(0xFFE5E5EC),
    cardBg = Color(0xFFFFFFFF),
    cardElevatedBg = Color(0xFFFFFFFF),
    tileEmptyBg = Color(0xFFECECF2),
    controlBg = Color(0xFFFFFFFF),
    hairline = Color(0xFFD8D8DF),
    subtleBorder = Color(0xFFCFCFD8),
    tileRim = Color(0x16000000),
    textPrimary = Color(0xFF1D1D1F),
    textSecondary = Color(0xFF5E5E66),
    textTertiary = Color(0xFF86868F),
    accent = Color(0xFF007AFF),
    accentTint = Color(0x1F007AFF),
    accentGreen = Color(0xFF28A745),
    accentAmber = Color(0xFFD97706),
    accentRed = Color(0xFFFF3B30),
    accentPurple = Color(0xFFAF52DE),
    accentCyan = Color(0xFF0284C7),
    navIndicatorBg = Color(0x22007AFF),
)

// Opción 5 — Minimal Graphite Zen Dark (AMOLED estilo Linear / Raycast)
val GraphiteZenDarkColors = StreamDockColors(
    isDark = true,
    windowBg = Color(0xFF0B0C0F),
    titleBarBg = Color(0xFF0E0F12),
    sidebarBg = Color(0xFF0E0F12),
    deckWellBg = Color(0xFF0B0C0F),
    cardBg = Color(0xFF14161B),
    cardElevatedBg = Color(0xFF1B1E25),
    tileEmptyBg = Color(0xFF101216),
    controlBg = Color(0xFF121419),
    hairline = Color(0xFF1F222A),
    subtleBorder = Color(0xFF272B36),
    tileRim = Color(0x1CFFFFFF),
    textPrimary = Color(0xFFF3F4F6),
    textSecondary = Color(0xFF8B92A5),
    textTertiary = Color(0xFF5A6072),
    accent = Color(0xFF3B82F6),
    accentTint = Color(0x243B82F6),
    accentGreen = Color(0xFF22C55E),
    accentAmber = Color(0xFFF59E0B),
    accentRed = Color(0xFFEF4444),
    accentPurple = Color(0xFFA855F7),
    accentCyan = Color(0xFF38BDF8),
    navIndicatorBg = Color(0x263B82F6),
)

// Opción 5 — Minimal Graphite Zen Light (Papel limpio estilo Linear / Raycast Light)
val GraphiteZenLightColors = StreamDockColors(
    isDark = false,
    windowBg = Color(0xFFF7F8FA),
    titleBarBg = Color(0xFFFFFFFF),
    sidebarBg = Color(0xFFF3F4F7),
    deckWellBg = Color(0xFFF7F8FA),
    cardBg = Color(0xFFFFFFFF),
    cardElevatedBg = Color(0xFFFFFFFF),
    tileEmptyBg = Color(0xFFF0F2F5),
    controlBg = Color(0xFFF2F4F7),
    hairline = Color(0xFFE4E7EC),
    subtleBorder = Color(0xFFD5D9E2),
    tileRim = Color(0x14000000),
    textPrimary = Color(0xFF111318),
    textSecondary = Color(0xFF586070),
    textTertiary = Color(0xFF8A92A3),
    accent = Color(0xFF2563EB),
    accentTint = Color(0x1A2563EB),
    accentGreen = Color(0xFF16A34A),
    accentAmber = Color(0xFFD97706),
    accentRed = Color(0xFFDC2626),
    accentPurple = Color(0xFF9333EA),
    accentCyan = Color(0xFF0284C7),
    navIndicatorBg = Color(0x1C2563EB),
)

fun streamDockColorsFor(uiStyle: AppUiStyle, isDark: Boolean): StreamDockColors {
    return when (uiStyle) {
        AppUiStyle.MAC_STUDIO -> if (isDark) MacStudioDarkColors else MacStudioLightColors
        AppUiStyle.GRAPHITE_ZEN -> if (isDark) GraphiteZenDarkColors else GraphiteZenLightColors
    }
}

val LocalStreamDockColors = staticCompositionLocalOf { MacStudioDarkColors }
val LocalAppUiStyle = staticCompositionLocalOf { AppUiStyle.MAC_STUDIO }
