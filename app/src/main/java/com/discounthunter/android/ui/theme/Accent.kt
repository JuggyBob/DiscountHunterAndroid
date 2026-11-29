package com.discounthunter.android.ui.theme

import androidx.compose.ui.graphics.Color
import com.discounthunter.android.R
import kotlin.math.pow

/**
 * Pure helpers for the user-selectable accent colour.
 *
 * The preference is persisted as a hex string so it survives process restarts without depending on
 * Android's numeric colour resources. Everything in this file is deliberately free of Android
 * framework and Compose-runtime calls so it can be unit-tested on the JVM; the only Android
 * reference is the generated [R] class, whose resource ids are compile-time integer constants.
 */

/** The built-in savings green, dark-palette variant. */
val DarkAccent: Color = Color(0xFF34D399)

/** The built-in savings green, light-palette variant. */
val LightAccent: Color = Color(0xFF0E9F6E)

/** Ink used on a bright accent: the same deep green the original hardcoded primary used. */
private val OnBrightAccent: Color = Color(0xFF04291D)

/**
 * Parses a persisted accent. Accepts `#RRGGBB` and `#AARRGGBB` (with or without the `#`).
 * Alpha is normalised to opaque: a translucent primary colour is never useful, and a malformed
 * value should fall back to the default rather than make the whole scheme transparent.
 */
fun parseAccent(hex: String?): Color? {
    val digits = hex?.trim()?.removePrefix("#")?.removePrefix("#") ?: return null
    if (digits.length != 6 && digits.length != 8) return null
    if (digits.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
    val value = digits.toLongOrNull(16) ?: return null
    return Color(0xFF000000L or (value and 0x00FFFFFFL))
}

/** The persisted form: uppercase `#AARRGGBB`, including a leading opaque alpha byte. */
fun accentArgbToHex(argb: Int): String =
    "#" + argb.toUInt().toString(16).uppercase().padStart(8, '0')

/** WCAG contrast ratio between two opaque colours. */
private fun contrastRatio(a: Color, b: Color): Float {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/**
 * The more legible of white and the deep-green ink on [accent].
 *
 * A fixed luminance cut-off is wrong for mid-tone accents: the correct choice is whichever ink
 * actually has the higher WCAG contrast ratio. (The white-versus-pure-black crossover is ~0.179
 * luminance, but our ink is not pure black, so comparing the two ratios directly is the robust
 * route.)
 */
fun contrastOn(accent: Color): Color =
    if (contrastRatio(accent, OnBrightAccent) >= contrastRatio(accent, Color.White)) {
        OnBrightAccent
    } else {
        Color.White
    }

/** A subtle accent tint of [surface], used for primary/secondary containers. */
fun primaryContainerFor(accent: Color, surface: Color): Color {
    val amount = if (relativeLuminance(surface) < 0.5f) 0.22f else 0.16f
    return Color(
        alpha = 1f,
        red = surface.red + (accent.red - surface.red) * amount,
        green = surface.green + (accent.green - surface.green) * amount,
        blue = surface.blue + (accent.blue - surface.blue) * amount,
    )
}

/** The saved accent, or the built-in green for the current palette when nothing is saved. */
fun accentFor(hex: String?, isDark: Boolean): Color =
    parseAccent(hex) ?: if (isDark) DarkAccent else LightAccent

/**
 * The accent chips, shared by the Appearance screen and the picker dialog so both write the exact
 * same ARGB. `null` is the built-in green: it must be persisted as `null`, never as a concrete
 * green value, so it keeps adapting to the light and dark palettes.
 */
data class AccentPreset(val labelRes: Int, val argb: Int?)

val ACCENT_PRESETS: List<AccentPreset> = listOf(
    AccentPreset(R.string.accent_default, null),
    AccentPreset(R.string.accent_ocean, 0xFF38BDF8.toInt()),
    AccentPreset(R.string.accent_violet, 0xFFA78BFA.toInt()),
    AccentPreset(R.string.accent_amber, 0xFFFBBF24.toInt()),
    AccentPreset(R.string.accent_rose, 0xFFFB7185.toInt()),
)

private fun relativeLuminance(color: Color): Float {
    fun linear(channel: Float): Float {
        val c = channel.coerceIn(0f, 1f)
        return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }
    return 0.2126f * linear(color.red) + 0.7152f * linear(color.green) + 0.0722f * linear(color.blue)
}
