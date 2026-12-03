package com.discounthunter.android.domain.model

import java.time.LocalDate

enum class StoreId(
  val displayName: String,
  val shortName: String,
) {
  STEAM(displayName = "Steam", shortName = "Steam"),
  EPIC(displayName = "Epic Games Store", shortName = "Epic"),
  GOG(displayName = "GOG", shortName = "GOG"),
}

enum class StoreRegion(
  val countryCode: String,
  val currencyCode: String,
  val epicLocale: String,
  val gogLocale: String,
  val steamLanguage: String,
  val displayLabel: String,
) {
  US("US", "USD", "en-US", "en-US", "english", "United States (USD)"),
  GB("GB", "GBP", "en-GB", "en-US", "english", "United Kingdom (GBP)"),
  DE("DE", "EUR", "en-US", "en-US", "english", "Eurozone / Germany (EUR)"),
  PL("PL", "PLN", "en-US", "en-US", "english", "Poland (PLN)"),
  CA("CA", "CAD", "en-US", "en-US", "english", "Canada (CAD)"),
  AU("AU", "AUD", "en-US", "en-US", "english", "Australia (AUD)"),
  JP("JP", "JPY", "en-US", "en-US", "english", "Japan (JPY)"),
  BR("BR", "BRL", "en-US", "en-US", "english", "Brazil (BRL)"),
}

enum class OfferFreeType {
  NONE,
  TEMPORARY_GIVEAWAY,
  FREE_WEEKEND_OR_TRIAL,
  PERMANENTLY_FREE_OR_F2P,
  DEMO_OR_TRIAL,
}

data class PriceInfo(
  val amountMinorUnits: Long,
  val originalAmountMinorUnits: Long?,
  val currencyCode: String,
  val formattedFinal: String,
  val formattedOriginal: String?,
  val discountPercent: Int,
  val isConfirmedFree: Boolean,
  val regionCode: String,
  val freeType: OfferFreeType =
    if (isConfirmedFree) OfferFreeType.TEMPORARY_GIVEAWAY else OfferFreeType.NONE,
) {
  val isDiscounted: Boolean
    get() = discountPercent > 0 && originalAmountMinorUnits != null && originalAmountMinorUnits > amountMinorUnits

  val isTemporaryFreePromotion: Boolean
    get() = freeType == OfferFreeType.TEMPORARY_GIVEAWAY || freeType == OfferFreeType.FREE_WEEKEND_OR_TRIAL

  val isPermanentlyFreeOrDemo: Boolean
    get() = freeType == OfferFreeType.PERMANENTLY_FREE_OR_F2P || freeType == OfferFreeType.DEMO_OR_TRIAL
}

data class StoreOffer(
  val store: StoreId,
  val storeItemId: String,
  val storeSlug: String? = null,
  val epicNamespace: String? = null,
  val title: String,
  val editionNote: String? = null,
  val coverImageUrl: String? = null,
  val price: PriceInfo?,
  val storePageUrl: String?,
  val offerWindowStartEpochMs: Long? = null,
  val offerWindowEndEpochMs: Long? = null,
  val isScheduledUpcoming: Boolean = false,
  val isMysteryUnannounced: Boolean = false,
  val isSampleData: Boolean = false,
  val fetchedAtEpochMs: Long = System.currentTimeMillis(),
)

sealed interface StoreOfferState {
  data class Available(val offer: StoreOffer) : StoreOfferState

  data class Unavailable(val store: StoreId, val reason: String) : StoreOfferState

  data class Failed(
    val store: StoreId,
    val message: String,
    val isRateLimited: Boolean = false,
  ) : StoreOfferState

  data class Loading(val store: StoreId) : StoreOfferState
}

data class SourcedValue<T>(
  val value: T,
  val source: StoreId,
)

data class MediaScreenshot(
  val thumbnailUrl: String,
  val fullUrl: String,
  val source: StoreId,
)

data class MediaTrailer(
  val title: String,
  val thumbnailUrl: String?,
  val streamUrl: String,
  val source: StoreId,
  val isHls: Boolean = false,
)

data class RequirementEntry(
  val label: String?,
  val value: String,
)

data class SystemRequirements(
  val minimum: String?,
  val recommended: String?,
  val source: StoreId,
  val minimumEntries: List<RequirementEntry> = emptyList(),
  val recommendedEntries: List<RequirementEntry> = emptyList(),
)

data class StoreIdentifiers(
  val steamAppId: String? = null,
  val epicNamespace: String? = null,
  val epicOfferId: String? = null,
  val epicSlug: String? = null,
  val gogProductId: String? = null,
  val gogSlug: String? = null,
)

data class UnifiedGameDeal(
  val id: String,
  val canonicalTitle: String,
  val editionNote: String? = null,
  val coverImageUrl: String?,
  val coverSource: StoreId?,
  val identifiers: StoreIdentifiers,
  val storeOffers: Map<StoreId, StoreOfferState>,
  val bestAvailableOffer: StoreOffer?,
  val hasCurrencyMismatch: Boolean = false,
  val isFreeOffer: Boolean,
  val isScheduledUpcoming: Boolean = false,
  val isMysteryUnannounced: Boolean = false,
  val offerStartEpochMs: Long? = null,
  val offerEndEpochMs: Long? = null,
  val lastUpdatedEpochMs: Long,
  val isSampleData: Boolean = false,
  val isStaleCache: Boolean = false,
  val isWishlisted: Boolean = false,
  val wishlistAddedAtEpochMs: Long? = null,
  val stableOrderIndex: Int = 0,
) {
  val freeType: OfferFreeType
    get() = bestAvailableOffer?.price?.freeType ?: OfferFreeType.NONE

  fun bestPriceDisplay(): String {
    if (isMysteryUnannounced) return "Not announced yet"
    val offer = bestAvailableOffer ?: return "Price unavailable"
    val price = offer.price ?: return "Price unavailable"
    return when {
      price.freeType == OfferFreeType.DEMO_OR_TRIAL -> "Demo"
      price.freeType == OfferFreeType.PERMANENTLY_FREE_OR_F2P -> "Free to Play"
      price.freeType == OfferFreeType.FREE_WEEKEND_OR_TRIAL -> "Free Weekend"
      price.isConfirmedFree -> "Free"
      else -> price.formattedFinal
    }
  }
}

data class GameDetails(
  val gameId: String,
  val title: String,
  val editionNote: String? = null,
  val coverUrl: String?,
  val coverSource: StoreId?,
  val identifiers: StoreIdentifiers,
  val description: SourcedValue<String>? = null,
  val genres: SourcedValue<List<String>>? = null,
  val developers: SourcedValue<List<String>>? = null,
  val publishers: SourcedValue<List<String>>? = null,
  val releaseDate: SourcedValue<String>? = null,
  val platforms: SourcedValue<List<String>>? = null,
  val systemRequirements: SystemRequirements? = null,
  val trailers: List<MediaTrailer> = emptyList(),
  val screenshots: List<MediaScreenshot> = emptyList(),
  val storeOffers: Map<StoreId, StoreOfferState> = emptyMap(),
  val bestOffer: StoreOffer? = null,
  val hasCurrencyMismatch: Boolean = false,
  val lastUpdatedEpochMs: Long = System.currentTimeMillis(),
  val isSampleData: Boolean = false,
  val isLoadingDetails: Boolean = false,
  val isWishlisted: Boolean = false,
  val detailsErrors: Map<StoreId, String> = emptyMap(),
)

sealed interface StoreSyncStatus {
  data object Idle : StoreSyncStatus

  data object Loading : StoreSyncStatus

  data class Loaded(val offerCount: Int, val lastUpdatedEpochMs: Long) : StoreSyncStatus

  data class Partial(val offerCount: Int, val lastUpdatedEpochMs: Long, val reason: String) :
    StoreSyncStatus

  data class Stale(val offerCount: Int, val lastUpdatedEpochMs: Long, val reason: String) : StoreSyncStatus

  data class Offline(val message: String) : StoreSyncStatus

  data class RateLimited(val message: String) : StoreSyncStatus

  data class Error(val message: String) : StoreSyncStatus
}

data class EpicIngestionDiagnostics(
  val fetchedAtEpochMs: Long,
  val regionCode: String,
  val currencyCode: String,
  val freeFeedStatus: String,
  val freeFeedRawElements: Int,
  val freeFeedParsedOffers: Int,
  val catalogStatus: String,
  val catalogPagesFetched: Int,
  val catalogReportedTotal: Int?,
  val catalogRawElements: Int,
  val catalogParsedDiscounts: Int,
  val parsedActiveFree: Int,
  val parsedUpcomingFree: Int,
  val parsedMysterySlots: Int,
  val parsedPaidDiscounts: Int,
  val excludedDemosOrTrials: Int,
  val excludedPermanentlyFree: Int,
  val excludedNonDiscounted: Int,
  val excludedMissingFields: Int,
  val deduplicatedWithinEpic: Int,
  val finalGroupedEpicDeals: Int,
  val displayedOnTodayDeals: Int? = null,
  val notes: List<String> = emptyList(),
)

data class CalendarDaySlot(
  val date: LocalDate,
  val hasFreeOffers: Boolean = false,
  val hasPaidDeals: Boolean = false,
  val hasScheduledUpcoming: Boolean = false,
  val hasMysteryUnannounced: Boolean = false,
  val isSpecialDailyDropPattern: Boolean = false,
)

enum class DiagnosticHealth {
  PASS,
  WARN,
  FAIL,
  IDLE,
}

data class EndpointDiagnosticResult(
  val id: String,
  val label: String,
  val url: String,
  val health: DiagnosticHealth,
  val httpCode: Int? = null,
  val latencyMs: Long? = null,
  val summary: String,
)

data class StoreDiagnosticLogEntry(
  val timestampEpochMs: Long,
  val store: StoreId,
  val operation: String,
  val success: Boolean,
  val detail: String,
)
