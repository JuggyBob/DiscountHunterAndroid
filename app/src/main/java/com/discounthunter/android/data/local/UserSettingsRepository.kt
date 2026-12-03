package com.discounthunter.android.data.local

import android.content.Context
import androidx.annotation.FontRes
import androidx.compose.ui.graphics.Color
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.discounthunter.android.R
import com.discounthunter.android.domain.model.StoreRegion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "discount_hunter_settings")

enum class AppThemeMode(val displayName: String, val subtitle: String) {
  LIGHT("Light", "Clean bright surfaces for daytime clarity"),
  DARK("Dark", "Balanced slate surfaces for low-light comfort"),
  AMOLED("AMOLED", "True #000000 black background for OLED screens"),
  SYSTEM("System", "Follows your device's Android theme setting"),
}

enum class AccentPreset(
  val displayName: String,
  val colorArgb: Long,
) {
  CYAN_PULSE("Cyan Pulse", 0xFF0EA5E9),
  EMERALD_MINT("Emerald Mint", 0xFF10B981),
  AMBER_FLARE("Amber Flare", 0xFFF59E0B),
  VIOLET_NEBULA("Violet Nebula", 0xFF8B5CF6),
  CORAL_BLAZE("Coral Blaze", 0xFFF97316),
  CRIMSON_SPARK("Crimson Spark", 0xFFE11D48),
  CUSTOM("Custom", 0xFF38BDF8),
}

/**
 * Exactly 15 bundled Google Font options installed locally in res/font/.
 */
enum class AppFontOption(
  val displayName: String,
  val categoryLabel: String,
  @FontRes val fontRes: Int,
) {
  INTER("Inter", "Clean Neo-Grotesque", R.font.inter),
  PLUS_JAKARTA_SANS("Plus Jakarta Sans", "Modern Expressive", R.font.plus_jakarta_sans),
  SPACE_GROTESK("Space Grotesk", "Geometric Tech", R.font.space_grotesk),
  OUTFIT("Outfit", "Crisp Rounded", R.font.outfit),
  DM_SANS("DM Sans", "Low-Contrast Geometric", R.font.dm_sans),
  MANROPE("Manrope", "Precision Sans", R.font.manrope),
  SORA("Sora", "Futuristic Sans", R.font.sora),
  RUBIK("Rubik", "Soft Geometric", R.font.rubik),
  POPPINS("Poppins", "Classic Geometric", R.font.poppins),
  NUNITO("Nunito", "Friendly Rounded", R.font.nunito),
  MONTSERRAT("Montserrat", "Bold Urban", R.font.montserrat),
  OXANIUM("Oxanium", "Sci-Fi Gaming", R.font.oxanium),
  JETBRAINS_MONO("JetBrains Mono", "Developer Monospace", R.font.jetbrains_mono),
  FIRA_CODE("Fira Code", "Technical Monospace", R.font.fira_code),
  MERRIWEATHER("Merriweather", "Editorial Serif", R.font.merriweather),
}

data class UserSettings(
  val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  val accentPreset: AccentPreset = AccentPreset.CYAN_PULSE,
  val customAccentArgb: Long = 0xFF38BDF8,
  val fontOption: AppFontOption = AppFontOption.PLUS_JAKARTA_SANS,
  val expressiveAnimations: Boolean = true,
  val preferredRegion: StoreRegion = StoreRegion.US,
  val showMysteryPlaceholders: Boolean = true,
  val autoRefreshOnLaunch: Boolean = true,
  val samplePreviewMode: Boolean = false,
  val dealNotificationsEnabled: Boolean = false,
  val hasCompletedOnboarding: Boolean = false,
  val checkForUpdatesOnStart: Boolean = true,
  val ignoredUpdateVersion: String? = null,
) {
  val effectiveAccentColor: Color
    get() =
      if (accentPreset == AccentPreset.CUSTOM) {
        Color(customAccentArgb)
      } else {
        Color(accentPreset.colorArgb)
      }
}

class UserSettingsRepository(private val context: Context) {

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val ACCENT_PRESET = stringPreferencesKey("accent_preset")
    val CUSTOM_ACCENT_ARGB = longPreferencesKey("custom_accent_argb")
    val FONT_OPTION = stringPreferencesKey("font_option")
    val EXPRESSIVE_ANIMATIONS = booleanPreferencesKey("expressive_animations")
    val PREFERRED_REGION = stringPreferencesKey("preferred_region")
    val SHOW_MYSTERY_PLACEHOLDERS = booleanPreferencesKey("show_mystery_placeholders")
    val AUTO_REFRESH_ON_LAUNCH = booleanPreferencesKey("auto_refresh_on_launch")
    val SAMPLE_PREVIEW_MODE = booleanPreferencesKey("sample_preview_mode")
    val DEAL_NOTIFICATIONS_ENABLED = booleanPreferencesKey("deal_notifications_enabled")
    val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
    val CHECK_FOR_UPDATES_ON_START = booleanPreferencesKey("check_for_updates_on_start")
    val IGNORED_UPDATE_VERSION = stringPreferencesKey("ignored_update_version")
  }

  val settingsFlow: Flow<UserSettings> =
    context.settingsDataStore.data.map { prefs ->
      UserSettings(
        themeMode =
          prefs[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
            ?: AppThemeMode.SYSTEM,
        accentPreset =
          prefs[Keys.ACCENT_PRESET]?.let { runCatching { AccentPreset.valueOf(it) }.getOrNull() }
            ?: AccentPreset.CYAN_PULSE,
        customAccentArgb = prefs[Keys.CUSTOM_ACCENT_ARGB] ?: 0xFF38BDF8,
        fontOption =
          prefs[Keys.FONT_OPTION]?.let { runCatching { AppFontOption.valueOf(it) }.getOrNull() }
            ?: AppFontOption.PLUS_JAKARTA_SANS,
        expressiveAnimations = prefs[Keys.EXPRESSIVE_ANIMATIONS] ?: true,
        preferredRegion =
          prefs[Keys.PREFERRED_REGION]?.let { runCatching { StoreRegion.valueOf(it) }.getOrNull() }
            ?: StoreRegion.US,
        showMysteryPlaceholders = prefs[Keys.SHOW_MYSTERY_PLACEHOLDERS] ?: true,
        autoRefreshOnLaunch = prefs[Keys.AUTO_REFRESH_ON_LAUNCH] ?: true,
        samplePreviewMode = prefs[Keys.SAMPLE_PREVIEW_MODE] ?: false,
        dealNotificationsEnabled = prefs[Keys.DEAL_NOTIFICATIONS_ENABLED] ?: false,
        hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false,
        checkForUpdatesOnStart = prefs[Keys.CHECK_FOR_UPDATES_ON_START] ?: true,
        ignoredUpdateVersion = prefs[Keys.IGNORED_UPDATE_VERSION]?.takeIf { it.isNotBlank() },
      )
    }

  suspend fun setThemeMode(mode: AppThemeMode) {
    context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setAccentPreset(preset: AccentPreset) {
    context.settingsDataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
  }

  suspend fun setCustomAccent(argb: Long) {
    context.settingsDataStore.edit {
      it[Keys.CUSTOM_ACCENT_ARGB] = argb
      it[Keys.ACCENT_PRESET] = AccentPreset.CUSTOM.name
    }
  }

  suspend fun setFontOption(font: AppFontOption) {
    context.settingsDataStore.edit { it[Keys.FONT_OPTION] = font.name }
  }

  suspend fun setExpressiveAnimations(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.EXPRESSIVE_ANIMATIONS] = enabled }
  }

  suspend fun setPreferredRegion(region: StoreRegion) {
    context.settingsDataStore.edit { it[Keys.PREFERRED_REGION] = region.name }
  }

  suspend fun setShowMysteryPlaceholders(show: Boolean) {
    context.settingsDataStore.edit { it[Keys.SHOW_MYSTERY_PLACEHOLDERS] = show }
  }

  suspend fun setAutoRefreshOnLaunch(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.AUTO_REFRESH_ON_LAUNCH] = enabled }
  }

  suspend fun setSamplePreviewMode(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.SAMPLE_PREVIEW_MODE] = enabled }
  }

  suspend fun setDealNotificationsEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.DEAL_NOTIFICATIONS_ENABLED] = enabled }
  }

  suspend fun setHasCompletedOnboarding(completed: Boolean) {
    context.settingsDataStore.edit { it[Keys.HAS_COMPLETED_ONBOARDING] = completed }
  }

  suspend fun setCheckForUpdatesOnStart(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.CHECK_FOR_UPDATES_ON_START] = enabled }
  }

  suspend fun setIgnoredUpdateVersion(version: String?) {
    context.settingsDataStore.edit { prefs ->
      val cleaned = version?.trim().orEmpty()
      if (cleaned.isEmpty()) {
        prefs.remove(Keys.IGNORED_UPDATE_VERSION)
      } else {
        prefs[Keys.IGNORED_UPDATE_VERSION] = cleaned
      }
    }
  }
}
