package com.discounthunter.android.domain.logic

import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreIdentifiers
import com.discounthunter.android.domain.model.StoreOffer
import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.domain.model.UnifiedGameDeal

/**
 * Matches offers across Steam, Epic Games Store, and GOG conservatively.
 *
 * Rules:
 * - Never merges games solely on loose substring similarity.
 * - Keeps distinct editions (e.g. "Deluxe Edition", "GOTY Edition") separate unless both match.
 * - Keeps DLC, Soundtrack, and Artbook listings separate from base games.
 * - Tracks per-store identifiers so GameDetails queries only verified matched store entries.
 */
object GameMatcher {

  private val editionKeywords =
    listOf(
      "game of the year",
      "goty",
      "definitive edition",
      "complete edition",
      "ultimate edition",
      "deluxe edition",
      "gold edition",
      "collector's edition",
      "collectors edition",
      "director's cut",
      "directors cut",
      "enhanced edition",
      "special edition",
      "anniversary edition",
      "premium edition",
      "legendary edition",
      "commander edition",
      "emperor edition",
      "imperial edition",
      "royal edition",
    )

  private val nonBaseSuffixKeywords =
    listOf(
      "soundtrack",
      "ost",
      "artbook",
      "art book",
      "season pass",
      "expansion pass",
      "dlc",
      "upgrade pack",
      "starter pack",
      "demo",
      "prologue",
    )

  data class MatchKey(
    val normalizedBaseTitle: String,
    val editionTag: String?,
    val nonBaseTag: String?,
  ) {
    fun toCanonicalId(): String {
      val base = normalizedBaseTitle.ifBlank { "unknown" }
      val ed = editionTag?.replace(" ", "_") ?: "std"
      val nb = nonBaseTag?.replace(" ", "_") ?: "base"
      return "match:${base}__${ed}__${nb}"
    }
  }

  fun computeMatchKey(rawTitle: String, explicitEdition: String? = null): MatchKey {
    var cleaned =
      rawTitle
        .lowercase()
        .replace("™", "")
        .replace("®", "")
        .replace("©", "")
        .replace("&", " and ")
        .replace("–", "-")
        .replace("—", "-")
        .trim()

    val foundNonBase =
      nonBaseSuffixKeywords.firstOrNull { kw ->
        Regex("""\b${Regex.escape(kw)}\b""").containsMatchIn(cleaned)
      }

    var foundEdition = explicitEdition?.lowercase()?.trim()?.takeIf { it.isNotEmpty() }
    if (foundEdition == null) {
      foundEdition =
        editionKeywords.firstOrNull { kw ->
          Regex("""\b${Regex.escape(kw)}\b""").containsMatchIn(cleaned)
        }
    }

    if (foundEdition != null) {
      cleaned = cleaned.replace(Regex("""\b${Regex.escape(foundEdition)}\b"""), " ")
    }

    // Normalize punctuation and articles carefully without collapsing distinct sequels like "2" vs "3"
    val normalizedBase =
      cleaned
        .replace(Regex("""[:\-–—|/]"""), " ")
        .replace(Regex("""[^\p{L}\p{N}\s]"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()

    return MatchKey(
      normalizedBaseTitle = normalizedBase,
      editionTag = foundEdition,
      nonBaseTag = foundNonBase,
    )
  }

  /**
   * Groups raw store offers into unified deals while preserving unmatched or ambiguous items separately.
   */
  fun groupOffers(
    offers: List<StoreOffer>,
    storeErrors: Map<StoreId, StoreOfferState.Failed> = emptyMap(),
    wishlistedIds: Map<String, Long> = emptyMap(),
    existingOrderIndex: Map<String, Int> = emptyMap(),
  ): List<UnifiedGameDeal> {
    val buckets = linkedMapOf<String, MutableMap<StoreId, StoreOffer>>()
    val mysteryOffers = mutableListOf<StoreOffer>()

    for (offer in offers) {
      if (offer.isMysteryUnannounced) {
        mysteryOffers += offer
        continue
      }
      val key = computeMatchKey(offer.title, offer.editionNote)
      // For very short titles (< 3 chars), require store-specific ID so unrelated short codes never merge
      val bucketId =
        if (key.normalizedBaseTitle.length < 3) {
          "${offer.store.name.lowercase()}:${offer.storeItemId}"
        } else {
          key.toCanonicalId()
        }

      val storeMap = buckets.getOrPut(bucketId) { linkedMapOf() }
      val existingForStore = storeMap[offer.store]
      if (existingForStore == null || isBetterOfferWithinStore(offer, existingForStore)) {
        storeMap[offer.store] = offer
      }
    }

    val deals = mutableListOf<UnifiedGameDeal>()
    var autoIndex = 0

    for ((bucketId, storeMap) in buckets) {
      val orderedOffers = storeMap.values.toList()
      val primaryOffer =
        orderedOffers.firstOrNull { it.coverImageUrl != null } ?: orderedOffers.first()
      val identifiers =
        StoreIdentifiers(
          steamAppId = storeMap[StoreId.STEAM]?.storeItemId,
          epicNamespace = storeMap[StoreId.EPIC]?.epicNamespace,
          epicOfferId = storeMap[StoreId.EPIC]?.storeItemId,
          epicSlug = storeMap[StoreId.EPIC]?.storeSlug,
          gogProductId = storeMap[StoreId.GOG]?.storeItemId,
          gogSlug = storeMap[StoreId.GOG]?.storeSlug,
        )

      val fullStoreStates = buildStoreOfferMap(storeMap, storeErrors)
      val bestResult = PriceComparator.pickBestOffer(orderedOffers)
      val bestOffer = bestResult.bestOffer
      val isFree = bestOffer?.price?.isTemporaryFreePromotion == true
      val isUpcoming = orderedOffers.all { it.isScheduledUpcoming }
      val coverOffer =
        storeMap[StoreId.STEAM]?.takeIf { !it.coverImageUrl.isNullOrBlank() }
          ?: storeMap[StoreId.EPIC]?.takeIf { !it.coverImageUrl.isNullOrBlank() }
          ?: storeMap[StoreId.GOG]?.takeIf { !it.coverImageUrl.isNullOrBlank() }

      val wishlistedAt = wishlistedIds[bucketId]
      val stableIdx = existingOrderIndex[bucketId] ?: autoIndex++

      deals +=
        UnifiedGameDeal(
          id = bucketId,
          canonicalTitle = primaryOffer.title,
          editionNote = primaryOffer.editionNote,
          coverImageUrl = coverOffer?.coverImageUrl,
          coverSource = coverOffer?.store,
          identifiers = identifiers,
          storeOffers = fullStoreStates,
          bestAvailableOffer = bestOffer,
          hasCurrencyMismatch = bestResult.hasCurrencyMismatch,
          isFreeOffer = isFree,
          isScheduledUpcoming = isUpcoming,
          isMysteryUnannounced = false,
          offerStartEpochMs = orderedOffers.mapNotNull { it.offerWindowStartEpochMs }.minOrNull(),
          offerEndEpochMs = orderedOffers.mapNotNull { it.offerWindowEndEpochMs }.maxOrNull(),
          lastUpdatedEpochMs = orderedOffers.maxOfOrNull { it.fetchedAtEpochMs } ?: System.currentTimeMillis(),
          isSampleData = orderedOffers.any { it.isSampleData },
          isWishlisted = wishlistedAt != null,
          wishlistAddedAtEpochMs = wishlistedAt,
          stableOrderIndex = stableIdx,
        )
    }

    // Keep each unannounced Epic mystery slot distinct by storeItemId + window
    for (mystery in mysteryOffers) {
      val id = "mystery:${mystery.store.name.lowercase()}:${mystery.storeItemId}"
      val stateMap =
        buildStoreOfferMap(mapOf(mystery.store to mystery), storeErrors)
      deals +=
        UnifiedGameDeal(
          id = id,
          canonicalTitle = mystery.title,
          editionNote = mystery.editionNote,
          coverImageUrl = mystery.coverImageUrl,
          coverSource = mystery.store,
          identifiers =
            StoreIdentifiers(
              epicNamespace = mystery.epicNamespace,
              epicOfferId = mystery.storeItemId,
              epicSlug = mystery.storeSlug,
            ),
          storeOffers = stateMap,
          bestAvailableOffer = mystery,
          isFreeOffer = true,
          isScheduledUpcoming = mystery.isScheduledUpcoming,
          isMysteryUnannounced = true,
          offerStartEpochMs = mystery.offerWindowStartEpochMs,
          offerEndEpochMs = mystery.offerWindowEndEpochMs,
          lastUpdatedEpochMs = mystery.fetchedAtEpochMs,
          isSampleData = mystery.isSampleData,
          isWishlisted = false,
          stableOrderIndex = existingOrderIndex[id] ?: autoIndex++,
        )
    }

    return deals
  }

  private fun isBetterOfferWithinStore(candidate: StoreOffer, existing: StoreOffer): Boolean {
    val cTempFree = candidate.price?.isTemporaryFreePromotion == true
    val eTempFree = existing.price?.isTemporaryFreePromotion == true
    if (cTempFree != eTempFree) return cTempFree

    if (candidate.isScheduledUpcoming != existing.isScheduledUpcoming) {
      return !candidate.isScheduledUpcoming
    }

    val cPrice = candidate.price
    val ePrice = existing.price
    if (cPrice != null && ePrice == null) return true
    if (cPrice == null && ePrice != null) return false
    if (cPrice != null && ePrice != null && cPrice.currencyCode == ePrice.currencyCode) {
      if (cPrice.amountMinorUnits != ePrice.amountMinorUnits) {
        return cPrice.amountMinorUnits < ePrice.amountMinorUnits
      }
      if (cPrice.discountPercent != ePrice.discountPercent) {
        return cPrice.discountPercent > ePrice.discountPercent
      }
    }
    if ((candidate.offerWindowEndEpochMs != null) != (existing.offerWindowEndEpochMs != null)) {
      return candidate.offerWindowEndEpochMs != null
    }
    return !candidate.storePageUrl.isNullOrBlank() && existing.storePageUrl.isNullOrBlank()
  }

  private fun buildStoreOfferMap(
    present: Map<StoreId, StoreOffer>,
    storeErrors: Map<StoreId, StoreOfferState.Failed>,
  ): Map<StoreId, StoreOfferState> {
    return StoreId.entries.associateWith { store ->
      val offer = present[store]
      if (offer != null) {
        StoreOfferState.Available(offer)
      } else {
        storeErrors[store]
          ?: StoreOfferState.Unavailable(
            store = store,
            reason = "No matching offer found on ${store.displayName}",
          )
      }
    }
  }
}
