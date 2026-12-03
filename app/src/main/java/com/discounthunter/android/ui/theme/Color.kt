package com.discounthunter.android.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.discounthunter.android.domain.model.StoreId

@Immutable
data class StoreBadgeColors(
  val container: Color,
  val content: Color,
  val border: Color,
)

@Immutable
data class StorePalette(
  val steam: StoreBadgeColors,
  val epic: StoreBadgeColors,
  val gog: StoreBadgeColors,
) {
  fun forStore(store: StoreId): StoreBadgeColors =
    when (store) {
      StoreId.STEAM -> steam
      StoreId.EPIC -> epic
      StoreId.GOG -> gog
    }
}

val LightStorePalette =
  StorePalette(
    // Steam: distinct accessible blue
    steam =
      StoreBadgeColors(
        container = Color(0xFFDBEAFE),
        content = Color(0xFF1E40AF),
        border = Color(0xFF93C5FD),
      ),
    // Epic Games Store: distinct accessible warm amber/gold
    epic =
      StoreBadgeColors(
        container = Color(0xFFFEF3C7),
        content = Color(0xFF92400E),
        border = Color(0xFFF59E0B),
      ),
    // GOG: distinct accessible purple
    gog =
      StoreBadgeColors(
        container = Color(0xFFF3E8FF),
        content = Color(0xFF6B21A8),
        border = Color(0xFFC084FC),
      ),
  )

val DarkStorePalette =
  StorePalette(
    steam =
      StoreBadgeColors(
        container = Color(0xFF1B2B45),
        content = Color(0xFF93C5FD),
        border = Color(0xFF3B82F6),
      ),
    epic =
      StoreBadgeColors(
        container = Color(0xFF352410),
        content = Color(0xFFFCD34D),
        border = Color(0xFFD97706),
      ),
    gog =
      StoreBadgeColors(
        container = Color(0xFF2E1A47),
        content = Color(0xFFD8B4FE),
        border = Color(0xFF9333EA),
      ),
  )

val AmoledStorePalette =
  StorePalette(
    steam =
      StoreBadgeColors(
        container = Color(0xFF0E1D36),
        content = Color(0xFF93C5FD),
        border = Color(0xFF3B82F6),
      ),
    epic =
      StoreBadgeColors(
        container = Color(0xFF261705),
        content = Color(0xFFFDE68A),
        border = Color(0xFFF59E0B),
      ),
    gog =
      StoreBadgeColors(
        container = Color(0xFF1E0E33),
        content = Color(0xFFE9D5FF),
        border = Color(0xFFA855F7),
      ),
  )

fun bestContrastOnColor(background: Color): Color {
  return if (background.luminance() > 0.42f) Color(0xFF111111) else Color(0xFFFFFFFF)
}

fun blendColors(first: Color, second: Color, ratioSecond: Float): Color {
  val r = first.red * (1f - ratioSecond) + second.red * ratioSecond
  val g = first.green * (1f - ratioSecond) + second.green * ratioSecond
  val b = first.blue * (1f - ratioSecond) + second.blue * ratioSecond
  return Color(r, g, b, 1f)
}
