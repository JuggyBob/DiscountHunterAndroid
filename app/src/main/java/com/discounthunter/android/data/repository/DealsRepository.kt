package com.discounthunter.android.data.repository

import com.discounthunter.android.data.local.CachedStoreSnapshotEntity
import com.discounthunter.android.data.local.StoreCacheDao
import com.discounthunter.android.data.remote.HtmlCleaner
import com.discounthunter.android.data.remote.NetworkHelper
import com.discounthunter.android.data.remote.SampleCatalogProvider
import com.discounthunter.android.data.remote.StoreFetchResult
import com.discounthunter.android.data.remote.epic.EpicDataSource
import com.discounthunter.android.data.remote.epic.EpicElementDetails
import com.discounthunter.android.data.remote.gog.GogCatalogItem
import com.discounthunter.android.data.remote.gog.GogDataSource
import com.discounthunter.android.data.remote.steam.SteamAppDetailsPayload
import com.discounthunter.android.data.remote.steam.SteamDataSource
import com.discounthunter.android.domain.logic.DescriptionBlock
import com.discounthunter.android.domain.logic.DescriptionFormatter
import com.discounthunter.android.domain.logic.GameMatcher
import com.discounthunter.android.domain.logic.PriceComparator
import com.discounthunter.android.domain.logic.SearchRelevanceRanker
import com.discounthunter.android.domain.logic.StoreUrlValidator
import com.discounthunter.android.domain.model.EndpointDiagnosticResult
import com.discounthunter.android.domain.model.EpicIngestionDiagnostics
import com.discounthunter.android.domain.model.GameDetails
import com.discounthunter.android.domain.model.MediaScreenshot
import com.discounthunter.android.domain.model.MediaTrailer
import com.discounthunter.android.domain.model.OfferFreeType
import com.discounthunter.android.domain.model.PriceInfo
import com.discounthunter.android.domain.model.SourcedValue
import com.discounthunter.android.domain.model.StoreDiagnosticLogEntry
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreIdentifiers
import com.discounthunter.android.domain.model.StoreOffer
import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.domain.model.StoreRegion
import com.discounthunter.android.domain.model.StoreSyncStatus
import com.discounthunter.android.domain.model.UnifiedGameDeal
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class DealsSnapshot(
  val deals: List<UnifiedGameDeal>,
  val storeStatuses: Map<StoreId, StoreSyncStatus>,
  val lastUpdatedEpochMs: Long,
  val isSampleData: Boolean,
)

data class SearchProgressSnapshot(
  val query: String,
  val results: List<UnifiedGameDeal>,
  val storeStatuses: Map<StoreId, StoreSyncStatus>,
  val isAnyLoading: Boolean,
  val isSampleData: Boolean,
)

data class CacheHealthSummary(
  val snapshotCount: Int,
  val totalPayloadBytes: Long,
  val latestSnapshotEpochMs: Long?,
)

class DealsRepository(
  private val steamDataSource: SteamDataSource,
  private val epicDataSource: EpicDataSource,
  private val gogDataSource: GogDataSource,
  private val storeCacheDao: StoreCacheDao,
  private val networkHelper: NetworkHelper,
) {

  private val epicMetadataCache = ConcurrentHashMap<String, EpicElementDetails>()
  private val gogCatalogCache = ConcurrentHashMap<String, GogCatalogItem>()
  private val steamDetailsCache = ConcurrentHashMap<String, SteamAppDetailsPayload>()
  private val knownDealsCache = ConcurrentHashMap<String, UnifiedGameDeal>()

  private val recentEvents =
    Collections.synchronizedList(mutableListOf<StoreDiagnosticLogEntry>())

  @Volatile var lastDealsRefreshEpochMs: Long? = null
    private set

  @Volatile var lastStoreSyncStatuses: Map<StoreId, StoreSyncStatus> =
    StoreId.entries.associateWith { StoreSyncStatus.Idle }
    private set

  @Volatile var lastEpicIngestionDiagnostics: EpicIngestionDiagnostics? = null
    private set

  fun recordEpicDisplayedOnTodayDeals(count: Int) {
    lastEpicIngestionDiagnostics = lastEpicIngestionDiagnostics?.copy(displayedOnTodayDeals = count)
  }

  fun getCachedDeal(gameId: String): UnifiedGameDeal? = knownDealsCache[gameId]

  fun getRecentDiagnosticEvents(): List<StoreDiagnosticLogEntry> {
    synchronized(recentEvents) {
      return recentEvents.toList().asReversed()
    }
  }

  private fun recordEvent(store: StoreId, operation: String, success: Boolean, detail: String) {
    synchronized(recentEvents) {
      if (recentEvents.size >= 30) {
        recentEvents.removeAt(0)
      }
      recentEvents +=
        StoreDiagnosticLogEntry(
          timestampEpochMs = System.currentTimeMillis(),
          store = store,
          operation = operation,
          success = success,
          detail = detail,
        )
    }
  }

  suspend fun clearCaches() {
    epicMetadataCache.clear()
    gogCatalogCache.clear()
    steamDetailsCache.clear()
    knownDealsCache.clear()
    storeCacheDao.clearAll()
  }

  suspend fun getCacheHealthSummary(): CacheHealthSummary {
    val snapshots = storeCacheDao.getAllSnapshots()
    return CacheHealthSummary(
      snapshotCount = snapshots.size,
      totalPayloadBytes = snapshots.sumOf { it.payloadJson.toByteArray().size.toLong() },
      latestSnapshotEpochMs = snapshots.maxOfOrNull { it.fetchedAtEpochMs },
    )
  }

  suspend fun runLiveEndpointDiagnostics(region: StoreRegion): List<EndpointDiagnosticResult> =
    coroutineScope {
      val steamDef = async {
        networkHelper.probeEndpoint(
          id = "steam_featured",
          label = "Steam Storefront API",
          url =
            "https://store.steampowered.com/api/featuredcategories?cc=${region.countryCode}&l=${region.steamLanguage}",
        )
      }
      val epicFreeDef = async {
        networkHelper.probeEndpoint(
          id = "epic_free_cdn",
          label = "Epic Free Games CDN",
          url =
            "${EpicDataSource.FREE_GAMES_CDN_PRIMARY}?locale=${region.epicLocale}&country=${region.countryCode}&allowCountries=${region.countryCode}",
        )
      }
      val epicGqlDef = async {
        val pingBody =
          JSONObject().apply {
            put("query", "{ __typename }")
          }.toString()
        networkHelper.probeEndpoint(
          id = "epic_graphql",
          label = "Epic Catalog GraphQL",
          url = EpicDataSource.GRAPHQL_PRIMARY,
          postJsonBody = pingBody,
        )
      }
      val gogDef = async {
        networkHelper.probeEndpoint(
          id = "gog_catalog",
          label = "GOG Public Catalog API",
          url =
            "https://catalog.gog.com/v1/catalog?limit=1&page=1&countryCode=${region.countryCode}&currencyCode=${region.currencyCode}&locale=${region.gogLocale}&discounted=true&productType=in:game",
        )
      }

      listOf(steamDef.await(), epicFreeDef.await(), epicGqlDef.await(), gogDef.await())
    }

  suspend fun fetchAllDeals(
    region: StoreRegion,
    useSampleMode: Boolean,
    wishlistedIds: Map<String, Long>,
    existingOrderIndex: Map<String, Int>,
  ): DealsSnapshot = coroutineScope {
    if (useSampleMode) {
      val sample = SampleCatalogProvider.buildSampleCatalog(region)
      val grouped =
        GameMatcher.groupOffers(
          offers = sample.offers,
          wishlistedIds = wishlistedIds,
          existingOrderIndex = existingOrderIndex,
        )
      grouped.forEach { knownDealsCache[it.id] = it }
      val now = System.currentTimeMillis()
      val statuses =
        StoreId.entries.associateWith { store ->
          val count = sample.offers.count { it.store == store }
          StoreSyncStatus.Loaded(offerCount = count, lastUpdatedEpochMs = now)
        }
      lastDealsRefreshEpochMs = now
      lastStoreSyncStatuses = statuses
      lastEpicIngestionDiagnostics = null
      return@coroutineScope DealsSnapshot(
        deals = grouped,
        storeStatuses = statuses,
        lastUpdatedEpochMs = now,
        isSampleData = true,
      )
    }

    val steamDeferred = async { fetchSteamWithCache(region) }
    val epicFreeDeferred = async { epicDataSource.fetchFreeGamesPromotionsWithDiagnostics(region) }
    val epicDealsDeferred = async { epicDataSource.fetchCatalogDealsWithDiagnostics(region) }
    val gogDealsDeferred = async { gogDataSource.fetchDealsWithDiagnostics(region) }

    val steamRes = steamDeferred.await()
    val epicFreeOutcome = epicFreeDeferred.await()
    val epicCatalogOutcome = epicDealsDeferred.await()
    val epicFreeRes = epicFreeOutcome.result
    val epicCatalogRes = epicCatalogOutcome.result
    val gogOutcome = gogDealsDeferred.await()
    val gogDealsRes = gogOutcome.result

    val allOffers = mutableListOf<StoreOffer>()
    val storeStatuses = mutableMapOf<StoreId, StoreSyncStatus>()
    val storeErrors = mutableMapOf<StoreId, StoreOfferState.Failed>()

    // 1. Steam
    when (steamRes) {
      is CachedOrLive.Live -> {
        allOffers += steamRes.offers
        storeStatuses[StoreId.STEAM] =
          if (steamRes.partialReason == null) {
            StoreSyncStatus.Loaded(steamRes.offers.size, steamRes.fetchedAtEpochMs)
          } else {
            StoreSyncStatus.Partial(steamRes.offers.size, steamRes.fetchedAtEpochMs, steamRes.partialReason)
          }
        recordEvent(
          StoreId.STEAM,
          "Deals fetch",
          steamRes.partialReason == null,
          steamRes.partialReason ?: "${steamRes.offers.size} offers loaded",
        )
      }
      is CachedOrLive.Stale -> {
        allOffers += steamRes.offers.map { it.copy() }
        storeStatuses[StoreId.STEAM] =
          StoreSyncStatus.Stale(steamRes.offers.size, steamRes.fetchedAtEpochMs, steamRes.reason)
        recordEvent(StoreId.STEAM, "Deals fetch (cache fallback)", false, steamRes.reason)
      }
      is CachedOrLive.Failure -> {
        storeStatuses[StoreId.STEAM] = steamRes.status
        storeErrors[StoreId.STEAM] =
          StoreOfferState.Failed(
            StoreId.STEAM,
            steamRes.message,
            isRateLimited = steamRes.status is StoreSyncStatus.RateLimited,
          )
        recordEvent(StoreId.STEAM, "Deals fetch", false, steamRes.message)
      }
    }

    // 2. Epic (combine freeGamesPromotions + paginated GraphQL deals cleanly)
    val epicOffers = mutableListOf<StoreOffer>()
    val seenEpicIds = mutableSetOf<String>()
    var epicLatestFetchMs = 0L
    var epicFreeSuccess = false
    var epicCatalogSuccess = false
    var epicFailure: StoreFetchResult<*>? = null
    var dedupedBetweenFeeds = 0
    val epicNotes = mutableListOf<String>()
    epicNotes += epicFreeOutcome.notes
    epicNotes += epicCatalogOutcome.notes

    when (epicFreeRes) {
      is StoreFetchResult.Success -> {
        epicFreeSuccess = true
        epicLatestFetchMs = maxOf(epicLatestFetchMs, epicFreeRes.fetchedAtEpochMs)
        epicFreeRes.data.forEach { el ->
          epicMetadataCache[el.offer.storeItemId] = el
          if (seenEpicIds.add(el.offer.storeItemId)) {
            epicOffers += el.offer
          } else {
            dedupedBetweenFeeds++
          }
        }
        recordEvent(
          StoreId.EPIC,
          "Free games CDN",
          true,
          "${epicFreeRes.data.size} parsed (${epicFreeOutcome.stats.parsedActiveFree} active free, ${epicFreeOutcome.stats.parsedUpcomingFree} upcoming)",
        )
      }
      else -> {
        epicFailure = epicFreeRes
        val msg = describeFailure(epicFreeRes, StoreId.EPIC)
        epicNotes += "Free games CDN failed: $msg"
        recordEvent(StoreId.EPIC, "Free games CDN", false, msg)
      }
    }

    when (epicCatalogRes) {
      is StoreFetchResult.Success -> {
        epicCatalogSuccess = true
        epicLatestFetchMs = maxOf(epicLatestFetchMs, epicCatalogRes.fetchedAtEpochMs)
        epicCatalogRes.data.forEach { el ->
          val existingCached = epicMetadataCache[el.offer.storeItemId]
          if (existingCached == null || existingCached.offer.price?.isTemporaryFreePromotion != true) {
            epicMetadataCache[el.offer.storeItemId] = el
          }
          if (seenEpicIds.add(el.offer.storeItemId)) {
            epicOffers += el.offer
          } else {
            dedupedBetweenFeeds++
          }
        }
        val pageDetail =
          buildString {
            append("${epicCatalogRes.data.size} deals across ${epicCatalogOutcome.pagesFetched} page(s)")
            epicCatalogOutcome.reportedTotal?.let { append(" (total $it)") }
            epicCatalogOutcome.partialFailureReason?.let { append(" — $it") }
          }
        recordEvent(
          StoreId.EPIC,
          "GraphQL catalog deals",
          epicCatalogOutcome.partialFailureReason == null,
          pageDetail,
        )
      }
      else -> {
        if (epicFailure == null) epicFailure = epicCatalogRes
        val msg = describeFailure(epicCatalogRes, StoreId.EPIC)
        epicNotes += "GraphQL catalog failed: $msg"
        recordEvent(StoreId.EPIC, "GraphQL catalog deals", false, msg)
      }
    }

    val epicPartialReason: String? =
      when {
        !epicFreeSuccess -> "Free games CDN unavailable: ${describeFailure(epicFreeRes, StoreId.EPIC)}"
        !epicCatalogSuccess -> "Catalog GraphQL unavailable: ${describeFailure(epicCatalogRes, StoreId.EPIC)}"
        epicCatalogOutcome.partialFailureReason != null -> epicCatalogOutcome.partialFailureReason
        else -> null
      }

    if (epicOffers.isNotEmpty()) {
      allOffers += epicOffers
      saveStoreSnapshot(StoreId.EPIC, region, epicOffers, epicLatestFetchMs)
      storeStatuses[StoreId.EPIC] =
        if (epicPartialReason == null) {
          StoreSyncStatus.Loaded(epicOffers.size, epicLatestFetchMs)
        } else {
          StoreSyncStatus.Partial(epicOffers.size, epicLatestFetchMs, epicPartialReason)
        }
    } else {
      val cachedEpic = loadStoreSnapshot(StoreId.EPIC, region)
      if (cachedEpic != null) {
        allOffers += cachedEpic.first
        storeStatuses[StoreId.EPIC] =
          StoreSyncStatus.Stale(
            cachedEpic.first.size,
            cachedEpic.second,
            describeFailure(epicFailure, StoreId.EPIC),
          )
      } else {
        val status = toSyncStatus(epicFailure, StoreId.EPIC)
        storeStatuses[StoreId.EPIC] = status
        storeErrors[StoreId.EPIC] =
          StoreOfferState.Failed(
            StoreId.EPIC,
            describeFailure(epicFailure, StoreId.EPIC),
            isRateLimited = status is StoreSyncStatus.RateLimited,
          )
      }
    }

    // 3. GOG (paginated discount-sorted, zero-price giveaway check, & bestselling catalog deals;
    //    never mix permanently free F2P listings into Deals)
    val gogOffers = mutableListOf<StoreOffer>()
    var gogLatestFetchMs = 0L
    var gogFailure: StoreFetchResult<*>? = null
    val seenGogIds = mutableSetOf<String>()

    when (gogDealsRes) {
      is StoreFetchResult.Success -> {
        gogLatestFetchMs = maxOf(gogLatestFetchMs, gogDealsRes.fetchedAtEpochMs)
        gogDealsRes.data.forEach { item ->
          gogCatalogCache[item.offer.storeItemId] = item
          if (seenGogIds.add(item.offer.storeItemId)) gogOffers += item.offer
        }
        recordEvent(
          StoreId.GOG,
          "Catalog deals",
          gogOutcome.partialFailureReason == null,
          gogOutcome.partialFailureReason
            ?: "${gogDealsRes.data.size} deals across ${gogOutcome.pagesFetched} page(s)",
        )
      }
      else -> {
        gogFailure = gogDealsRes
        recordEvent(StoreId.GOG, "Catalog deals", false, describeFailure(gogDealsRes, StoreId.GOG))
      }
    }

    if (gogOffers.isNotEmpty()) {
      allOffers += gogOffers
      saveStoreSnapshot(StoreId.GOG, region, gogOffers, gogLatestFetchMs)
      storeStatuses[StoreId.GOG] =
        if (gogOutcome.partialFailureReason == null) {
          StoreSyncStatus.Loaded(gogOffers.size, gogLatestFetchMs)
        } else {
          StoreSyncStatus.Partial(gogOffers.size, gogLatestFetchMs, gogOutcome.partialFailureReason)
        }
    } else if (gogDealsRes is StoreFetchResult.Success) {
      storeStatuses[StoreId.GOG] = StoreSyncStatus.Loaded(0, gogLatestFetchMs)
    } else {
      val cachedGog = loadStoreSnapshot(StoreId.GOG, region)
      if (cachedGog != null) {
        allOffers += cachedGog.first
        storeStatuses[StoreId.GOG] =
          StoreSyncStatus.Stale(
            cachedGog.first.size,
            cachedGog.second,
            describeFailure(gogFailure, StoreId.GOG),
          )
      } else {
        val status = toSyncStatus(gogFailure, StoreId.GOG)
        storeStatuses[StoreId.GOG] = status
        storeErrors[StoreId.GOG] =
          StoreOfferState.Failed(
            StoreId.GOG,
            describeFailure(gogFailure, StoreId.GOG),
            isRateLimited = status is StoreSyncStatus.RateLimited,
          )
      }
    }

    // Strictly exclude permanently free F2P games and demos from the Deals feed
    val dealEligibleOffers =
      allOffers.filter { offer ->
        offer.price?.isPermanentlyFreeOrDemo != true
      }

    val grouped =
      GameMatcher.groupOffers(
        offers = dealEligibleOffers,
        storeErrors = storeErrors,
        wishlistedIds = wishlistedIds,
        existingOrderIndex = existingOrderIndex,
      )
    val staleStores =
      storeStatuses.filterValues { it is StoreSyncStatus.Stale }.keys
    val finalDeals =
      grouped.map { deal ->
        val usesStaleOnly =
          deal.storeOffers.values.any {
            it is StoreOfferState.Available && it.offer.store in staleStores
          } && deal.storeOffers.values.none {
            it is StoreOfferState.Available && it.offer.store !in staleStores
          }
        deal.copy(isStaleCache = usesStaleOnly)
      }

    finalDeals.forEach { knownDealsCache[it.id] = it }

    val groupedEpicDeals =
      finalDeals.count { deal -> deal.storeOffers[StoreId.EPIC] is StoreOfferState.Available }
    val bucketMergedWithinEpic = (epicOffers.size - groupedEpicDeals).coerceAtLeast(0)
    val freeStats = epicFreeOutcome.stats
    val catStats = epicCatalogOutcome.stats

    val now = System.currentTimeMillis()
    lastEpicIngestionDiagnostics =
      EpicIngestionDiagnostics(
        fetchedAtEpochMs = epicLatestFetchMs.takeIf { it > 0L } ?: now,
        regionCode = region.countryCode,
        currencyCode = region.currencyCode,
        freeFeedStatus =
          if (epicFreeSuccess) "OK (${freeStats.parsedOffers} parsed)"
          else describeFailure(epicFreeRes, StoreId.EPIC),
        freeFeedRawElements = freeStats.rawElements,
        freeFeedParsedOffers = freeStats.parsedOffers,
        catalogStatus =
          when {
            epicCatalogSuccess && epicCatalogOutcome.partialFailureReason == null ->
              "OK (${epicCatalogOutcome.pagesFetched} page(s))"
            epicCatalogSuccess -> "Partial (${epicCatalogOutcome.pagesFetched} page(s))"
            else -> describeFailure(epicCatalogRes, StoreId.EPIC)
          },
        catalogPagesFetched = epicCatalogOutcome.pagesFetched,
        catalogReportedTotal = epicCatalogOutcome.reportedTotal,
        catalogRawElements = catStats.rawElements,
        catalogParsedDiscounts = catStats.parsedOffers,
        parsedActiveFree = freeStats.parsedActiveFree + catStats.parsedActiveFree,
        parsedUpcomingFree = freeStats.parsedUpcomingFree + catStats.parsedUpcomingFree,
        parsedMysterySlots = freeStats.parsedMysterySlots + catStats.parsedMysterySlots,
        parsedPaidDiscounts = freeStats.parsedPaidDiscounts + catStats.parsedPaidDiscounts,
        excludedDemosOrTrials = freeStats.excludedDemosOrTrials + catStats.excludedDemosOrTrials,
        excludedPermanentlyFree = freeStats.excludedPermanentlyFree + catStats.excludedPermanentlyFree,
        excludedNonDiscounted = freeStats.excludedNonDiscounted + catStats.excludedNonDiscounted,
        excludedMissingFields = freeStats.excludedMissingFields + catStats.excludedMissingFields,
        deduplicatedWithinEpic =
          dedupedBetweenFeeds + catStats.deduplicatedAcrossPages + bucketMergedWithinEpic,
        finalGroupedEpicDeals = groupedEpicDeals,
        notes = epicNotes.distinct(),
      )

    lastDealsRefreshEpochMs = now
    lastStoreSyncStatuses = storeStatuses.toMap()

    DealsSnapshot(
      deals = finalDeals,
      storeStatuses = storeStatuses,
      lastUpdatedEpochMs = now,
      isSampleData = false,
    )
  }

  /**
   * Emits partial search results progressively as Steam, Epic, and GOG finish independently.
   */
  fun searchAcrossStores(
    query: String,
    region: StoreRegion,
    useSampleMode: Boolean,
    wishlistedIds: Map<String, Long>,
  ): Flow<SearchProgressSnapshot> = flow {
    val cleanQuery = query.trim()
    if (cleanQuery.isEmpty()) {
      emit(
        SearchProgressSnapshot(
          query = "",
          results = emptyList(),
          storeStatuses = StoreId.entries.associateWith { StoreSyncStatus.Idle },
          isAnyLoading = false,
          isSampleData = useSampleMode,
        )
      )
      return@flow
    }

    if (useSampleMode) {
      val sample = SampleCatalogProvider.buildSampleCatalog(region)
      val grouped =
        GameMatcher.groupOffers(
          sample.offers.filter { !it.isMysteryUnannounced },
          wishlistedIds = wishlistedIds,
        )
      val ranked = SearchRelevanceRanker.rankAndFilter(cleanQuery, grouped)
      ranked.forEach { knownDealsCache[it.id] = it }
      val now = System.currentTimeMillis()
      emit(
        SearchProgressSnapshot(
          query = cleanQuery,
          results = ranked,
          storeStatuses =
            StoreId.entries.associateWith { store ->
              StoreSyncStatus.Loaded(
                ranked.count { it.storeOffers[store] is StoreOfferState.Available },
                now,
              )
            },
          isAnyLoading = false,
          isSampleData = true,
        )
      )
      return@flow
    }

    val initialStatuses =
      StoreId.entries.associateWith<StoreId, StoreSyncStatus> { StoreSyncStatus.Loading }.toMutableMap()
    emit(
      SearchProgressSnapshot(
        query = cleanQuery,
        results = emptyList(),
        storeStatuses = initialStatuses.toMap(),
        isAnyLoading = true,
        isSampleData = false,
      )
    )

    val collectedOffers = mutableListOf<StoreOffer>()
    val storeErrors = mutableMapOf<StoreId, StoreOfferState.Failed>()

    coroutineScope {
      val channel = Channel<Pair<StoreId, StoreFetchResult<List<StoreOffer>>>>(capacity = 3)

      launch {
        channel.send(StoreId.STEAM to steamDataSource.searchGames(cleanQuery, region))
      }
      launch {
        val epicRes =
          when (val r = epicDataSource.searchGames(cleanQuery, region)) {
            is StoreFetchResult.Success -> {
              r.data.forEach { epicMetadataCache[it.offer.storeItemId] = it }
              StoreFetchResult.Success(r.data.map { it.offer }, r.fetchedAtEpochMs)
            }
            is StoreFetchResult.RateLimited -> r
            is StoreFetchResult.Offline -> r
            is StoreFetchResult.Error -> r
          }
        channel.send(StoreId.EPIC to epicRes)
      }
      launch {
        val gogRes =
          when (val r = gogDataSource.searchGames(cleanQuery, region)) {
            is StoreFetchResult.Success -> {
              r.data.forEach { gogCatalogCache[it.offer.storeItemId] = it }
              StoreFetchResult.Success(r.data.map { it.offer }, r.fetchedAtEpochMs)
            }
            is StoreFetchResult.RateLimited -> r
            is StoreFetchResult.Offline -> r
            is StoreFetchResult.Error -> r
          }
        channel.send(StoreId.GOG to gogRes)
      }

      var completed = 0
      while (completed < 3) {
        val (store, result) = channel.receive()
        completed++
        when (result) {
          is StoreFetchResult.Success -> {
            collectedOffers += result.data
            initialStatuses[store] = StoreSyncStatus.Loaded(result.data.size, result.fetchedAtEpochMs)
            recordEvent(store, "Search", true, "${result.data.size} matches")
          }
          is StoreFetchResult.RateLimited -> {
            initialStatuses[store] = StoreSyncStatus.RateLimited(result.message)
            storeErrors[store] = StoreOfferState.Failed(store, result.message, isRateLimited = true)
            recordEvent(store, "Search", false, result.message)
          }
          is StoreFetchResult.Offline -> {
            initialStatuses[store] = StoreSyncStatus.Offline(result.message)
            storeErrors[store] = StoreOfferState.Failed(store, result.message)
            recordEvent(store, "Search", false, result.message)
          }
          is StoreFetchResult.Error -> {
            initialStatuses[store] = StoreSyncStatus.Error(result.message)
            storeErrors[store] = StoreOfferState.Failed(store, result.message)
            recordEvent(store, "Search", false, result.message)
          }
        }

        val grouped =
          GameMatcher.groupOffers(
            offers = collectedOffers.toList(),
            storeErrors = storeErrors.toMap(),
            wishlistedIds = wishlistedIds,
          )
        val ranked = SearchRelevanceRanker.rankAndFilter(cleanQuery, grouped)
        ranked.forEach { knownDealsCache[it.id] = it }

        emit(
          SearchProgressSnapshot(
            query = cleanQuery,
            results = ranked,
            storeStatuses = initialStatuses.toMap(),
            isAnyLoading = completed < 3,
            isSampleData = false,
          )
        )
      }
    }
  }

  /**
   * Loads rich per-field details for a specific game, querying Steam/GOG/Epic and applying
   * reliable fallback by field while keeping source attribution transparent.
   */
  suspend fun loadGameDetails(
    deal: UnifiedGameDeal,
    region: StoreRegion,
    isWishlisted: Boolean,
  ): GameDetails = coroutineScope {
    if (deal.isSampleData) {
      return@coroutineScope buildSampleDetails(deal, region, isWishlisted)
    }

    var ids = deal.identifiers
    val currentOffers =
      deal.storeOffers.values
        .filterIsInstance<StoreOfferState.Available>()
        .map { it.offer }
        .associateBy { it.store }
        .toMutableMap()
    val errors = mutableMapOf<StoreId, String>()

    var steamSearchItems: List<StoreOffer> = emptyList()
    var gogSearchItems: List<GogCatalogItem> = emptyList()
    var epicSearchItems: List<EpicElementDetails> = emptyList()
    val targetKey = GameMatcher.computeMatchKey(deal.canonicalTitle, deal.editionNote)

    if (!deal.isMysteryUnannounced) {
      val needsEpicLookup = ids.epicOfferId == null || epicMetadataCache[ids.epicOfferId] == null
      val steamSearchDef =
        if (ids.steamAppId == null) {
          async { steamDataSource.searchGames(deal.canonicalTitle, region) }
        } else null
      val gogSearchDef =
        if (ids.gogProductId == null) {
          async { gogDataSource.searchGames(deal.canonicalTitle, region) }
        } else null
      val epicSearchDef =
        if (needsEpicLookup) {
          async { epicDataSource.searchGames(deal.canonicalTitle, region) }
        } else null

      steamSearchDef?.await()?.let { res ->
        if (res is StoreFetchResult.Success) {
          steamSearchItems = res.data
          val exact =
            res.data.firstOrNull { GameMatcher.computeMatchKey(it.title, it.editionNote) == targetKey }
          if (exact != null) {
            ids = ids.copy(steamAppId = exact.storeItemId)
            currentOffers[StoreId.STEAM] = exact
          }
        } else {
          val msg = describeFailure(res, StoreId.STEAM)
          errors[StoreId.STEAM] = msg
          recordEvent(StoreId.STEAM, "Details lookup", false, msg)
        }
      }

      gogSearchDef?.await()?.let { res ->
        if (res is StoreFetchResult.Success) {
          gogSearchItems = res.data
          val exact =
            res.data.firstOrNull {
              GameMatcher.computeMatchKey(it.offer.title, it.offer.editionNote) == targetKey
            }
          if (exact != null) {
            gogCatalogCache[exact.offer.storeItemId] = exact
            ids = ids.copy(gogProductId = exact.offer.storeItemId, gogSlug = exact.offer.storeSlug)
            currentOffers[StoreId.GOG] = exact.offer
          }
        } else {
          val msg = describeFailure(res, StoreId.GOG)
          errors[StoreId.GOG] = msg
          recordEvent(StoreId.GOG, "Details lookup", false, msg)
        }
      }

      epicSearchDef?.await()?.let { res ->
        if (res is StoreFetchResult.Success) {
          epicSearchItems = res.data
          res.data.forEach { epicMetadataCache[it.offer.storeItemId] = it }
          val exact =
            res.data.firstOrNull {
              if (ids.epicOfferId != null && it.offer.storeItemId == ids.epicOfferId) true
              else GameMatcher.computeMatchKey(it.offer.title, it.offer.editionNote) == targetKey
            }
          if (exact != null) {
            ids =
              ids.copy(
                epicOfferId = exact.offer.storeItemId,
                epicNamespace = exact.offer.epicNamespace,
                epicSlug = exact.offer.storeSlug,
              )
            currentOffers[StoreId.EPIC] = exact.offer
          }
        } else {
          val msg = describeFailure(res, StoreId.EPIC)
          errors[StoreId.EPIC] = msg
          recordEvent(StoreId.EPIC, "Details lookup", false, msg)
        }
      }
    }

    val numericSteamAppId = ids.steamAppId?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
    val steamDeferred =
      numericSteamAppId?.let { appId ->
        async {
          steamDetailsCache[appId]?.let { StoreFetchResult.Success(it) }
            ?: steamDataSource.fetchAppDetails(appId, region).also { res ->
              if (res is StoreFetchResult.Success) steamDetailsCache[appId] = res.data
            }
        }
      }
    val gogDeferred =
      ids.gogProductId?.let { prodId ->
        async { gogDataSource.fetchProductDetails(prodId, region) }
      }

    val steamDetails =
      when (val res = steamDeferred?.await()) {
        is StoreFetchResult.Success -> res.data
        is StoreFetchResult.RateLimited -> {
          errors[StoreId.STEAM] = res.message
          recordEvent(StoreId.STEAM, "App details", false, res.message)
          null
        }
        is StoreFetchResult.Offline -> {
          errors[StoreId.STEAM] = res.message
          recordEvent(StoreId.STEAM, "App details", false, res.message)
          null
        }
        is StoreFetchResult.Error -> {
          errors[StoreId.STEAM] = res.message
          recordEvent(StoreId.STEAM, "App details", false, res.message)
          null
        }
        null -> null
      }

    val gogDetails =
      when (val res = gogDeferred?.await()) {
        is StoreFetchResult.Success -> res.data
        is StoreFetchResult.RateLimited -> {
          errors[StoreId.GOG] = res.message
          recordEvent(StoreId.GOG, "Product details", false, res.message)
          null
        }
        is StoreFetchResult.Offline -> {
          errors[StoreId.GOG] = res.message
          recordEvent(StoreId.GOG, "Product details", false, res.message)
          null
        }
        is StoreFetchResult.Error -> {
          errors[StoreId.GOG] = res.message
          recordEvent(StoreId.GOG, "Product details", false, res.message)
          null
        }
        null -> null
      }

    steamDetails?.offer?.let { currentOffers[StoreId.STEAM] = it }
    val gogCatalog = ids.gogProductId?.let { gogCatalogCache[it] }
    val epicCached = ids.epicOfferId?.let { epicMetadataCache[it] }

    // Strict description-only fallback order: 1) Steam -> 2) Epic Games Store -> 3) GOG.
    // Only the description field falls back if missing/image-only/unusable; offers, prices, screenshots, trailers, and metadata stay intact.
    val descriptionPriorityOrder = listOf(StoreId.STEAM, StoreId.EPIC, StoreId.GOG)

    var description: SourcedValue<String>? =
      selectDescriptionByFallbackOrder(
        steamDescription = steamDetails?.description,
        epicDescription = epicCached?.description,
        gogDescription = gogDetails?.description,
      )

    if (description == null && !deal.isMysteryUnannounced) {
      description =
        findDescriptionOnlyFallback(
          baseTitle = targetKey.normalizedBaseTitle,
          preferredTitle = deal.canonicalTitle,
          region = region,
          priorityOrder = descriptionPriorityOrder,
          steamSearchItems = steamSearchItems,
          gogSearchItems = gogSearchItems,
          epicSearchItems = epicSearchItems,
          alreadyTriedSteamId = numericSteamAppId,
          alreadyTriedGogId = ids.gogProductId,
        )
    }

    val genres = steamDetails?.genres ?: gogCatalog?.genres
    val developers = steamDetails?.developers ?: gogCatalog?.developers ?: epicCached?.developers
    val publishers = steamDetails?.publishers ?: gogCatalog?.publishers
    val releaseDate = steamDetails?.releaseDate ?: gogCatalog?.releaseDate ?: epicCached?.releaseDate
    val platforms = steamDetails?.platforms ?: gogDetails?.platforms ?: gogCatalog?.platforms
    val sysReq = steamDetails?.systemRequirements

    val trailers: List<MediaTrailer> =
      when {
        steamDetails != null && steamDetails.trailers.isNotEmpty() -> steamDetails.trailers
        gogDetails != null && gogDetails.trailers.isNotEmpty() -> gogDetails.trailers
        else -> emptyList()
      }

    val screenshots: List<MediaScreenshot> =
      when {
        steamDetails != null && steamDetails.screenshots.isNotEmpty() -> steamDetails.screenshots
        gogDetails != null && gogDetails.screenshots.isNotEmpty() -> gogDetails.screenshots
        epicCached != null && epicCached.screenshots.isNotEmpty() -> epicCached.screenshots
        else -> emptyList()
      }

    val finalStoreStates =
      StoreId.entries.associateWith { store ->
        val offer = currentOffers[store]
        val err = errors[store]
        when {
          offer != null -> StoreOfferState.Available(offer)
          err != null -> StoreOfferState.Failed(store, err)
          deal.storeOffers[store] is StoreOfferState.Failed -> deal.storeOffers[store]!!
          else -> StoreOfferState.Unavailable(store, "Not listed on ${store.displayName}")
        }
      }

    val availableOffers =
      finalStoreStates.values.filterIsInstance<StoreOfferState.Available>().map { it.offer }
    val bestComparison = PriceComparator.pickBestOffer(availableOffers)

    GameDetails(
      gameId = deal.id,
      title = steamDetails?.title?.takeIf { it.isNotBlank() } ?: deal.canonicalTitle,
      editionNote = deal.editionNote,
      coverUrl = deal.coverImageUrl ?: steamDetails?.coverUrl,
      coverSource = deal.coverSource ?: steamDetails?.coverUrl?.let { StoreId.STEAM },
      identifiers = ids,
      description = description,
      genres = genres,
      developers = developers,
      publishers = publishers,
      releaseDate = releaseDate,
      platforms = platforms,
      systemRequirements = sysReq,
      trailers = trailers,
      screenshots = screenshots,
      storeOffers = finalStoreStates,
      bestOffer = bestComparison.bestOffer,
      hasCurrencyMismatch = bestComparison.hasCurrencyMismatch,
      lastUpdatedEpochMs = System.currentTimeMillis(),
      isSampleData = false,
      isLoadingDetails = false,
      isWishlisted = isWishlisted,
      detailsErrors = errors,
    )
  }

  private suspend fun findDescriptionOnlyFallback(
    baseTitle: String,
    preferredTitle: String,
    region: StoreRegion,
    priorityOrder: List<StoreId>,
    steamSearchItems: List<StoreOffer>,
    gogSearchItems: List<GogCatalogItem>,
    epicSearchItems: List<EpicElementDetails>,
    alreadyTriedSteamId: String?,
    alreadyTriedGogId: String?,
  ): SourcedValue<String>? {
    if (baseTitle.length < 3) return null
    val baseQuery = baseTitle

    for (store in priorityOrder) {
      when (store) {
        StoreId.GOG -> {
          val candidates =
            gogSearchItems.ifEmpty {
              (gogDataSource.searchGames(baseQuery, region) as? StoreFetchResult.Success)?.data
                .orEmpty()
            }
          val baseMatch =
            candidates.firstOrNull { item ->
              val k = GameMatcher.computeMatchKey(item.offer.title, item.offer.editionNote)
              k.nonBaseTag == null && k.normalizedBaseTitle == baseTitle
            }
          if (baseMatch != null && baseMatch.offer.storeItemId != alreadyTriedGogId) {
            val detailsRes = gogDataSource.fetchProductDetails(baseMatch.offer.storeItemId, region)
            val desc = (detailsRes as? StoreFetchResult.Success)?.data?.description
            if (desc != null && isReadableDescription(desc.value)) {
              return desc
            }
          }
        }
        StoreId.EPIC -> {
          val candidates =
            epicSearchItems.ifEmpty {
              (epicDataSource.searchGames(preferredTitle, region) as? StoreFetchResult.Success)?.data
                .orEmpty()
            }
          val desc =
            candidates
              .filter { item ->
                val k = GameMatcher.computeMatchKey(item.offer.title, item.offer.editionNote)
                k.nonBaseTag == null && k.normalizedBaseTitle == baseTitle
              }
              .firstNotNullOfOrNull { item ->
                item.description?.takeIf { isReadableDescription(it.value) }
              }
          if (desc != null) {
            return desc
          }
        }
        StoreId.STEAM -> {
          val candidates =
            steamSearchItems.ifEmpty {
              (steamDataSource.searchGames(baseQuery, region) as? StoreFetchResult.Success)?.data
                .orEmpty()
            }
          val baseMatch =
            candidates.firstOrNull { offer ->
              val k = GameMatcher.computeMatchKey(offer.title, offer.editionNote)
              k.nonBaseTag == null &&
                k.normalizedBaseTitle == baseTitle &&
                offer.storeItemId.all(Char::isDigit)
            }
          if (baseMatch != null && baseMatch.storeItemId != alreadyTriedSteamId) {
            val res =
              steamDetailsCache[baseMatch.storeItemId]?.let { StoreFetchResult.Success(it) }
                ?: steamDataSource.fetchAppDetails(baseMatch.storeItemId, region).also { r ->
                  if (r is StoreFetchResult.Success) steamDetailsCache[baseMatch.storeItemId] = r.data
                }
            val desc = (res as? StoreFetchResult.Success)?.data?.description
            if (desc != null && isReadableDescription(desc.value)) {
              return desc
            }
          }
        }
      }
    }
    return null
  }

  suspend fun fetchLiveWishlistSteamOffers(
    steamAppIds: List<String>,
    region: StoreRegion,
  ): List<StoreOffer> {
    val results = mutableListOf<StoreOffer>()
    for (appId in steamAppIds.distinct().filter { it.all(Char::isDigit) }.take(6)) {
      val res = steamDataSource.fetchAppDetails(appId, region)
      if (res is StoreFetchResult.Success) {
        steamDetailsCache[appId] = res.data
        res.data.offer?.let { results += it }
      }
    }
    return results
  }

  private fun buildSampleDetails(
    deal: UnifiedGameDeal,
    region: StoreRegion,
    isWishlisted: Boolean,
  ): GameDetails {
    val sample = SampleCatalogProvider.buildSampleCatalog(region)
    val key =
      sample.descriptions.keys.firstOrNull { k ->
        deal.canonicalTitle.contains(k, ignoreCase = true)
      }
    return GameDetails(
      gameId = deal.id,
      title = deal.canonicalTitle,
      editionNote = deal.editionNote,
      coverUrl = deal.coverImageUrl,
      coverSource = deal.coverSource,
      identifiers = deal.identifiers,
      description =
        if (deal.isMysteryUnannounced) {
          SourcedValue(
            "Epic Games Store has scheduled a mystery drop for this window. The title and media have not been announced yet.",
            StoreId.EPIC,
          )
        } else key?.let { sample.descriptions[it] },
      genres = key?.let { sample.genres[it] },
      developers = key?.let { sample.developers[it] },
      publishers = key?.let { sample.publishers[it] },
      releaseDate = key?.let { sample.releaseDates[it] },
      platforms = key?.let { sample.platforms[it] },
      systemRequirements = key?.let { sample.requirements[it] },
      trailers = emptyList(),
      screenshots = emptyList(),
      storeOffers = deal.storeOffers,
      bestOffer = deal.bestAvailableOffer,
      hasCurrencyMismatch = deal.hasCurrencyMismatch,
      lastUpdatedEpochMs = deal.lastUpdatedEpochMs,
      isSampleData = true,
      isLoadingDetails = false,
      isWishlisted = isWishlisted,
    )
  }

  private sealed interface CachedOrLive {
    data class Live(
      val offers: List<StoreOffer>,
      val fetchedAtEpochMs: Long,
      val partialReason: String? = null,
    ) : CachedOrLive

    data class Stale(val offers: List<StoreOffer>, val fetchedAtEpochMs: Long, val reason: String) :
      CachedOrLive

    data class Failure(val status: StoreSyncStatus, val message: String) : CachedOrLive
  }

  private suspend fun fetchSteamWithCache(region: StoreRegion): CachedOrLive {
    val outcome = steamDataSource.fetchFeaturedDealsWithDiagnostics(region)
    return when (val res = outcome.result) {
      is StoreFetchResult.Success -> {
        if (res.data.isNotEmpty()) {
          saveStoreSnapshot(StoreId.STEAM, region, res.data, res.fetchedAtEpochMs)
        }
        CachedOrLive.Live(
          offers = res.data,
          fetchedAtEpochMs = res.fetchedAtEpochMs,
          partialReason = outcome.partialFailureReason,
        )
      }
      else -> {
        val cached = loadStoreSnapshot(StoreId.STEAM, region)
        val msg = describeFailure(res, StoreId.STEAM)
        if (cached != null) {
          CachedOrLive.Stale(cached.first, cached.second, msg)
        } else {
          CachedOrLive.Failure(toSyncStatus(res, StoreId.STEAM), msg)
        }
      }
    }
  }

  private fun describeFailure(res: StoreFetchResult<*>?, store: StoreId): String {
    return when (res) {
      is StoreFetchResult.RateLimited -> res.message
      is StoreFetchResult.Offline -> res.message
      is StoreFetchResult.Error -> res.message
      else -> "${store.displayName} unavailable"
    }
  }

  private fun toSyncStatus(res: StoreFetchResult<*>?, store: StoreId): StoreSyncStatus {
    return when (res) {
      is StoreFetchResult.RateLimited -> StoreSyncStatus.RateLimited(res.message)
      is StoreFetchResult.Offline -> StoreSyncStatus.Offline(res.message)
      is StoreFetchResult.Error -> StoreSyncStatus.Error(res.message)
      else -> StoreSyncStatus.Error("${store.displayName} unavailable")
    }
  }

  private suspend fun saveStoreSnapshot(
    store: StoreId,
    region: StoreRegion,
    offers: List<StoreOffer>,
    fetchedAtMs: Long,
  ) {
    val arr = JSONArray()
    for (o in offers) {
      val obj =
        JSONObject().apply {
          put("store", o.store.name)
          put("id", o.storeItemId)
          put("slug", o.storeSlug ?: "")
          put("ns", o.epicNamespace ?: "")
          put("title", o.title)
          put("edition", o.editionNote ?: "")
          put("cover", o.coverImageUrl ?: "")
          put("url", o.storePageUrl ?: "")
          put("start", o.offerWindowStartEpochMs ?: -1L)
          put("end", o.offerWindowEndEpochMs ?: -1L)
          put("upcoming", o.isScheduledUpcoming)
          put("mystery", o.isMysteryUnannounced)
          o.price?.let { p ->
            put(
              "price",
              JSONObject().apply {
                put("amt", p.amountMinorUnits)
                put("orig", p.originalAmountMinorUnits ?: -1L)
                put("curr", p.currencyCode)
                put("fmtFinal", p.formattedFinal)
                put("fmtOrig", p.formattedOriginal ?: "")
                put("disc", p.discountPercent)
                put("free", p.isConfirmedFree)
                put("freeType", p.freeType.name)
                put("reg", p.regionCode)
              },
            )
          }
        }
      arr.put(obj)
    }
    storeCacheDao.upsertSnapshot(
      CachedStoreSnapshotEntity(
        cacheKey = "${store.name}_${region.countryCode}",
        storeId = store.name,
        regionCode = region.countryCode,
        payloadJson = arr.toString(),
        fetchedAtEpochMs = fetchedAtMs,
      )
    )
  }

  private suspend fun loadStoreSnapshot(
    store: StoreId,
    region: StoreRegion,
  ): Pair<List<StoreOffer>, Long>? {
    val entity = storeCacheDao.getSnapshot("${store.name}_${region.countryCode}") ?: return null
    return runCatching {
      val arr = JSONArray(entity.payloadJson)
      val list =
        buildList {
          for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val pObj = o.optJSONObject("price")
            val price =
              if (pObj != null) {
                val isFree = pObj.optBoolean("free")
                val parsedFreeType =
                  pObj.optString("freeType")
                    .takeIf { it.isNotBlank() }
                    ?.let { runCatching { OfferFreeType.valueOf(it) }.getOrNull() }
                    ?: if (isFree) OfferFreeType.TEMPORARY_GIVEAWAY else OfferFreeType.NONE
                PriceInfo(
                  amountMinorUnits = pObj.optLong("amt"),
                  originalAmountMinorUnits = pObj.optLong("orig", -1L).takeIf { it > 0L },
                  currencyCode = pObj.optString("curr"),
                  formattedFinal = pObj.optString("fmtFinal"),
                  formattedOriginal = pObj.optString("fmtOrig").ifBlank { null },
                  discountPercent = pObj.optInt("disc"),
                  isConfirmedFree = isFree,
                  regionCode = pObj.optString("reg"),
                  freeType = parsedFreeType,
                )
              } else null
            val offerStore = StoreId.valueOf(o.optString("store"))
            val isMystery = o.optBoolean("mystery")
            add(
              StoreOffer(
                store = offerStore,
                storeItemId = o.optString("id"),
                storeSlug = o.optString("slug").ifBlank { null },
                epicNamespace = o.optString("ns").ifBlank { null },
                title = o.optString("title"),
                editionNote = o.optString("edition").ifBlank { null },
                coverImageUrl = o.optString("cover").ifBlank { null },
                price = price,
                storePageUrl =
                  StoreUrlValidator.sanitizeVerifiedUrl(
                    store = offerStore,
                    rawUrl = o.optString("url").ifBlank { null },
                    isMysteryUnannounced = isMystery,
                  ),
                offerWindowStartEpochMs = o.optLong("start", -1L).takeIf { it > 0L },
                offerWindowEndEpochMs = o.optLong("end", -1L).takeIf { it > 0L },
                isScheduledUpcoming = o.optBoolean("upcoming"),
                isMysteryUnannounced = isMystery,
                isSampleData = false,
                fetchedAtEpochMs = entity.fetchedAtEpochMs,
              )
            )
          }
        }
      list.takeIf { it.isNotEmpty() }?.let { it to entity.fetchedAtEpochMs }
    }.getOrNull()
  }

  companion object {
    internal fun isReadableDescription(text: String?): Boolean {
      if (!HtmlCleaner.isValidReadableDescription(text)) return false
      val formatted = DescriptionFormatter.format(text!!.trim())
      return formatted.blocks.any {
        it is DescriptionBlock.Paragraph || it is DescriptionBlock.BulletList
      }
    }

    internal fun selectDescriptionByFallbackOrder(
      steamDescription: SourcedValue<String>?,
      epicDescription: SourcedValue<String>?,
      gogDescription: SourcedValue<String>?,
    ): SourcedValue<String>? {
      return listOf(steamDescription, epicDescription, gogDescription)
        .firstOrNull { candidate -> candidate != null && isReadableDescription(candidate.value) }
    }
  }
}
