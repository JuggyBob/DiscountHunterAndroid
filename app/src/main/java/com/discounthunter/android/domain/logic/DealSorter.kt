package com.discounthunter.android.domain.logic

import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.domain.model.UnifiedGameDeal

enum class DealSortOption(val label: String) {
  DEFAULT("Recommended"),
  NAME_ASC("Name (A–Z)"),
  PRICE_DESC("Price: High to Low"),
  PRICE_ASC("Price: Low to High"),
}

/**
 * Enforces deterministic Deals & Search ordering and shared multi-store filtering:
 * 1. Wishlist status is ALWAYS the highest-priority sort key under every sort option
 *    (even when a wishlisted deal is paid and a non-wishlisted deal is free).
 * 2. On Deals:
 *    - DEFAULT: Free non-wishlisted deals before paid non-wishlisted deals, then stable index.
 *    - NAME_ASC / PRICE_DESC / PRICE_ASC: Sorted within wishlisted & non-wishlisted groups.
 * 3. On Search:
 *    - DEFAULT: Wishlisted matching results pinned at top (most recently wishlisted first,
 *      then relevance order), followed by non-wishlisted matching results in exact search relevance order.
 *    - NAME_ASC / PRICE_DESC / PRICE_ASC: Wishlisted matching results pinned at top, then sorted.
 */
object DealSorter {

  fun filterByStoresAndFree(
    deals: List<UnifiedGameDeal>,
    selectedStores: Set<StoreId>,
    freeOnly: Boolean,
  ): List<UnifiedGameDeal> {
    if (selectedStores.isEmpty()) return emptyList()
    return deals.filter { deal ->
      selectedStores.any { store ->
        val offer = (deal.storeOffers[store] as? StoreOfferState.Available)?.offer
        offer != null && (!freeOnly || offer.price?.isTemporaryFreePromotion == true)
      }
    }
  }

  fun sort(
    deals: List<UnifiedGameDeal>,
    option: DealSortOption = DealSortOption.DEFAULT,
  ): List<UnifiedGameDeal> {
    val comparator =
      when (option) {
        DealSortOption.DEFAULT ->
          compareByDescending<UnifiedGameDeal> { it.isWishlisted }
            .thenByDescending { it.isFreeOffer }
            .thenBy { it.isMysteryUnannounced }
            .thenBy { it.stableOrderIndex }
            .thenBy { it.id }

        DealSortOption.NAME_ASC ->
          compareByDescending<UnifiedGameDeal> { it.isWishlisted }
            .thenBy { it.isMysteryUnannounced }
            .thenBy { it.canonicalTitle.lowercase() }
            .thenBy { it.editionNote?.lowercase().orEmpty() }
            .thenBy { it.id }

        DealSortOption.PRICE_DESC ->
          compareByDescending<UnifiedGameDeal> { it.isWishlisted }
            .thenBy { it.isMysteryUnannounced || it.bestAvailableOffer?.price == null }
            .thenByDescending { it.bestAvailableOffer?.price?.amountMinorUnits ?: -1L }
            .thenBy { it.canonicalTitle.lowercase() }
            .thenBy { it.id }

        DealSortOption.PRICE_ASC ->
          compareByDescending<UnifiedGameDeal> { it.isWishlisted }
            .thenBy { it.isMysteryUnannounced || it.bestAvailableOffer?.price == null }
            .thenBy { it.bestAvailableOffer?.price?.amountMinorUnits ?: Long.MAX_VALUE }
            .thenBy { it.canonicalTitle.lowercase() }
            .thenBy { it.id }
      }
    return deals.sortedWith(comparator)
  }

  fun sortSearchResults(
    deals: List<UnifiedGameDeal>,
    option: DealSortOption = DealSortOption.DEFAULT,
  ): List<UnifiedGameDeal> {
    val indexed = deals.withIndex().toList()
    val comparator =
      when (option) {
        DealSortOption.DEFAULT ->
          compareByDescending<IndexedValue<UnifiedGameDeal>> { it.value.isWishlisted }
            .thenByDescending {
              if (it.value.isWishlisted) it.value.wishlistAddedAtEpochMs ?: 0L else 0L
            }
            .thenBy { it.index }

        DealSortOption.NAME_ASC ->
          compareByDescending<IndexedValue<UnifiedGameDeal>> { it.value.isWishlisted }
            .thenBy { it.value.isMysteryUnannounced }
            .thenBy { it.value.canonicalTitle.lowercase() }
            .thenBy { it.value.editionNote?.lowercase().orEmpty() }
            .thenBy { it.index }

        DealSortOption.PRICE_DESC ->
          compareByDescending<IndexedValue<UnifiedGameDeal>> { it.value.isWishlisted }
            .thenBy { it.value.isMysteryUnannounced || it.value.bestAvailableOffer?.price == null }
            .thenByDescending { it.value.bestAvailableOffer?.price?.amountMinorUnits ?: -1L }
            .thenBy { it.value.canonicalTitle.lowercase() }
            .thenBy { it.index }

        DealSortOption.PRICE_ASC ->
          compareByDescending<IndexedValue<UnifiedGameDeal>> { it.value.isWishlisted }
            .thenBy { it.value.isMysteryUnannounced || it.value.bestAvailableOffer?.price == null }
            .thenBy { it.value.bestAvailableOffer?.price?.amountMinorUnits ?: Long.MAX_VALUE }
            .thenBy { it.value.canonicalTitle.lowercase() }
            .thenBy { it.index }
      }
    return indexed.sortedWith(comparator).map { it.value }
  }
}
