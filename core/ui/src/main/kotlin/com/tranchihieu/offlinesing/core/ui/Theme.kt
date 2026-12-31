package com.tranchihieu.offlinesing.core.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.tranchihieu.offlinesing.core.data.settings.ThemeMode

/** Whether this mode draws light text on a dark background. */
fun ThemeMode.isDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.GRAY -> true
    ThemeMode.SYSTEM, ThemeMode.GLASS -> systemDark
}

@Composable
fun OfflineSingTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = mode.isDark(isSystemInDarkTheme())
    val opaque = if (mode == ThemeMode.GRAY) GrayColors else deviceColors(dark)
    val glass = mode == ThemeMode.GLASS
    // Clear backgrounds let the backdrop show through; menus keep their solid containers.
    val colors = if (glass) opaque.copy(background = Color.Transparent, surface = Color.Transparent) else opaque
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalGlassBase provides opaque.surface.takeIf { glass }) {
            Box {
                // Behind screens that bring no backdrop of their own.
                GlassBackdrop(art = null, seed = null, moving = false)
                content()
            }
        }
    }
}

/** The colours Android derives from the wallpaper where it can, and the Material ones before that. */
@Composable
private fun deviceColors(dark: Boolean): ColorScheme {
    val context = LocalContext.current
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
}

/** Neutral graphite, lighter than the dark theme and without any tint. */
private val GrayColors = darkColorScheme(
    primary = Color(0xFFD5D8DD),
    onPrimary = Color(0xFF2C2E32),
    primaryContainer = Color(0xFF5A5D63),
    onPrimaryContainer = Color(0xFFEEF0F3),
    inversePrimary = Color(0xFF55585E),
    secondary = Color(0xFFC3C6CC),
    onSecondary = Color(0xFF2C2E32),
    secondaryContainer = Color(0xFF585B61),
    onSecondaryContainer = Color(0xFFECEEF1),
    tertiary = Color(0xFFBFC4CC),
    onTertiary = Color(0xFF2C2E32),
    tertiaryContainer = Color(0xFF53565D),
    onTertiaryContainer = Color(0xFFECEEF1),
    background = Color(0xFF3A3C40),
    onBackground = Color(0xFFF0F1F3),
    surface = Color(0xFF3A3C40),
    onSurface = Color(0xFFF0F1F3),
    surfaceVariant = Color(0xFF4A4D52),
    onSurfaceVariant = Color(0xFFCBCED3),
    surfaceTint = Color(0xFFD5D8DD),
    inverseSurface = Color(0xFFECEEF1),
    inverseOnSurface = Color(0xFF303236),
    outline = Color(0xFF9CA0A7),
    outlineVariant = Color(0xFF5C5F65),
    surfaceBright = Color(0xFF585B60),
    surfaceDim = Color(0xFF3A3C40),
    surfaceContainerLowest = Color(0xFF34363A),
    surfaceContainerLow = Color(0xFF404246),
    surfaceContainer = Color(0xFF45474C),
    surfaceContainerHigh = Color(0xFF4C4F54),
    surfaceContainerHighest = Color(0xFF55585E),
)
