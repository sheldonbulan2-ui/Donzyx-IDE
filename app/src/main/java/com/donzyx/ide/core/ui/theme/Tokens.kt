package com.donzyx.ide.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object DonzyxSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val section = 48.dp
}

object DonzyxRadii {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
}

object StackColors {
    val Web = Color(0xFF38BDF8)
    val WebContainer = Color(0xFF0C2A3B)
    val Apk = Color(0xFF34D399)
    val ApkContainer = Color(0xFF0C2B22)
    val Python = Color(0xFFFBBF24)
    val PythonContainer = Color(0xFF2E230B)
    val Cpp = Color(0xFFA78BFA)
    val CppContainer = Color(0xFF211A3B)

    fun colorFor(stack: String): Color = when (stack.uppercase()) {
        "WEB" -> Web
        "APK" -> Apk
        "PYTHON" -> Python
        "CPP" -> Cpp
        else -> Web
    }

    fun containerFor(stack: String): Color = when (stack.uppercase()) {
        "WEB" -> WebContainer
        "APK" -> ApkContainer
        "PYTHON" -> PythonContainer
        "CPP" -> CppContainer
        else -> WebContainer
    }
}

@Immutable
data class DonzyxColorPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val terminalBackground: Color,
    val border: Color,
    val borderSubtle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentGradientEnd: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val info: Color,
    val diffAddedBg: Color,
    val diffAddedFg: Color,
    val diffRemovedBg: Color,
    val diffRemovedFg: Color
)

fun darkPalette(accent: Color): DonzyxColorPalette = DonzyxColorPalette(
    isDark = true,
    background = Color(0xFF101516),
    surface = Color(0xFF192122),
    surfaceElevated = Color(0xFF222D2E),
    terminalBackground = Color(0xFF0B1011),
    border = Color(0xFF344244),
    borderSubtle = Color(0xFF263335),
    textPrimary = Color(0xFFEFF4F1),
    textSecondary = Color(0xFFA9B9B6),
    textMuted = Color(0xFF829591),
    accent = accent,
    accentSoft = accent.copy(alpha = 0.16f),
    accentGradientEnd = Color(0xFF237C70),
    success = Color(0xFF22C55E),
    successContainer = Color(0xFF0F291E),
    warning = Color(0xFFF59E0B),
    warningContainer = Color(0xFF2C220D),
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF2D1419),
    info = Color(0xFF38BDF8),
    diffAddedBg = Color(0xFF0F291E),
    diffAddedFg = Color(0xFF4ADE80),
    diffRemovedBg = Color(0xFF2D1419),
    diffRemovedFg = Color(0xFFF87171)
)

fun oledPalette(accent: Color): DonzyxColorPalette = darkPalette(accent).copy(
    background = Color(0xFF000000),
    surface = Color(0xFF0E1017),
    surfaceElevated = Color(0xFF151824),
    terminalBackground = Color(0xFF000000),
    border = Color(0xFF222638),
    borderSubtle = Color(0xFF181B29)
)

fun lightPalette(accent: Color): DonzyxColorPalette = DonzyxColorPalette(
    isDark = false,
    background = Color(0xFFF8F9FC),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF1F4F9),
    terminalBackground = Color(0xFFF1F5F9),
    border = Color(0xFFE2E6F0),
    borderSubtle = Color(0xFFEDF0F7),
    textPrimary = Color(0xFF111827),
    textSecondary = Color(0xFF4B5563),
    textMuted = Color(0xFF829591),
    accent = accent,
    accentSoft = accent.copy(alpha = 0.12f),
    accentGradientEnd = Color(0xFF6D28D9),
    success = Color(0xFF059669),
    successContainer = Color(0xFFECFDF5),
    warning = Color(0xFFD97706),
    warningContainer = Color(0xFFFFFBEB),
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEF2F2),
    info = Color(0xFF0284C7),
    diffAddedBg = Color(0xFFDCFCE7),
    diffAddedFg = Color(0xFF166534),
    diffRemovedBg = Color(0xFFFEE2E2),
    diffRemovedFg = Color(0xFF991B1B)
)
