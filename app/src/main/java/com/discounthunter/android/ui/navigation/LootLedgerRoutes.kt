package com.discounthunter.android.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface AppRoute {
  @Serializable data object Deals : AppRoute

  @Serializable data object Wishlist : AppRoute

  @Serializable data object Search : AppRoute

  @Serializable data object Settings : AppRoute

  @Serializable data object SettingsAppearance : AppRoute

  @Serializable data object SettingsPreferences : AppRoute

  @Serializable data object SettingsSupport : AppRoute

  @Serializable data object SettingsAbout : AppRoute

  @Serializable data object SettingsDiagnostics : AppRoute

  @Serializable
  data class GameDetails(
    val gameId: String,
    val fallbackTitle: String,
  ) : AppRoute
}
