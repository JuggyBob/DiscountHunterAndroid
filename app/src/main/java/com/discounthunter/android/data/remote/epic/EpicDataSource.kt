package com.discounthunter.android.data.remote.epic

import com.discounthunter.android.data.remote.HtmlCleaner
import com.discounthunter.android.data.remote.NetworkHelper
import com.discounthunter.android.data.remote.StoreFetchResult
import com.discounthunter.android.domain.logic.PriceComparator
import com.discounthunter.android.domain.logic.StoreUrlValidator
import com.discounthunter.android.domain.model.MediaScreenshot
import com.discounthunter.android.domain.model.OfferFreeType
import com.discounthunter.android.domain.model.PriceInfo
import com.discounthunter.android.domain.model.SourcedValue
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreOffer
import com.discounthunter.android.domain.model.StoreRegion
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

data class EpicElementDetails(
  val offer: StoreOffer,
  val description: SourcedValue<String>?,
  val developers: SourcedValue<List<String>>?,
  val releaseDate: SourcedValue<String>?,
  val screenshots: List<MediaScreenshot>,
)

data class EpicParseStats(
  val rawElements: Int = 0,
  val parsedOffers: Int = 0,
  val parsedActiveFree: Int = 0,
  val parsedUpcomingFree: Int = 0,
  val parsedMysterySlots: Int = 0,
  val parsedPaidDiscounts: Int = 0,
  val excludedDemosOrTrials: Int = 0,
  val excludedPermanentlyFree: Int = 0,
  val excludedNonDiscounted: Int = 0,
  val excludedMissingFields: Int = 0,
  val deduplicatedAcrossPages: Int = 0,
)

data class EpicBatchOutcome(
  val result: StoreFetchResult<List<EpicElementDetails>>,
  val stats: EpicParseStats = EpicParseStats(),
  val pagesFetched: Int = 0,
  val reportedTotal: Int? = null,
  val partialFailureReason: String? = null,
  val notes: List<String> = emptyList(),
)

/**
 * Integrates with Epic Games Store public endpoints:
 * 1. Free Games Promotions CDN JSON:
 *    https://store-site-backend-static.ak.epicgames.com/freeGamesPromotions
 *    (with IPv4 Akamai fallback https://store-site-backend-static-ipv4.ak.epicgames.com/freeGamesPromotions)
 *    Returns active & upcoming weekly / daily free games and masked "Mystery Game" slots.
 * 2. Catalog GraphQL API:
 *    https://store.epicgames.com/graphql
 *    (with https://graphql.epicgames.com/graphql fallback on 403/5xx)
 *    Used with pagination for paid deals & keyword search. May be rate-limited or WAF-blocked
 *    depending on network/IP, which is reported honestly via StoreFetchResult / Partial status.
 */
class EpicDataSource(private val network: NetworkHelper) {

  private val demoOrTrialTitleRegex =
    Regex("""\b(demo|prologue|playtest|trial(?:\s+version)?|beta)\b""", RegexOption.IGNORE_CASE)

  suspend fun fetchFreeGamesPromotions(region: StoreRegion): StoreFetchResult<List<EpicElementDetails>> {
    return fetchFreeGamesPromotionsWithDiagnostics(region).result
  }

  suspend fun fetchFreeGamesPromotionsWithDiagnostics(region: StoreRegion): EpicBatchOutcome {
    val query =
      "locale=${region.epicLocale}&country=${region.countryCode}&allowCountries=${region.countryCode}"
    val primaryUrl = "$FREE_GAMES_CDN_PRIMARY?$query"
    val fallbackUrl = "$FREE_GAMES_CDN_FALLBACK?$query"
    val notes = mutableListOf<String>()

    var res = network.getString(StoreId.EPIC, primaryUrl)
    if (res is StoreFetchResult.Error) {
      val fallbackRes = network.getString(StoreId.EPIC, fallbackUrl)
      if (fallbackRes is StoreFetchResult.Success) {
        notes += "Used IPv4 freeGamesPromotions CDN fallback after primary error: ${res.message}"
        res = fallbackRes
      } else if (fallbackRes is StoreFetchResult.RateLimited) {
        res = fallbackRes
      }
    }

    return when (res) {
      is StoreFetchResult.Success -> {
        val parsed = parseFreeGamesJsonWithStats(res.data, region, res.fetchedAtEpochMs)
        parsed.copy(pagesFetched = 1, notes = notes + parsed.notes)
      }
      is StoreFetchResult.RateLimited -> EpicBatchOutcome(result = res, notes = notes)
      is StoreFetchResult.Offline -> EpicBatchOutcome(result = res, notes = notes)
      is StoreFetchResult.Error -> EpicBatchOutcome(result = res, notes = notes)
    }
  }

  suspend fun fetchCatalogDeals(region: StoreRegion): StoreFetchResult<List<EpicElementDetails>> {
    return fetchCatalogDealsWithDiagnostics(region).result
  }

  suspend fun fetchCatalogDealsWithDiagnostics(region: StoreRegion): EpicBatchOutcome {
    val collected = mutableListOf<EpicElementDetails>()
    val seenIds = mutableSetOf<String>()
    val notes = mutableListOf<String>()

    var rawTotal = 0
    var activeFreeCount = 0
    var upcomingFreeCount = 0
    var mysteryCount = 0
    var paidDiscountCount = 0
    var excludedDemos = 0
    var excludedPermFree = 0
    var excludedNonDisc = 0
    var excludedMissing = 0
    var deduped = 0

    var pagesFetched = 0
    var reportedTotal: Int? = null
    var latestFetchMs = 0L
    var activeEndpoint = GRAPHQL_PRIMARY
    var partialFailureReason: String? = null
    var nextStart = 0

    while (pagesFetched < MAX_CATALOG_PAGES) {
      val body = buildSearchStoreBody(
        keywords = "",
        onSale = true,
        count = CATALOG_PAGE_SIZE,
        start = nextStart,
        region = region,
      )

      var rawRes = network.postJson(StoreId.EPIC, activeEndpoint, body, GRAPHQL_HEADERS)
      if (rawRes is StoreFetchResult.Error &&
        activeEndpoint == GRAPHQL_PRIMARY &&
        (rawRes.httpCode == 403 || (rawRes.httpCode != null && rawRes.httpCode in 500..599))
      ) {
        val fallbackRes = network.postJson(StoreId.EPIC, GRAPHQL_FALLBACK, body, GRAPHQL_HEADERS)
        if (fallbackRes is StoreFetchResult.Success) {
          activeEndpoint = GRAPHQL_FALLBACK
          notes += "Switched Epic GraphQL requests to fallback endpoint after HTTP ${rawRes.httpCode}"
          rawRes = fallbackRes
        }
      }

      if (rawRes !is StoreFetchResult.Success) {
        if (pagesFetched == 0) {
          val failure: StoreFetchResult<List<EpicElementDetails>> =
            when (rawRes) {
              is StoreFetchResult.RateLimited -> rawRes
              is StoreFetchResult.Offline -> rawRes
              is StoreFetchResult.Error -> rawRes
            }
          return EpicBatchOutcome(result = failure, notes = notes)
        }
        partialFailureReason =
          "Loaded $pagesFetched page(s) (${collected.size} deals); page ${pagesFetched + 1} failed: ${describeError(rawRes)}"
        notes += partialFailureReason
        break
      }

      latestFetchMs = maxOf(latestFetchMs, rawRes.fetchedAtEpochMs)
      val pageParsed =
        parseGraphQlPage(
          json = rawRes.data,
          region = region,
          fetchedAtMs = rawRes.fetchedAtEpochMs,
          fromCatalogDeals = true,
          nowEpochMs = System.currentTimeMillis(),
        )

      if (pageParsed.errorMessage != null) {
        if (pagesFetched == 0) {
          return EpicBatchOutcome(
            result = StoreFetchResult.Error(StoreId.EPIC, pageParsed.errorMessage),
            notes = notes,
          )
        }
        partialFailureReason =
          "Loaded $pagesFetched page(s) (${collected.size} deals); page ${pagesFetched + 1} parse error: ${pageParsed.errorMessage}"
        notes += partialFailureReason
        break
      }

      pagesFetched++
      if (pageParsed.pagingTotal != null) {
        reportedTotal = pageParsed.pagingTotal
      }

      rawTotal += pageParsed.stats.rawElements
      excludedDemos += pageParsed.stats.excludedDemosOrTrials
      excludedPermFree += pageParsed.stats.excludedPermanentlyFree
      excludedNonDisc += pageParsed.stats.excludedNonDiscounted
      excludedMissing += pageParsed.stats.excludedMissingFields

      var addedThisPage = 0
      for (item in pageParsed.items) {
        if (seenIds.add(item.offer.storeItemId)) {
          collected += item
          addedThisPage++
          when {
            item.offer.isMysteryUnannounced -> mysteryCount++
            item.offer.price?.isTemporaryFreePromotion == true && item.offer.isScheduledUpcoming ->
              upcomingFreeCount++
            item.offer.price?.isTemporaryFreePromotion == true -> activeFreeCount++
            else -> paidDiscountCount++
          }
        } else {
          deduped++
        }
      }

      val rawCountThisPage = pageParsed.stats.rawElements
      nextStart += rawCountThisPage

      if (rawCountThisPage == 0) break
      if (pagesFetched > 1 && pageParsed.items.isNotEmpty() && addedThisPage == 0) {
        notes += "Stopped pagination at page $pagesFetched after duplicate page response"
        break
      }
      val total = reportedTotal
      if (total != null && nextStart >= total) break
      if (total == null && rawCountThisPage < CATALOG_PAGE_SIZE) break
      if (pagesFetched == MAX_CATALOG_PAGES && total != null && nextStart < total) {
        partialFailureReason =
          "Loaded $nextStart of $total Epic catalog entries (pagination cap $MAX_CATALOG_PAGES pages)"
        notes += partialFailureReason
        break
      }
    }

    val stats =
      EpicParseStats(
        rawElements = rawTotal,
        parsedOffers = collected.size,
        parsedActiveFree = activeFreeCount,
        parsedUpcomingFree = upcomingFreeCount,
        parsedMysterySlots = mysteryCount,
        parsedPaidDiscounts = paidDiscountCount,
        excludedDemosOrTrials = excludedDemos,
        excludedPermanentlyFree = excludedPermFree,
        excludedNonDiscounted = excludedNonDisc,
        excludedMissingFields = excludedMissing,
        deduplicatedAcrossPages = deduped,
      )

    return EpicBatchOutcome(
      result = StoreFetchResult.Success(collected, latestFetchMs.takeIf { it > 0L } ?: System.currentTimeMillis()),
      stats = stats,
      pagesFetched = pagesFetched,
      reportedTotal = reportedTotal,
      partialFailureReason = partialFailureReason,
      notes = notes,
    )
  }

  suspend fun searchGames(query: String, region: StoreRegion): StoreFetchResult<List<EpicElementDetails>> {
    val cleanQuery = query.trim()
    val body =
      buildSearchStoreBody(
        keywords = cleanQuery,
        onSale = false,
        count = 40,
        start = 0,
        region = region,
      )
    var res = network.postJson(StoreId.EPIC, GRAPHQL_PRIMARY, body, GRAPHQL_HEADERS)
    if (res is StoreFetchResult.Error &&
      (res.httpCode == 403 || (res.httpCode != null && res.httpCode in 500..599))
    ) {
      val fallback = network.postJson(StoreId.EPIC, GRAPHQL_FALLBACK, body, GRAPHQL_HEADERS)
      if (fallback is StoreFetchResult.Success) {
        res = fallback
      }
    }
    return when (res) {
      is StoreFetchResult.Success -> parseGraphQlElements(res.data, region, res.fetchedAtEpochMs)
      is StoreFetchResult.RateLimited -> res
      is StoreFetchResult.Offline -> res
      is StoreFetchResult.Error -> res
    }
  }

  private fun buildSearchStoreBody(
    keywords: String,
    onSale: Boolean,
    count: Int,
    start: Int,
    region: StoreRegion,
  ): String {
    val queryString =
      """
      query searchStoreQuery(
        ${'$'}allowCountries: String,
        ${'$'}category: String,
        ${'$'}count: Int,
        ${'$'}country: String!,
        ${'$'}keywords: String,
        ${'$'}locale: String,
        ${'$'}onSale: Boolean,
        ${'$'}sortBy: String,
        ${'$'}sortDir: String,
        ${'$'}start: Int,
        ${'$'}withPrice: Boolean = true
      ) {
        Catalog {
          searchStore(
            allowCountries: ${'$'}allowCountries
            category: ${'$'}category
            count: ${'$'}count
            country: ${'$'}country
            keywords: ${'$'}keywords
            locale: ${'$'}locale
            onSale: ${'$'}onSale
            sortBy: ${'$'}sortBy
            sortDir: ${'$'}sortDir
            start: ${'$'}start
          ) {
            elements {
              title
              id
              namespace
              description
              effectiveDate
              offerType
              productSlug
              urlSlug
              catalogNs { mappings(pageType: "productHome") { pageSlug pageType } }
              offerMappings { pageSlug pageType }
              seller { id name }
              keyImages { type url }
              categories { path }
              promotions {
                promotionalOffers {
                  promotionalOffers {
                    startDate
                    endDate
                    discountSetting { discountPercentage }
                  }
                }
                upcomingPromotionalOffers {
                  promotionalOffers {
                    startDate
                    endDate
                    discountSetting { discountPercentage }
                  }
                }
              }
              price(country: ${'$'}country) @include(if: ${'$'}withPrice) {
                totalPrice {
                  discountPrice
                  originalPrice
                  currencyCode
                  currencyInfo { decimals }
                  fmtPrice { originalPrice discountPrice intermediatePrice }
                }
                lineOffers {
                  appliedRules {
                    discountSetting { discountPercentage }
                    endDate
                  }
                }
              }
            }
            paging {
              count
              total
            }
          }
        }
      }
      """.trimIndent()

    val variables =
      JSONObject().apply {
        put("allowCountries", region.countryCode)
        put("category", "games/edition/base|games/edition|bundles/games")
        put("count", count)
        put("country", region.countryCode)
        put("locale", region.epicLocale)
        if (keywords.isNotBlank()) put("keywords", keywords)
        if (onSale) put("onSale", true)
        put("sortBy", if (keywords.isNotBlank()) "relevancy" else "effectiveDate")
        put("sortDir", "DESC")
        put("start", start)
        put("withPrice", true)
      }

    return JSONObject().apply {
      put("query", queryString)
      put("variables", variables)
    }.toString()
  }

  internal fun parseFreeGamesJson(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
    nowEpochMs: Long = System.currentTimeMillis(),
  ): StoreFetchResult<List<EpicElementDetails>> {
    return parseFreeGamesJsonWithStats(json, region, fetchedAtMs, nowEpochMs).result
  }

  internal fun parseFreeGamesJsonWithStats(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
    nowEpochMs: Long = System.currentTimeMillis(),
  ): EpicBatchOutcome {
    return try {
      val root = JSONObject(json)
      val searchStore =
        root.optJSONObject("data")?.optJSONObject("Catalog")?.optJSONObject("searchStore")
      val elements =
        searchStore?.optJSONArray("elements")
          ?: return EpicBatchOutcome(
            result = StoreFetchResult.Error(StoreId.EPIC, "Epic free games feed missing catalog elements")
          )

      val pagingTotal = searchStore.optJSONObject("paging")?.optInt("total")?.takeIf { it > 0 }
      val outcome =
        parseElementsArray(
          elements = elements,
          region = region,
          fetchedAtMs = fetchedAtMs,
          fromFreeFeed = true,
          fromCatalogDeals = false,
          nowEpochMs = nowEpochMs,
        )
      EpicBatchOutcome(
        result = StoreFetchResult.Success(outcome.items, fetchedAtMs),
        stats = outcome.stats,
        pagesFetched = 1,
        reportedTotal = pagingTotal ?: elements.length(),
      )
    } catch (e: Exception) {
      EpicBatchOutcome(
        result = StoreFetchResult.Error(StoreId.EPIC, "Failed to parse Epic free games: ${e.localizedMessage}")
      )
    }
  }

  internal fun parseGraphQlElements(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
    fromCatalogDeals: Boolean = false,
    nowEpochMs: Long = System.currentTimeMillis(),
  ): StoreFetchResult<List<EpicElementDetails>> {
    val page = parseGraphQlPage(json, region, fetchedAtMs, fromCatalogDeals, nowEpochMs)
    return if (page.errorMessage != null) {
      StoreFetchResult.Error(StoreId.EPIC, page.errorMessage)
    } else {
      StoreFetchResult.Success(page.items, fetchedAtMs)
    }
  }

  private data class ParsedGraphQlPage(
    val items: List<EpicElementDetails>,
    val stats: EpicParseStats,
    val pagingTotal: Int?,
    val errorMessage: String? = null,
  )

  private fun parseGraphQlPage(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
    fromCatalogDeals: Boolean,
    nowEpochMs: Long,
  ): ParsedGraphQlPage {
    return try {
      val root = JSONObject(json)
      val searchStore =
        root.optJSONObject("data")?.optJSONObject("Catalog")?.optJSONObject("searchStore")
      val elements = searchStore?.optJSONArray("elements")
      if (elements == null) {
        val gqlErr =
          root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")?.takeIf { it.isNotBlank() }
        return ParsedGraphQlPage(
          items = emptyList(),
          stats = EpicParseStats(),
          pagingTotal = null,
          errorMessage = gqlErr ?: "Epic catalog returned no elements",
        )
      }

      val pagingTotal =
        searchStore.optJSONObject("paging")?.let { p ->
          if (p.has("total")) p.optInt("total") else null
        }

      val outcome =
        parseElementsArray(
          elements = elements,
          region = region,
          fetchedAtMs = fetchedAtMs,
          fromFreeFeed = false,
          fromCatalogDeals = fromCatalogDeals,
          nowEpochMs = nowEpochMs,
        )
      ParsedGraphQlPage(
        items = outcome.items,
        stats = outcome.stats,
        pagingTotal = pagingTotal,
      )
    } catch (e: Exception) {
      ParsedGraphQlPage(
        items = emptyList(),
        stats = EpicParseStats(),
        pagingTotal = null,
        errorMessage = "Failed to parse Epic catalog: ${e.localizedMessage}",
      )
    }
  }

  private data class ParsedArrayOutcome(
    val items: List<EpicElementDetails>,
    val stats: EpicParseStats,
  )

  private enum class ExclusionReason {
    MISSING_FIELDS,
    DEMO_OR_TRIAL,
    PERMANENTLY_FREE,
    NON_DISCOUNTED,
  }

  private sealed interface ElementParseOutcome {
    data class Included(val item: EpicElementDetails) : ElementParseOutcome
    data class Excluded(val reason: ExclusionReason) : ElementParseOutcome
  }

  private fun parseElementsArray(
    elements: JSONArray,
    region: StoreRegion,
    fetchedAtMs: Long,
    fromFreeFeed: Boolean,
    fromCatalogDeals: Boolean,
    nowEpochMs: Long,
  ): ParsedArrayOutcome {
    val results = mutableListOf<EpicElementDetails>()
    var activeFree = 0
    var upcomingFree = 0
    var mystery = 0
    var paidDiscount = 0
    var excludedDemos = 0
    var excludedPermFree = 0
    var excludedNonDisc = 0
    var excludedMissing = 0

    for (i in 0 until elements.length()) {
      val el = elements.optJSONObject(i)
      if (el == null) {
        excludedMissing++
        continue
      }
      when (val out = parseElement(el, region, fetchedAtMs, fromFreeFeed, fromCatalogDeals, nowEpochMs)) {
        is ElementParseOutcome.Included -> {
          results += out.item
          val offer = out.item.offer
          when {
            offer.isMysteryUnannounced -> mystery++
            offer.price?.isTemporaryFreePromotion == true && offer.isScheduledUpcoming -> upcomingFree++
            offer.price?.isTemporaryFreePromotion == true -> activeFree++
            offer.price?.isDiscounted == true -> paidDiscount++
          }
        }
        is ElementParseOutcome.Excluded -> {
          when (out.reason) {
            ExclusionReason.MISSING_FIELDS -> excludedMissing++
            ExclusionReason.DEMO_OR_TRIAL -> excludedDemos++
            ExclusionReason.PERMANENTLY_FREE -> excludedPermFree++
            ExclusionReason.NON_DISCOUNTED -> excludedNonDisc++
          }
        }
      }
    }

    return ParsedArrayOutcome(
      items = results,
      stats =
        EpicParseStats(
          rawElements = elements.length(),
          parsedOffers = results.size,
          parsedActiveFree = activeFree,
          parsedUpcomingFree = upcomingFree,
          parsedMysterySlots = mystery,
          parsedPaidDiscounts = paidDiscount,
          excludedDemosOrTrials = excludedDemos,
          excludedPermanentlyFree = excludedPermFree,
          excludedNonDiscounted = excludedNonDisc,
          excludedMissingFields = excludedMissing,
        ),
    )
  }

  private fun parseElement(
    el: JSONObject,
    region: StoreRegion,
    fetchedAtMs: Long,
    fromFreeFeed: Boolean,
    fromCatalogDeals: Boolean,
    nowEpochMs: Long,
  ): ElementParseOutcome {
    val rawTitle = el.optString("title").trim()
    val id = el.optString("id").trim()
    val ns = el.optString("namespace").trim()
    if (id.isEmpty() || rawTitle.isEmpty()) {
      return ElementParseOutcome.Excluded(ExclusionReason.MISSING_FIELDS)
    }

    val offerType = el.optString("offerType")
    val slug = resolvePageSlug(el)
    val isMystery =
      offerType.equals("MYSTERY", ignoreCase = true) ||
        rawTitle.contains("mystery game", ignoreCase = true) ||
        rawTitle.contains("vault game", ignoreCase = true) ||
        (fromFreeFeed && slug == null && rawTitle.contains("mystery", ignoreCase = true))

    val priceWrapper = el.optJSONObject("price")
    val priceObj = priceWrapper?.optJSONObject("totalPrice")
    val currency =
      priceObj?.optString("currencyCode")?.ifBlank { region.currencyCode } ?: region.currencyCode
    val currencyDecimals =
      priceObj?.optJSONObject("currencyInfo")?.let { info ->
        if (info.has("decimals")) info.optInt("decimals") else null
      }
    val originalMinor = priceObj?.optLong("originalPrice", -1L) ?: -1L
    val discountMinor = priceObj?.optLong("discountPrice", -1L) ?: -1L
    val fmtObj = priceObj?.optJSONObject("fmtPrice")
    val fmtOrig = fmtObj?.optString("originalPrice")?.takeIf { it.isNotBlank() && it != "0" }
    val fmtDisc = fmtObj?.optString("discountPrice")?.takeIf { it.isNotBlank() }

    val isDemoOrTrial =
      offerType.equals("DEMO", ignoreCase = true) ||
        (originalMinor <= 0L && demoOrTrialTitleRegex.containsMatchIn(rawTitle))

    if (isDemoOrTrial && (fromFreeFeed || fromCatalogDeals)) {
      return ElementParseOutcome.Excluded(ExclusionReason.DEMO_OR_TRIAL)
    }

    val promoSelection =
      selectPromoWindows(
        promotions = el.optJSONObject("promotions"),
        lineOffers = priceWrapper?.optJSONArray("lineOffers"),
        nowEpochMs = nowEpochMs,
      )

    val activeFreePromo =
      promoSelection.activeWindow?.takeIf { it.discountPercentage == 0 }
    val upcomingFreePromo =
      promoSelection.upcomingWindow?.takeIf { it.discountPercentage == 0 }

    val isDiscountedToZero = discountMinor == 0L && originalMinor > 0L
    val isCurrentlyPaidDiscount = discountMinor in 1L until originalMinor
    val isTemporaryGiveaway =
      !isMystery &&
        !isDemoOrTrial &&
        (activeFreePromo != null ||
          isDiscountedToZero ||
          ((fromFreeFeed || discountMinor == 0L) && upcomingFreePromo != null && !isCurrentlyPaidDiscount))

    val isPermanentlyFree = !isMystery && !isDemoOrTrial && !isTemporaryGiveaway && discountMinor == 0L

    if (fromFreeFeed && !isMystery && !isTemporaryGiveaway) {
      return ElementParseOutcome.Excluded(
        if (isPermanentlyFree) ExclusionReason.PERMANENTLY_FREE else ExclusionReason.NON_DISCOUNTED
      )
    }

    if (fromCatalogDeals) {
      if (isPermanentlyFree) {
        return ElementParseOutcome.Excluded(ExclusionReason.PERMANENTLY_FREE)
      }
      if (!isTemporaryGiveaway && (originalMinor <= 0L || discountMinor < 0L || discountMinor >= originalMinor)) {
        return ElementParseOutcome.Excluded(ExclusionReason.NON_DISCOUNTED)
      }
    }

    val chosenWindow =
      when {
        isMystery -> promoSelection.activeWindow ?: promoSelection.upcomingWindow
        isTemporaryGiveaway -> activeFreePromo ?: upcomingFreePromo ?: promoSelection.activeWindow
        else -> promoSelection.activeWindow ?: promoSelection.lineOfferWindow
      }

    val isScheduledUpcoming =
      when {
        isMystery -> promoSelection.activeWindow == null && promoSelection.upcomingWindow != null
        isTemporaryGiveaway -> activeFreePromo == null && !isDiscountedToZero && upcomingFreePromo != null
        else -> false
      }

    val freeType =
      when {
        isMystery -> OfferFreeType.NONE
        isDemoOrTrial && discountMinor == 0L -> OfferFreeType.DEMO_OR_TRIAL
        isTemporaryGiveaway -> OfferFreeType.TEMPORARY_GIVEAWAY
        isPermanentlyFree -> OfferFreeType.PERMANENTLY_FREE_OR_F2P
        else -> OfferFreeType.NONE
      }

    val computedDiscountPct =
      when {
        isTemporaryGiveaway -> 100
        originalMinor > 0L && discountMinor in 0L until originalMinor ->
          (((originalMinor - discountMinor) * 100L) / originalMinor).toInt().coerceIn(1, 99)
        else -> 0
      }

    val priceInfo =
      when {
        isMystery -> null
        isTemporaryGiveaway ->
          PriceInfo(
            amountMinorUnits = 0L,
            originalAmountMinorUnits = originalMinor.takeIf { it > 0L },
            currencyCode = currency,
            formattedFinal = "Free",
            formattedOriginal =
              fmtOrig ?: originalMinor.takeIf { it > 0L }?.let {
                PriceComparator.formatCurrency(it, currency, currencyDecimals)
              },
            discountPercent = 100,
            isConfirmedFree = true,
            regionCode = region.countryCode,
            freeType = OfferFreeType.TEMPORARY_GIVEAWAY,
          )
        discountMinor == 0L ->
          PriceInfo(
            amountMinorUnits = 0L,
            originalAmountMinorUnits = null,
            currencyCode = currency,
            formattedFinal =
              if (freeType == OfferFreeType.DEMO_OR_TRIAL) "Demo" else "Free to Play",
            formattedOriginal = null,
            discountPercent = 0,
            isConfirmedFree = false,
            regionCode = region.countryCode,
            freeType = freeType,
          )
        discountMinor > 0L ->
          PriceInfo(
            amountMinorUnits = discountMinor,
            originalAmountMinorUnits = originalMinor.takeIf { it > discountMinor },
            currencyCode = currency,
            formattedFinal =
              fmtDisc ?: PriceComparator.formatCurrency(discountMinor, currency, currencyDecimals),
            formattedOriginal =
              fmtOrig ?: originalMinor.takeIf { it > discountMinor }?.let {
                PriceComparator.formatCurrency(it, currency, currencyDecimals)
              },
            discountPercent = computedDiscountPct,
            isConfirmedFree = false,
            regionCode = region.countryCode,
            freeType = OfferFreeType.NONE,
          )
        else -> null
      }

    val keyImages = el.optJSONArray("keyImages")
    val coverUrl = pickBestKeyImage(keyImages)
    val screenshots = extractScreenshots(keyImages)

    val localePath = region.epicLocale.ifBlank { "en-US" }
    val candidateUrl =
      when {
        isMystery -> "https://store.epicgames.com/$localePath/free-games"
        !slug.isNullOrBlank() && slug.startsWith("bundles/", ignoreCase = true) ->
          "https://store.epicgames.com/$localePath/$slug"
        !slug.isNullOrBlank() && offerType.equals("BUNDLE", ignoreCase = true) ->
          "https://store.epicgames.com/$localePath/bundles/$slug"
        !slug.isNullOrBlank() -> "https://store.epicgames.com/$localePath/p/$slug"
        else -> null
      }
    val verifiedUrl =
      StoreUrlValidator.sanitizeVerifiedUrl(
        store = StoreId.EPIC,
        rawUrl = candidateUrl,
        isMysteryUnannounced = isMystery,
      )

    val displayTitle =
      if (isMystery) "Mystery Offer — Not announced yet" else rawTitle

    val offer =
      StoreOffer(
        store = StoreId.EPIC,
        storeItemId = id,
        storeSlug = slug,
        epicNamespace = ns.ifBlank { null },
        title = displayTitle,
        coverImageUrl = coverUrl,
        price = priceInfo,
        storePageUrl = verifiedUrl,
        offerWindowStartEpochMs = chosenWindow?.startMs,
        offerWindowEndEpochMs = chosenWindow?.endMs,
        isScheduledUpcoming = isScheduledUpcoming,
        isMysteryUnannounced = isMystery,
        fetchedAtEpochMs = fetchedAtMs,
      )

    val desc =
      if (isMystery) null
      else
        HtmlCleaner.cleanHtmlToPlainText(el.optString("description"))
          ?.takeIf { HtmlCleaner.isValidReadableDescription(it) }
          ?.let { SourcedValue(it, StoreId.EPIC) }
    val sellerName =
      el.optJSONObject("seller")?.optString("name")?.trim()?.takeIf { it.isNotEmpty() }
    val developers = sellerName?.let { SourcedValue(listOf(it), StoreId.EPIC) }
    val effDate =
      el.optString("effectiveDate").trim().takeIf { it.isNotEmpty() }?.take(10)?.let {
        SourcedValue(it, StoreId.EPIC)
      }

    return ElementParseOutcome.Included(
      EpicElementDetails(
        offer = offer,
        description = desc,
        developers = developers,
        releaseDate = effDate,
        screenshots = screenshots,
      )
    )
  }

  private data class PromoWindow(
    val startMs: Long?,
    val endMs: Long?,
    val discountPercentage: Int?,
  )

  private data class PromoSelection(
    val activeWindow: PromoWindow?,
    val upcomingWindow: PromoWindow?,
    val lineOfferWindow: PromoWindow?,
  )

  private fun selectPromoWindows(
    promotions: JSONObject?,
    lineOffers: JSONArray?,
    nowEpochMs: Long,
  ): PromoSelection {
    val allCandidates = mutableListOf<PromoWindow>()
    collectPromoWindows(promotions?.optJSONArray("promotionalOffers"), allCandidates)
    collectPromoWindows(promotions?.optJSONArray("upcomingPromotionalOffers"), allCandidates)

    val activePool =
      allCandidates.filter { w ->
        val started = w.startMs == null || w.startMs <= nowEpochMs
        val notEnded = w.endMs == null || w.endMs >= nowEpochMs
        started && notEnded
      }
    val upcomingPool =
      allCandidates.filter { w ->
        w.startMs != null && w.startMs > nowEpochMs
      }

    val active =
      activePool.firstOrNull { it.discountPercentage == 0 } ?: activePool.firstOrNull()
    val upcoming =
      upcomingPool
        .sortedBy { it.startMs ?: Long.MAX_VALUE }
        .let { list -> list.firstOrNull { it.discountPercentage == 0 } ?: list.firstOrNull() }

    val lineWindow = extractLineOfferWindow(lineOffers, nowEpochMs)
    return PromoSelection(activeWindow = active, upcomingWindow = upcoming, lineOfferWindow = lineWindow)
  }

  private fun collectPromoWindows(outerArray: JSONArray?, out: MutableList<PromoWindow>) {
    if (outerArray == null || outerArray.length() == 0) return
    for (i in 0 until outerArray.length()) {
      val group = outerArray.optJSONObject(i) ?: continue
      val offers = group.optJSONArray("promotionalOffers") ?: continue
      for (j in 0 until offers.length()) {
        val o = offers.optJSONObject(j) ?: continue
        val startMs = parseIsoToEpochMs(o.optString("startDate"))
        val endMs = parseIsoToEpochMs(o.optString("endDate"))
        val discPct =
          o.optJSONObject("discountSetting")?.let { ds ->
            if (ds.has("discountPercentage")) ds.optInt("discountPercentage") else null
          }
        if (startMs != null || endMs != null) {
          out += PromoWindow(startMs = startMs, endMs = endMs, discountPercentage = discPct)
        }
      }
    }
  }

  private fun extractLineOfferWindow(lineOffers: JSONArray?, nowEpochMs: Long): PromoWindow? {
    if (lineOffers == null || lineOffers.length() == 0) return null
    val candidates = mutableListOf<PromoWindow>()
    for (i in 0 until lineOffers.length()) {
      val line = lineOffers.optJSONObject(i) ?: continue
      val rules = line.optJSONArray("appliedRules") ?: continue
      for (j in 0 until rules.length()) {
        val rule = rules.optJSONObject(j) ?: continue
        val endMs = parseIsoToEpochMs(rule.optString("endDate"))
        val discPct =
          rule.optJSONObject("discountSetting")?.let { ds ->
            if (ds.has("discountPercentage")) ds.optInt("discountPercentage") else null
          }
        if (endMs != null && endMs >= nowEpochMs) {
          candidates += PromoWindow(startMs = null, endMs = endMs, discountPercentage = discPct)
        }
      }
    }
    return candidates.minByOrNull { it.endMs ?: Long.MAX_VALUE }
  }

  private fun parseIsoToEpochMs(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    return runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
  }

  private fun resolvePageSlug(el: JSONObject): String? {
    fun sanitizeSlug(raw: String?): String? {
      val clean = raw?.trim()?.trimStart('/')?.removeSuffix("/home")?.trim() ?: return null
      if (clean.isEmpty() || clean.equals("null", true) || clean == "[]" || clean.equals("home", true)) {
        return null
      }
      return clean
    }

    val mappings = el.optJSONObject("catalogNs")?.optJSONArray("mappings")
    if (mappings != null) {
      for (i in 0 until mappings.length()) {
        val m = mappings.optJSONObject(i) ?: continue
        if (m.optString("pageType").equals("productHome", ignoreCase = true)) {
          val pageSlug = sanitizeSlug(m.optString("pageSlug"))
          if (pageSlug != null) return pageSlug
        }
      }
      for (i in 0 until mappings.length()) {
        val m = mappings.optJSONObject(i) ?: continue
        val pageSlug = sanitizeSlug(m.optString("pageSlug"))
        if (pageSlug != null) return pageSlug
      }
    }
    val offerMappings = el.optJSONArray("offerMappings")
    if (offerMappings != null) {
      for (i in 0 until offerMappings.length()) {
        val m = offerMappings.optJSONObject(i) ?: continue
        if (m.optString("pageType").equals("productHome", ignoreCase = true)) {
          val pageSlug = sanitizeSlug(m.optString("pageSlug"))
          if (pageSlug != null) return pageSlug
        }
      }
      for (i in 0 until offerMappings.length()) {
        val m = offerMappings.optJSONObject(i) ?: continue
        val pageSlug = sanitizeSlug(m.optString("pageSlug"))
        if (pageSlug != null) return pageSlug
      }
    }
    sanitizeSlug(el.optString("productSlug"))?.let { return it }
    sanitizeSlug(el.optString("urlSlug"))?.let { return it }
    return null
  }

  private fun pickBestKeyImage(keyImages: JSONArray?): String? {
    if (keyImages == null) return null
    val preferredOrder =
      listOf("OfferImageWide", "DieselStoreFrontWide", "Thumbnail", "OfferImageTall", "DieselGameBox")
    val byType = mutableMapOf<String, String>()
    var fallback: String? = null
    for (i in 0 until keyImages.length()) {
      val img = keyImages.optJSONObject(i) ?: continue
      val type = img.optString("type")
      val url = img.optString("url").trim()
      if (url.isNotEmpty()) {
        byType[type] = url
        if (fallback == null) fallback = url
      }
    }
    for (pref in preferredOrder) {
      val match = byType[pref]
      if (match != null) return match
    }
    return fallback
  }

  private fun extractScreenshots(keyImages: JSONArray?): List<MediaScreenshot> {
    if (keyImages == null) return emptyList()
    val allowedTypes = setOf("OfferImageWide", "DieselStoreFrontWide", "featuredMedia", "Screenshot")
    return buildList {
      val seen = mutableSetOf<String>()
      for (i in 0 until keyImages.length()) {
        val img = keyImages.optJSONObject(i) ?: continue
        val type = img.optString("type")
        val url = img.optString("url").trim()
        if (url.isNotEmpty() && (type in allowedTypes || type.contains("Wide", true)) && seen.add(url)) {
          add(MediaScreenshot(thumbnailUrl = url, fullUrl = url, source = StoreId.EPIC))
        }
      }
    }
  }

  private fun describeError(res: StoreFetchResult<*>): String {
    return when (res) {
      is StoreFetchResult.RateLimited -> res.message
      is StoreFetchResult.Offline -> res.message
      is StoreFetchResult.Error -> res.message
      is StoreFetchResult.Success -> "OK"
    }
  }

  companion object {
    const val FREE_GAMES_CDN_PRIMARY =
      "https://store-site-backend-static.ak.epicgames.com/freeGamesPromotions"
    const val FREE_GAMES_CDN_FALLBACK =
      "https://store-site-backend-static-ipv4.ak.epicgames.com/freeGamesPromotions"
    const val GRAPHQL_PRIMARY = "https://store.epicgames.com/graphql"
    const val GRAPHQL_FALLBACK = "https://graphql.epicgames.com/graphql"
    const val CATALOG_PAGE_SIZE = 40
    const val MAX_CATALOG_PAGES = 15

    private val GRAPHQL_HEADERS =
      mapOf(
        "Referer" to "https://store.epicgames.com/",
        "Origin" to "https://store.epicgames.com",
      )
  }
}
