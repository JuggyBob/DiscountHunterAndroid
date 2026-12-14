package com.discounthunter.android.data.repository

import com.discounthunter.android.data.local.WishlistDao
import com.discounthunter.android.data.local.WishlistEntity
import com.discounthunter.android.domain.logic.DealSorter
import com.discounthunter.android.domain.model.PriceInfo
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreIdentifiers
import com.discounthunter.android.domain.model.StoreOffer
import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.domain.model.UnifiedGameDeal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class WishlistRepository(private val dao: WishlistDao) {

  private val mutationMutex = Mutex()

  val wishlistEntitiesFlow: Flow<List<WishlistEntity>> = dao.observeAll()

  val wishlistedIdsFlow: Flow<Map<String, Long>> =
    dao.observeAll().map { list -> list.associate { it.gameId to it.addedAtEpochMs } }

  suspend fun toggleWishlist(deal: UnifiedGameDeal): Boolean =
    mutationMutex.withLock {
      if (deal.isMysteryUnannounced) return@withLock false
      val existing = dao.getById(deal.id)
      if (existing != null) {
        dao.deleteById(deal.id)
        false
      } else {
        dao.upsert(deal.toEntity(System.currentTimeMillis()))
        true
      }
    }

  suspend fun removeById(gameId: String) =
    mutationMutex.withLock {
      dao.deleteById(gameId)
    }

  suspend fun removeAllReturningBackup(currentItems: List<WishlistEntity>): List<WishlistEntity> =
    mutationMutex.withLock {
      dao.deleteAll()
      currentItems
    }

  suspend fun restoreAll(items: List<WishlistEntity>) =
    mutationMutex.withLock {
      if (items.isNotEmpty()) {
        dao.upsertAll(items)
      }
    }

  suspend fun syncWithLiveDeals(liveDealsById: Map<String, UnifiedGameDeal>, currentEntities: List<WishlistEntity>) {
    mutationMutex.withLock {
      for (entity in currentEntities) {
        val live = liveDealsById[entity.gameId] ?: continue
        val updated = live.toEntity(entity.addedAtEpochMs)
        dao.upsert(updated)
      }
    }
  }

  suspend fun getWishlistCount(): Int = dao.getCount()

  fun mapEntitiesToDeals(
    entities: List<WishlistEntity>,
    liveDealsById: Map<String, UnifiedGameDeal>,
  ): List<UnifiedGameDeal> {
    val mapped =
      entities.mapIndexed { idx, entity ->
        val live = liveDealsById[entity.gameId]
        if (live != null) {
          live.copy(
            isWishlisted = true,
            wishlistAddedAtEpochMs = entity.addedAtEpochMs,
            stableOrderIndex = idx,
          )
        } else {
          entity.toUnifiedDeal(stableIndex = idx)
        }
      }
    return DealSorter.sort(mapped)
  }

  private fun UnifiedGameDeal.toEntity(addedAt: Long): WishlistEntity {
    val best = bestAvailableOffer
    val price = best?.price
    return WishlistEntity(
      gameId = id,
      title = canonicalTitle,
      editionNote = editionNote,
      coverImageUrl = coverImageUrl,
      coverSource = coverSource?.name,
      bestStoreId = best?.store?.name,
      bestPriceFormatted = price?.formattedFinal,
      bestOriginalFormatted = price?.formattedOriginal,
      bestCurrencyCode = price?.currencyCode,
      bestAmountMinor = price?.amountMinorUnits,
      bestDiscountPercent = price?.discountPercent ?: 0,
      isConfirmedFree = price?.isTemporaryFreePromotion == true,
      bestStorePageUrl = best?.storePageUrl,
      steamAppId = identifiers.steamAppId,
      epicNamespace = identifiers.epicNamespace,
      epicOfferId = identifiers.epicOfferId,
      epicSlug = identifiers.epicSlug,
      gogProductId = identifiers.gogProductId,
      gogSlug = identifiers.gogSlug,
      addedAtEpochMs = addedAt,
      lastUpdatedEpochMs = lastUpdatedEpochMs,
      isSampleData = isSampleData,
    )
  }

  private fun WishlistEntity.toUnifiedDeal(stableIndex: Int): UnifiedGameDeal {
    val bestStore = bestStoreId?.let { runCatching { StoreId.valueOf(it) }.getOrNull() }
    val coverSrc = coverSource?.let { runCatching { StoreId.valueOf(it) }.getOrNull() }
    val derivedOriginalMinor =
      if (bestAmountMinor != null) {
        when {
          bestDiscountPercent in 1..99 && bestAmountMinor > 0L ->
            ((bestAmountMinor * 100L) / (100 - bestDiscountPercent)).coerceAtLeast(bestAmountMinor + 1L)
          (isConfirmedFree || bestDiscountPercent >= 100) && !bestOriginalFormatted.isNullOrBlank() ->
            maxOf(100L, bestAmountMinor + 1L)
          !bestOriginalFormatted.isNullOrBlank() && bestDiscountPercent > 0 ->
            bestAmountMinor + 1L
          else -> null
        }
      } else null
    val cachedPrice =
      if (bestPriceFormatted != null && bestCurrencyCode != null && bestAmountMinor != null) {
        PriceInfo(
          amountMinorUnits = bestAmountMinor,
          originalAmountMinorUnits = derivedOriginalMinor,
          currencyCode = bestCurrencyCode,
          formattedFinal = bestPriceFormatted,
          formattedOriginal = bestOriginalFormatted,
          discountPercent = bestDiscountPercent,
          isConfirmedFree = isConfirmedFree,
          regionCode = "",
        )
      } else null

    val cachedBestOffer =
      if (bestStore != null) {
        StoreOffer(
          store = bestStore,
          storeItemId =
            when (bestStore) {
              StoreId.STEAM -> steamAppId ?: gameId
              StoreId.EPIC -> epicOfferId ?: gameId
              StoreId.GOG -> gogProductId ?: gameId
            },
          storeSlug = if (bestStore == StoreId.EPIC) epicSlug else if (bestStore == StoreId.GOG) gogSlug else null,
          epicNamespace = epicNamespace,
          title = title,
          editionNote = editionNote,
          coverImageUrl = coverImageUrl,
          price = cachedPrice,
          storePageUrl = bestStorePageUrl,
          isSampleData = isSampleData,
          fetchedAtEpochMs = lastUpdatedEpochMs,
        )
      } else null

    val offerStates =
      StoreId.entries.associateWith { store ->
        if (store == bestStore && cachedBestOffer != null && cachedPrice != null) {
          StoreOfferState.Available(cachedBestOffer)
        } else {
          StoreOfferState.Unavailable(store, "Refresh to check current price")
        }
      }

    return UnifiedGameDeal(
      id = gameId,
      canonicalTitle = title,
      editionNote = editionNote,
      coverImageUrl = coverImageUrl,
      coverSource = coverSrc,
      identifiers =
        StoreIdentifiers(
          steamAppId = steamAppId,
          epicNamespace = epicNamespace,
          epicOfferId = epicOfferId,
          epicSlug = epicSlug,
          gogProductId = gogProductId,
          gogSlug = gogSlug,
        ),
      storeOffers = offerStates,
      bestAvailableOffer = cachedBestOffer,
      isFreeOffer = isConfirmedFree,
      lastUpdatedEpochMs = lastUpdatedEpochMs,
      isSampleData = isSampleData,
      isStaleCache = cachedBestOffer != null,
      isWishlisted = true,
      wishlistAddedAtEpochMs = addedAtEpochMs,
      stableOrderIndex = stableIndex,
    )
  }
}
