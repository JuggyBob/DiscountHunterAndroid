package com.discounthunter.android.ui.theme

import android.app.Activity
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.discounthunter.android.data.local.AppThemeMode
import com.discounthunter.android.data.local.UserSettings

@Immutable
data class MotionPolicy(
  val expressiveEnabled: Boolean,
  val systemReducedMotion: Boolean,
) {
  val useExpressiveMotion: Boolean
    get() = expressiveEnabled && !systemReducedMotion
}

val LocalStorePalette = staticCompositionLocalOf { DarkStorePalette }
val LocalMotionPolicy = staticCompositionLocalOf { MotionPolicy(true, false) }
val LocalIsAmoled = staticCompositionLocalOf { false }

private val AppShapes =
  Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
  )

@Composable
fun appCardBorder(highlighted: Boolean = false): BorderStroke {
  val color =
    if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    else MaterialTheme.colorScheme.outlineVariant
  return BorderStroke(1.dp, color)
}

@Composable
fun DiscountHunterTheme(
  settings: UserSettings,
  content: @Composable () -> Unit,
) {
  val context = LocalContext.current
  val systemDark = isSystemInDarkTheme()
  val isDark =
    when (settings.themeMode) {
      AppThemeMode.LIGHT -> false
      AppThemeMode.DARK -> true
      AppThemeMode.AMOLED -> true
      AppThemeMode.SYSTEM -> systemDark
    }
  val isAmoled = settings.themeMode == AppThemeMode.AMOLED

  val animatorScale =
    remember(context) {
      runCatching {
        Settings.Global.getFloat(
          context.contentResolver,
          Settings.Global.ANIMATOR_DURATION_SCALE,
          1.0f,
        )
      }.getOrDefault(1.0f)
    }
  val motionPolicy =
    remember(settings.expressiveAnimations, animatorScale) {
      MotionPolicy(
        expressiveEnabled = settings.expressiveAnimations,
        systemReducedMotion = animatorScale == 0f,
      )
    }

  val accent = settings.effectiveAccentColor
  val colorScheme =
    remember(accent, isDark, isAmoled) {
      buildColorScheme(accent = accent, isDark = isDark, isAmoled = isAmoled)
    }
  val storePalette =
    when {
      isAmoled -> AmoledStorePalette
      isDark -> DarkStorePalette
      else -> LightStorePalette
    }
  val typography = remember(settings.fontOption) { buildAppTypography(settings.fontOption) }

  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDark
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !isDark
        window.statusBarColor = Color.Transparent.toArgb()
        window.navigationBarColor = Color.Transparent.toArgb()
      }
    }
  }

  CompositionLocalProvider(
    LocalStorePalette provides storePalette,
    LocalMotionPolicy provides motionPolicy,
    LocalIsAmoled provides isAmoled,
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      shapes = AppShapes,
      typography = typography,
      content = content,
    )
  }
}

private fun buildColorScheme(
  accent: Color,
  isDark: Boolean,
  isAmoled: Boolean,
): ColorScheme {
  if (!isDark) {
    val legiblePrimary =
      if (accent.luminance() > 0.45f) blendColors(accent, Color(0xFF141414), 0.35f) else accent
    val onPrimary = bestContrastOnColor(legiblePrimary)
    val primaryContainer = blendColors(legiblePrimary, Color.White, 0.85f)
    val onPrimaryContainer = blendColors(legiblePrimary, Color(0xFF111111), 0.68f)
    val secondary = blendColors(legiblePrimary, Color(0xFF525252), 0.55f)

    return lightColorScheme(
      primary = legiblePrimary,
      onPrimary = onPrimary,
      primaryContainer = primaryContainer,
      onPrimaryContainer = onPrimaryContainer,
      secondary = secondary,
      onSecondary = Color.White,
      secondaryContainer = Color(0xFFEDEDEF),
      onSecondaryContainer = Color(0xFF1C1C1E),
      tertiary = Color(0xFF059669),
      onTertiary = Color.White,
      tertiaryContainer = Color(0xFFD1FAE5),
      onTertiaryContainer = Color(0xFF065F46),
      background = Color(0xFFF7F7F8),
      onBackground = Color(0xFF141416),
      surface = Color(0xFFFFFFFF),
      onSurface = Color(0xFF141416),
      surfaceVariant = Color(0xFFEEEEF0),
      onSurfaceVariant = Color(0xFF52525B),
      surfaceContainerLowest = Color(0xFFFFFFFF),
      surfaceContainerLow = Color(0xFFFAFAFB),
      surfaceContainer = Color(0xFFFFFFFF),
      surfaceContainerHigh = Color(0xFFF1F1F4),
      surfaceContainerHighest = Color(0xFFE6E6EB),
      // Clearly visible neutral gray outlines against white surfaces without feeling heavy
      outline = Color(0xFF74747A),
      outlineVariant = Color(0xFF969696),
      error = Color(0xFFDC2626),
      onError = Color.White,
      errorContainer = Color(0xFFFEE2E2),
      onErrorContainer = Color(0xFF991B1B),
    )
  }

  val legiblePrimary =
    if (accent.luminance() < 0.20f) blendColors(accent, Color.White, 0.38f) else accent
  val onPrimary = bestContrastOnColor(legiblePrimary)
  val primaryContainer = blendColors(legiblePrimary, Color(0xFF161616), 0.72f)
  val onPrimaryContainer = blendColors(legiblePrimary, Color.White, 0.82f)
  val secondary = blendColors(legiblePrimary, Color(0xFF9E9EA6), 0.55f)

  if (isAmoled) {
    return darkColorScheme(
      primary = legiblePrimary,
      onPrimary = onPrimary,
      primaryContainer = primaryContainer,
      onPrimaryContainer = onPrimaryContainer,
      secondary = secondary,
      onSecondary = Color(0xFF0A0A0A),
      secondaryContainer = Color(0xFF141414),
      onSecondaryContainer = Color(0xFFE5E5E5),
      tertiary = Color(0xFF34D399),
      onTertiary = Color(0xFF022C22),
      tertiaryContainer = Color(0xFF064E3B),
      onTertiaryContainer = Color(0xFFA7F3D0),
      background = Color(0xFF000000),
      onBackground = Color(0xFFF5F5F5),
      surface = Color(0xFF000000),
      onSurface = Color(0xFFF5F5F5),
      surfaceVariant = Color(0xFF161616),
      onSurfaceVariant = Color(0xFFBDBDC2),
      surfaceContainerLowest = Color(0xFF000000),
      surfaceContainerLow = Color(0xFF090909),
      surfaceContainer = Color(0xFF101010),
      surfaceContainerHigh = Color(0xFF171717),
      surfaceContainerHighest = Color(0xFF202020),
      // Subtle low-opacity white outlines visible against true black without glare
      outline = Color(0x52FFFFFF),
      outlineVariant = Color(0x2EFFFFFF),
      error = Color(0xFFF87171),
      onError = Color(0xFF450A0A),
      errorContainer = Color(0xFF7F1D1D),
      onErrorContainer = Color(0xFFFECACA),
    )
  }

  // Standard Dark theme: genuinely neutral charcoal & dark gray (zero blue tint)
  return darkColorScheme(
    primary = legiblePrimary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = secondary,
    onSecondary = Color(0xFF141414),
    secondaryContainer = Color(0xFF282828),
    onSecondaryContainer = Color(0xFFE5E5E5),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = Color(0xFF121212),
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF161616),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF262626),
    onSurfaceVariant = Color(0xFFB8B8BE),
    surfaceContainerLowest = Color(0xFF0E0E0E),
    surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF202020),
    surfaceContainerHigh = Color(0xFF282828),
    surfaceContainerHighest = Color(0xFF323232),
    outline = Color(0xFF5C5C62),
    outlineVariant = Color(0xFF36363A),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFECACA),
  )
}
