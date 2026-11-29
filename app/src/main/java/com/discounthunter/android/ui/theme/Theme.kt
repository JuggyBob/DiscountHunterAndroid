package com.discounthunter.android.ui.theme

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.discounthunter.android.data.settings.ThemeMode

/** Dark palette, tinted by the selected accent. */
fun darkColorsFor(accent: Color): ColorScheme {
    val container = primaryContainerFor(accent, DarkSurfaceContainerHigh)
    return darkColorScheme(
        primary = accent,
        onPrimary = contrastOn(accent),
        primaryContainer = container,
        onPrimaryContainer = contrastOn(container),
        secondary = DarkSecondary,
        onSecondary = DarkOnSecondary,
        secondaryContainer = container,
        onSecondaryContainer = contrastOn(container),
        tertiary = DarkTertiary,
        onTertiary = Color(0xFF1B1235),
        background = DarkBackground,
        onBackground = DarkOnBackground,
        surface = DarkSurface,
        onSurface = DarkOnSurface,
        surfaceVariant = DarkSurfaceContainer,
        onSurfaceVariant = DarkOnSurfaceVariant,
        surfaceContainerLowest = DarkBackground,
        surfaceContainerLow = DarkSurface,
        surfaceContainer = DarkSurfaceContainer,
        surfaceContainerHigh = DarkSurfaceContainerHigh,
        // The top of the dark ladder is deliberately flat: High and Highest share one tone.
        surfaceContainerHighest = DarkSurfaceContainerHighest,
        outline = DarkOutline,
        outlineVariant = DarkOutlineVariant,
        error = DarkError,
        onError = Color(0xFF3B0906),
        errorContainer = Color(0xFF5C1A15),
        onErrorContainer = Color(0xFFFFDAD4),
    )
}

/** Light palette, tinted by the selected accent. */
fun lightColorsFor(accent: Color): ColorScheme {
    val container = primaryContainerFor(accent, LightSurfaceContainer)
    return lightColorScheme(
        primary = accent,
        // White ink on the built-in green was only 3.39:1. Every accent now uses the WCAG winner
        // (the deep green ink for the default), so primary buttons stay legible in light mode.
        onPrimary = contrastOn(accent),
        primaryContainer = container,
        onPrimaryContainer = contrastOn(container),
        secondary = LightSecondary,
        onSecondary = LightOnSecondary,
        secondaryContainer = container,
        onSecondaryContainer = contrastOn(container),
        tertiary = LightTertiary,
        onTertiary = Color(0xFFFFFFFF),
        background = LightBackground,
        onBackground = LightOnBackground,
        surface = LightSurface,
        onSurface = LightOnSurface,
        surfaceVariant = LightSurfaceContainer,
        onSurfaceVariant = LightOnSurfaceVariant,
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = LightSurface,
        surfaceContainer = LightSurfaceContainer,
        surfaceContainerHigh = LightSurfaceContainerHigh,
        // One more small step down from High, with its own token instead of an outline colour.
        surfaceContainerHighest = LightSurfaceContainerHighest,
        outline = LightOutline,
        outlineVariant = LightOutlineVariant,
        error = LightError,
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )
}

/**
 * AMOLED palette: the dark scheme with every black surface flattened to true black.
 *
 * The grey ladder is kept for elevated surfaces so cards are still distinguishable, but the window
 * and the lowest containers are `#000000`, which is what actually saves power on an OLED panel.
 */
fun amoledColorsFor(accent: Color): ColorScheme {
    val container = primaryContainerFor(accent, AmoledSurfaceContainerHigh)
    return darkColorScheme(
        primary = accent,
        onPrimary = contrastOn(accent),
        primaryContainer = container,
        onPrimaryContainer = contrastOn(container),
        secondary = DarkSecondary,
        onSecondary = DarkOnSecondary,
        secondaryContainer = container,
        onSecondaryContainer = contrastOn(container),
        tertiary = DarkTertiary,
        onTertiary = Color(0xFF1B1235),
        background = Color.Black,
        onBackground = DarkOnBackground,
        surface = Color.Black,
        onSurface = DarkOnSurface,
        surfaceVariant = AmoledSurfaceContainerHigh,
        onSurfaceVariant = DarkOnSurfaceVariant,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = AmoledSurfaceContainerLow,
        surfaceContainer = AmoledSurfaceContainer,
        surfaceContainerHigh = AmoledSurfaceContainerHigh,
        surfaceContainerHighest = AmoledSurfaceContainerHighest,
        outline = DarkOutline,
        outlineVariant = DarkOutlineVariant,
        error = DarkError,
        onError = Color(0xFF3B0906),
        errorContainer = Color(0xFF5C1A15),
        onErrorContainer = Color(0xFFFFDAD4),
    )
}

/** Pure scheme selection, kept out of Composition so it can be tested on the JVM. */
fun colorSchemeFor(accent: Color, themeMode: ThemeMode, systemDark: Boolean): ColorScheme =
    when (themeMode) {
        ThemeMode.AMOLED -> amoledColorsFor(accent)
        ThemeMode.DARK -> darkColorsFor(accent)
        ThemeMode.LIGHT -> lightColorsFor(accent)
        ThemeMode.SYSTEM -> if (systemDark) darkColorsFor(accent) else lightColorsFor(accent)
    }

/** Corner radii: generous enough to read as cards, tight enough for dense lists. */
val DiscountHunterShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
)

/**
 * Colours Material's scheme does not carry: the strike-through price and the warning strip.
 *
 * Exposed through a [CompositionLocal] rather than by extending the scheme, so the rest of the app
 * keeps using standard `MaterialTheme.colorScheme` tokens.
 */
data class ExtraColors(
    val mutedPrice: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val isDark: Boolean,
)

val LocalExtraColors = staticCompositionLocalOf {
    ExtraColors(DarkMutedPrice, DarkWarningContainer, DarkOnWarningContainer, true)
}

@Composable
fun DiscountHunterTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accentColorHex: String? = null,
    font: AppFont = AppFont.INTER,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.LIGHT -> false
    }
    val accent = accentFor(accentColorHex, dark)
    val colors = colorSchemeFor(accent, themeMode, systemDark)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            // Always mirror the resolved scheme, not just AMOLED: otherwise leaving AMOLED leaves a
            // black window behind a light palette (and the status/navigation bars disagree with it).
            window.setBackgroundDrawable(ColorDrawable(colors.background.toArgb()))
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(
        LocalExtraColors provides if (dark) {
            ExtraColors(DarkMutedPrice, DarkWarningContainer, DarkOnWarningContainer, true)
        } else {
            ExtraColors(LightMutedPrice, LightWarningContainer, LightOnWarningContainer, false)
        },
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = discountHunterTypography(font),
            shapes = DiscountHunterShapes,
            content = content,
        )
    }
}

/** True when the app is currently rendering a dark palette (including AMOLED). */
val isDarkTheme: Boolean
    @Composable get() = LocalExtraColors.current.isDark
