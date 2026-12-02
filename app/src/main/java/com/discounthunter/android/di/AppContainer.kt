package com.discounthunter.android.di

import android.content.Context
import com.discounthunter.android.data.local.AppDatabase
import com.discounthunter.android.data.local.UserSettingsRepository
import com.discounthunter.android.data.remote.NetworkHelper
import com.discounthunter.android.data.remote.epic.EpicDataSource
import com.discounthunter.android.data.remote.gog.GogDataSource
import com.discounthunter.android.data.remote.steam.SteamDataSource
import com.discounthunter.android.data.remote.update.GitHubUpdateService
import com.discounthunter.android.data.repository.DealsRepository
import com.discounthunter.android.data.repository.WishlistRepository

class AppContainer(context: Context) {
  private val appContext = context.applicationContext

  val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
  val userSettingsRepository: UserSettingsRepository by lazy { UserSettingsRepository(appContext) }
  val networkHelper: NetworkHelper by lazy { NetworkHelper(appContext) }

  private val steamDataSource: SteamDataSource by lazy { SteamDataSource(networkHelper) }
  private val epicDataSource: EpicDataSource by lazy { EpicDataSource(networkHelper) }
  private val gogDataSource: GogDataSource by lazy { GogDataSource(networkHelper) }

  val dealsRepository: DealsRepository by lazy {
    DealsRepository(
      steamDataSource = steamDataSource,
      epicDataSource = epicDataSource,
      gogDataSource = gogDataSource,
      storeCacheDao = database.storeCacheDao(),
      networkHelper = networkHelper,
    )
  }

  val wishlistRepository: WishlistRepository by lazy {
    WishlistRepository(database.wishlistDao())
  }

  val gitHubUpdateService: GitHubUpdateService by lazy {
    GitHubUpdateService(networkHelper)
  }
}
