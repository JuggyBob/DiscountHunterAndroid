package com.discounthunter.android.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.discounthunter.android.DiscountHunterApplication
import com.discounthunter.android.domain.logic.DealNotificationEvaluator
import com.discounthunter.android.domain.logic.GameMatcher
import kotlinx.coroutines.flow.first

/**
 * Periodic WorkManager task that checks live store deals and wishlisted titles
 * for eligible sales or temporary giveaways.
 */
class DealAlertWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    val container = (applicationContext as? DiscountHunterApplication)?.container ?: return Result.success()
    val settings = container.userSettingsRepository.settingsFlow.first()
    if (!settings.dealNotificationsEnabled || settings.samplePreviewMode) {
      return Result.success()
    }
    if (!DealNotificationHelper.hasPostPermission(applicationContext)) {
      return Result.success()
    }

    return try {
      val wishlistedIds = container.wishlistRepository.wishlistedIdsFlow.first()
      val wishlistedEntities = container.wishlistRepository.wishlistEntitiesFlow.first()

      val snapshot =
        container.dealsRepository.fetchAllDeals(
          region = settings.preferredRegion,
          useSampleMode = false,
          wishlistedIds = wishlistedIds,
          existingOrderIndex = emptyMap(),
        )
      if (snapshot.isSampleData) {
        return Result.success()
      }

      // Check a bounded number of wishlisted Steam items not already in the featured deals list
      val existingIds = snapshot.deals.mapTo(mutableSetOf()) { it.id }
      val missingSteamIds =
        wishlistedEntities
          .filter { it.gameId !in existingIds && !it.steamAppId.isNullOrBlank() }
          .mapNotNull { it.steamAppId }

      val extraDeals =
        if (missingSteamIds.isNotEmpty()) {
          val extraOffers =
            container.dealsRepository.fetchLiveWishlistSteamOffers(
              steamAppIds = missingSteamIds,
              region = settings.preferredRegion,
            )
          GameMatcher.groupOffers(
            offers = extraOffers,
            wishlistedIds = wishlistedIds,
          )
        } else {
          emptyList()
        }

      val historyStore = DealAlertHistoryStore(applicationContext)
      val seenKeys = historyStore.getSeenKeys()
      val candidates =
        DealNotificationEvaluator.evaluate(
          deals = snapshot.deals + extraDeals,
          wishlistedIds = wishlistedIds.keys,
          alreadyAlertedKeys = seenKeys,
          nowEpochMs = System.currentTimeMillis(),
        )

      val sentKeys = mutableListOf<String>()
      for (candidate in candidates.take(MAX_NOTIFICATIONS_PER_RUN)) {
        if (DealNotificationHelper.postAlert(applicationContext, candidate)) {
          sentKeys += candidate.dedupeKey
        }
      }
      historyStore.markKeysSent(sentKeys)
      Result.success()
    } catch (_: Exception) {
      Result.retry()
    }
  }

  companion object {
    private const val MAX_NOTIFICATIONS_PER_RUN = 4
  }
}
