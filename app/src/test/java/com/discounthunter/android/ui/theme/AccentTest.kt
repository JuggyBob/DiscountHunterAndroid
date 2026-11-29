package com.discounthunter.android.ui.theme

import androidx.compose.ui.graphics.Color
import com.discounthunter.android.data.settings.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure-JVM coverage for the accent helpers and the colour schemes. */
class AccentTest {

    @Test
    fun `hex parsing accepts opaque and alpha-prefixed colours`() {
        assertEquals(Color(0xFF34D399), parseAccent("#34D399"))
        assertEquals(Color(0xFF34D399), parseAccent("34d399"))
        assertEquals(Color(0xFF34D399), parseAccent("  #34D399  "))
        assertEquals(Color(0xFF34D399), parseAccent("#FF34D399"))
        // A persisted alpha byte must not turn the primary colour translucent.
        assertEquals(1f, parseAccent("#0034D399")!!.alpha, 0f)
    }

    @Test
    fun `malformed and missing hex values fall back to null`() {
        assertNull(parseAccent(null))
        assertNull(parseAccent(""))
        assertNull(parseAccent("#"))
        assertNull(parseAccent("#12345"))
        assertNull(parseAccent("#GGHHII"))
        assertNull(parseAccent("#34D39900A"))
        assertNull(parseAccent("not-a-colour"))
    }

    @Test
    fun `accent round trips through the persisted hex form`() {
        val argb = 0xFF0284C7.toInt()
        assertEquals("#FF0284C7", accentArgbToHex(argb))
        assertEquals(Color(argb), parseAccent(accentArgbToHex(argb)))
        assertNotNull(parseAccent(accentArgbToHex(argb)))
    }

    @Test
    fun `accentFor uses the saved colour or the palette default`() {
        assertEquals(DarkAccent, accentFor(null, isDark = true))
        assertEquals(LightAccent, accentFor(null, isDark = false))
        val violet = Color(0xFF7C3AED)
        assertEquals(violet, accentFor("#7C3AED", isDark = true))
        assertEquals(violet, accentFor("#7C3AED", isDark = false))
        assertEquals(LightAccent, accentFor("nonsense", isDark = false))
    }

    @Test
    fun `contrastOn compares real ratios against white and the dark ink`() {
        assertEquals(Color(0xFF04291D), contrastOn(Color(0xFF34D399)))
        assertEquals(Color(0xFF04291D), contrastOn(Color(0xFFFFD166)))
        // Mid-tone green: below the old 0.40 cut-off but the dark ink is genuinely more legible.
        assertEquals(Color(0xFF04291D), contrastOn(Color(0xFF0E9F6E)))
        assertEquals(Color.White, contrastOn(Color(0xFF7C3AED)))
        // Just above the crossover: white remains the closer of the two for this ocean blue.
        assertEquals(Color.White, contrastOn(Color(0xFF0284C7)))
        assertEquals(Color.White, contrastOn(Color.Black))
        assertEquals(Color(0xFF04291D), contrastOn(Color.White))
    }

    @Test
    fun `dark and light schemes carry the chosen accent`() {
        val violet = Color(0xFF7C3AED)
        val dark = darkColorsFor(violet)
        val light = lightColorsFor(violet)
        assertEquals(violet, dark.primary)
        assertEquals(violet, light.primary)
        assertEquals(contrastOn(violet), dark.onPrimary)
        assertEquals(contrastOn(violet), light.onPrimary)
        assertEquals(dark.primaryContainer, dark.secondaryContainer)
        assertEquals(light.primaryContainer, light.secondaryContainer)
        assertEquals(DarkBackground, dark.background)
        assertEquals(LightBackground, light.background)
    }

    @Test
    fun `default light green primary ink uses accessible contrast`() {
        assertEquals(contrastOn(LightAccent), lightColorsFor(LightAccent).onPrimary)
        assertEquals(contrastOn(LightAccent), lightColorsFor(accentFor(null, false)).onPrimary)
    }

    @Test
    fun `container inks are derived from the container, not the accent`() {
        val violet = Color(0xFF7C3AED)

        val darkContainer = primaryContainerFor(violet, DarkSurfaceContainerHigh)
        val dark = darkColorsFor(violet)
        assertEquals(contrastOn(darkContainer), dark.onPrimaryContainer)
        assertEquals(contrastOn(darkContainer), dark.onSecondaryContainer)

        val lightContainer = primaryContainerFor(violet, LightSurfaceContainer)
        val light = lightColorsFor(violet)
        assertEquals(contrastOn(lightContainer), light.onPrimaryContainer)
        assertEquals(contrastOn(lightContainer), light.onSecondaryContainer)

        val amoledContainer = primaryContainerFor(violet, AmoledSurfaceContainerHigh)
        val amoled = amoledColorsFor(violet)
        assertEquals(contrastOn(amoledContainer), amoled.onPrimaryContainer)
        assertEquals(contrastOn(amoledContainer), amoled.onSecondaryContainer)
    }

    @Test
    fun `amoled scheme is pure black with a grey surface ladder`() {
        val scheme = amoledColorsFor(accentFor(null, isDark = true))

        assertEquals(Color.Black, scheme.background)
        assertEquals(Color.Black, scheme.surface)
        assertEquals(Color.Black, scheme.surfaceContainerLowest)
        assertEquals(Color(0xFF050505), scheme.surfaceContainerLow)
        assertEquals(Color(0xFF0A0A0A), scheme.surfaceContainer)
        assertEquals(Color(0xFF121212), scheme.surfaceContainerHigh)
        assertEquals(Color(0xFF1A1A1A), scheme.surfaceContainerHighest)

        val accent = Color(0xFF7C3AED)
        val tinted = amoledColorsFor(accent)
        assertEquals(accent, tinted.primary)
        assertEquals(contrastOn(accent), tinted.onPrimary)
        assertEquals(tinted.primaryContainer, tinted.secondaryContainer)
        assertEquals(DarkOnSurface, tinted.onSurface)
        assertEquals(DarkError, tinted.error)
    }

    @Test
    fun `colorSchemeFor selects the scheme for each theme mode`() {
        val accent = Color(0xFF7C3AED)
        assertEquals(
            Color.Black,
            colorSchemeFor(accent, ThemeMode.AMOLED, systemDark = false).background,
        )
        assertEquals(
            DarkBackground,
            colorSchemeFor(accent, ThemeMode.DARK, systemDark = false).background,
        )
        assertEquals(
            LightBackground,
            colorSchemeFor(accent, ThemeMode.LIGHT, systemDark = true).background,
        )
        assertEquals(
            DarkBackground,
            colorSchemeFor(accent, ThemeMode.SYSTEM, systemDark = true).background,
        )
        assertEquals(
            LightBackground,
            colorSchemeFor(accent, ThemeMode.SYSTEM, systemDark = false).background,
        )
    }

    @Test
    fun `accent presets are shared, opaque and distinct`() {
        assertEquals(5, ACCENT_PRESETS.size)
        // The default must persist as null so it keeps tracking light/dark.
        assertNull(ACCENT_PRESETS.first().argb)

        val concrete = ACCENT_PRESETS.mapNotNull { it.argb }
        assertEquals(4, concrete.size)
        assertEquals(4, concrete.toSet().size)
        concrete.forEach { argb ->
            assertEquals(0xFF000000.toInt(), argb and 0xFF000000.toInt())
            assertEquals(Color(argb), parseAccent(accentArgbToHex(argb)))
        }
    }
}
