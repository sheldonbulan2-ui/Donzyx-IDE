package com.donzyx.ide.core.ui.theme

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.donzyx.ide.core.data.datastore.AccentPreset
import com.donzyx.ide.core.data.datastore.EditorFont
import com.donzyx.ide.core.data.datastore.ThemeMode

val LocalDonzyxColors = staticCompositionLocalOf { darkPalette(Color(0xFF4F46E5)) }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalEditorFontFamily = staticCompositionLocalOf<FontFamily> { FontFamily.Monospace }

object DonzyxThemeTokens {
    val colors: DonzyxColorPalette
        @Composable get() = LocalDonzyxColors.current

    val reduceMotion: Boolean
        @Composable get() = LocalReducedMotion.current

    val monoFamily: FontFamily
        @Composable get() = LocalEditorFontFamily.current
}

private val DonzyxTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun DonzyxTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentPreset: AccentPreset = AccentPreset.INDIGO,
    editorFont: EditorFont = EditorFont.FIRA_CODE,
    userReduceMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val accentColor = remember(accentPreset) { Color(accentPreset.hex) }
    val palette = remember(themeMode, systemDark, accentColor) {
        when (themeMode) {
            ThemeMode.DARK -> darkPalette(accentColor)
            ThemeMode.OLED -> oledPalette(accentColor)
            ThemeMode.LIGHT -> lightPalette(accentColor)
            ThemeMode.SYSTEM -> if (systemDark) darkPalette(accentColor) else lightPalette(accentColor)
        }
    }

    val context = LocalContext.current
    val osReduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    val m3Scheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            secondary = palette.info,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            error = palette.error,
            errorContainer = palette.errorContainer
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            secondary = palette.info,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            error = palette.error,
            errorContainer = palette.errorContainer
        )
    }

    val mono = remember(editorFont) { FontFamily.Monospace }

    CompositionLocalProvider(
        LocalDonzyxColors provides palette,
        LocalReducedMotion provides (userReduceMotion || osReduceMotion),
        LocalEditorFontFamily provides mono
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = DonzyxTypography,
            content = content
        )
    }
}
