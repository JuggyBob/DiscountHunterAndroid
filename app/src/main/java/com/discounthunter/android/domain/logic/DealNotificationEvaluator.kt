package com.discounthunter.android.domain.logic

import com.discounthunter.android.domain.model.OfferFreeType
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreOffer
import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.domain.model.UnifiedGameDeal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class DealAlertType {
  WISHLIST_SALE,
  TEMPORARY_GIVEAWAY,
}

data class DealAlertCandidate(
  val dedupeKey: String,
  val type: DealAlertType,
  val gameId: String,
  val gameTitle: String,
  val store: StoreId,
  val title: String,
  val body: String,
)

/**
 * Evaluates verified live deals against notification rules without emojis:
 * 1. Paid games becoming temporarily free on Epic Games Store, Steam, or GOG.
 * 2. Wishlisted games going on verified sale (must include game name and discount %).
 *
 * Strictly excludes demos, F2P/permanently free titles, free weekends, mystery slots,
 * future unstarted offers, expired offers, and sample data.
 */
object DealNotificationEvaluator {

  fun evaluate(
    deals: List<UnifiedGameDeal>,
    wishlistedIds: Set<String>,
    alreadyAlertedKeys: Set<String>,
    nowEpochMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): List<DealAlertCandidate> {
    val candidates = mutableListOf<DealAlertCandidate>()

    for (deal in deals) {
      if (deal.isSampleData || deal.isMysteryUnannounced || deal.isScheduledUpcoming) continue

      val activeOffers = collectActiveOffers(deal, nowEpochMs)
      if (activeOffers.isEmpty()) continue

      // 1. Check temporary 100%-free giveaways of paid games across Epic, Steam, and GOG
      val giveawayOffer =
        activeOffers.firstOrNull { offer ->
          val price = offer.price ?: return@firstOrNull false
          price.freeType == OfferFreeType.TEMPORARY_GIVEAWAY &&
            price.isConfirmedFree &&
            price.amountMinorUnits == 0L &&
            price.discountPercent == 100 &&
            (offer.store == StoreId.EPIC || (price.originalAmountMinorUnits ?: 0L) > 0L)
        }

      if (giveawayOffer != null) {
        val price = giveawayOffer.price!!
        val dedupeKey =
          "giveaway|${deal.id}|${giveawayOffer.store.name}|${giveawayOffer.offerWindowStartEpochMs ?: "active"}"
        if (dedupeKey !in alreadyAlertedKeys) {
          val wasPart = price.formattedOriginal?.let { " (was $it)" }.orEmpty()
          val endPart =
            giveawayOffer.offerWindowEndEpochMs?.let { endMs ->
              " Ends ${formatLocalEnd(endMs, zoneId)}."
            }.orEmpty()
          candidates +=
            DealAlertCandidate(
              dedupeKey = dedupeKey,
              type = DealAlertType.TEMPORARY_GIVEAWAY,
              gameId = deal.id,
              gameTitle = deal.canonicalTitle,
              store = giveawayOffer.store,
              title = "Free on ${giveawayOffer.store.displayName}: ${deal.canonicalTitle}",
              body = "Temporarily free$wasPart.$endPart".trim(),
            )
        }
        continue
      }

      // 2. Check wishlisted game going on a verified paid sale
      if (deal.id in wishlistedIds) {
        val discountedOffers =
          activeOffers.filter { offer ->
            val p = offer.price ?: return@filter false
            !p.isPermanentlyFreeOrDemo &&
              p.freeType == OfferFreeType.NONE &&
              p.isDiscounted &&
              p.discountPercent in 1..99 &&
              p.amountMinorUnits > 0L
          }
        val bestDiscounted = PriceComparator.pickBestOffer(discountedOffers).bestOffer ?: continue
        val price = bestDiscounted.price ?: continue
        val dedupeKey =
          "wishlist|${deal.id}|${bestDiscounted.store.name}|${price.discountPercent}|${price.amountMinorUnits}|${bestDiscounted.offerWindowStartEpochMs ?: bestDiscounted.offerWindowEndEpochMs ?: "active"}"
        if (dedupeKey !in alreadyAlertedKeys) {
          val wasPart = price.formattedOriginal?.let { " (was $it)" }.orEmpty()
          candidates +=
            DealAlertCandidate(
              dedupeKey = dedupeKey,
              type = DealAlertType.WISHLIST_SALE,
              gameId = deal.id,
              gameTitle = deal.canonicalTitle,
              store = bestDiscounted.store,
              title = "Wishlist Sale: ${deal.canonicalTitle} (-${price.discountPercent}%)",
              body = "Now ${price.formattedFinal} on ${bestDiscounted.store.displayName}$wasPart.",
            )
        }
      }
    }

    return candidates
  }

  private fun collectActiveOffers(deal: UnifiedGameDeal, nowEpochMs: Long): List<StoreOffer> {
    val fromMap =
      deal.storeOffers.values
        .filterIsInstance<StoreOfferState.Available>()
        .map { it.offer }
    val pool = fromMap.ifEmpty { listOfNotNull(deal.bestAvailableOffer) }
    return pool.filter { offer ->
      if (offer.isSampleData || offer.isMysteryUnannounced || offer.isScheduledUpcoming) return@filter false
      val startMs = offer.offerWindowStartEpochMs
      val endMs = offer.offerWindowEndEpochMs
      if (startMs != null && startMs > nowEpochMs) return@filter false
      if (endMs != null && endMs <= nowEpochMs) return@filter false
      true
    }
  }

  private fun formatLocalEnd(endMs: Long, zoneId: ZoneId): String {
    val fmt = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.getDefault())
    return Instant.ofEpochMilli(endMs).atZone(zoneId).format(fmt)
  }
}
