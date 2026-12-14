package com.discounthunter.android.data.remote.steam

import com.discounthunter.android.data.remote.HtmlCleaner
import com.discounthunter.android.data.remote.NetworkHelper
import com.discounthunter.android.data.remote.StoreFetchResult
import com.discounthunter.android.domain.logic.PriceComparator
import com.discounthunter.android.domain.logic.StoreUrlValidator
import com.discounthunter.android.domain.logic.SystemRequirementsParser
import com.discounthunter.android.domain.model.MediaScreenshot
import com.discounthunter.android.domain.model.MediaTrailer
import com.discounthunter.android.domain.model.OfferFreeType
import com.discounthunter.android.domain.model.PriceInfo
import com.discounthunter.android.domain.model.SourcedValue
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreOffer
import com.discounthunter.android.domain.model.StoreRegion
import com.discounthunter.android.domain.model.SystemRequirements
import java.math.BigDecimal
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject

data class SteamAppDetailsPayload(
  val appId: String,
  val title: String,
  val coverUrl: String?,
  val description: SourcedValue<String>?,
  val genres: SourcedValue<List<String>>?,
  val developers: SourcedValue<List<String>>?,
  val publishers: SourcedValue<List<String>>?,
  val releaseDate: SourcedValue<String>?,
  val platforms: SourcedValue<List<String>>?,
  val systemRequirements: SystemRequirements?,
  val trailers: List<MediaTrailer>,
  val screenshots: List<MediaScreenshot>,
  val offer: StoreOffer?,
)

data class SteamBatchOutcome(
  val result: StoreFetchResult<List<StoreOffer>>,
  val pagesFetched: Int = 0,
  val partialFailureReason: String? = null,
)

/**
 * Integrates with Steam's public Storefront endpoints:
 * - https://store.steampowered.com/api/featuredcategories
 * - https://store.steampowered.com/api/featured
 * - https://store.steampowered.com/search/results/?specials=1&maxprice=free&json=1
 * - https://store.steampowered.com/search/results/?specials=1&json=1 (paginated)
 * - https://store.steampowered.com/api/storesearch
 * - https://store.steampowered.com/api/appdetails
 */
class SteamDataSource(private val network: NetworkHelper) {

  private val demoOrTrialTitleRegex =
    Regex("""\b(demo|prologue|playtest|trial(?:\s+version)?|benchmark)\b""", RegexOption.IGNORE_CASE)

  private val searchRowRegex =
    Regex("""<a\b([^>]*\bsearch_result_row\b[^>]*)>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
  private val hrefAttrRegex = Regex("""\bhref="([^"]+)"""", RegexOption.IGNORE_CASE)
  private val appIdAttrRegex = Regex("""\bdata-ds-appid="([^"]+)"""", RegexOption.IGNORE_CASE)
  private val pkgIdAttrRegex = Regex("""\bdata-ds-packageid="([^"]+)"""", RegexOption.IGNORE_CASE)
  private val bundleIdAttrRegex = Regex("""\bdata-ds-bundleid="([^"]+)"""", RegexOption.IGNORE_CASE)
  private val titleSpanRegex =
    Regex("""<span\b[^>]*\bclass="[^"]*\btitle\b[^"]*"[^>]*>([\s\S]*?)</span>""", RegexOption.IGNORE_CASE)
  private val imgSrcRegex = Regex("""<img\b[^>]*\bsrc="([^"]+)"""", RegexOption.IGNORE_CASE)
  private val discountAttrRegex = Regex("""\bdata-discount="(\d+)"""", RegexOption.IGNORE_CASE)
  private val priceFinalAttrRegex = Regex("""\bdata-price-final="(\d+)"""", RegexOption.IGNORE_CASE)
  private val discountPctDivRegex =
    Regex("""<div\b[^>]*\bclass="[^"]*\bdiscount_pct\b[^"]*"[^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
  private val origPriceDivRegex =
    Regex("""<div\b[^>]*\bclass="[^"]*\bdiscount_original_price\b[^"]*"[^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
  private val finalPriceDivRegex =
    Regex("""<div\b[^>]*\bclass="[^"]*\bdiscount_final_price\b[^"]*"[^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
  private val anyTagRegex = Regex("""<[^>]+>""")

  suspend fun fetchFeaturedDeals(region: StoreRegion): StoreFetchResult<List<StoreOffer>> {
    return fetchFeaturedDealsWithDiagnostics(region).result
  }

  /**
   * Combines Steam's featured categories, featured capsules, free-specials search (`specials=1&maxprice=free`),
   * and paginated storefront specials so active 100%-off giveaways and non-carousel deals are not missed.
   */
  suspend fun fetchFeaturedDealsWithDiagnostics(region: StoreRegion): SteamBatchOutcome {
    val mergedById = linkedMapOf<String, StoreOffer>()
    val failureNotes = mutableListOf<String>()
    var firstFailure: StoreFetchResult<List<StoreOffer>>? = null
    var pagesFetched = 0
    var latestFetchMs = 0L
    var anyFeedSucceeded = false

    fun mergeOffers(offers: List<StoreOffer>, fetchMs: Long) {
      anyFeedSucceeded = true
      pagesFetched++
      latestFetchMs = maxOf(latestFetchMs, fetchMs)
      for (offer in offers) {
        val existing = mergedById[offer.storeItemId]
        if (existing == null || isBetterSteamOffer(offer, existing)) {
          mergedById[offer.storeItemId] = offer
        }
      }
    }

    // 1. Featured categories (specials, top_sellers, new_releases, spotlight slots)
    val categoriesUrl =
      "https://store.steampowered.com/api/featuredcategories?cc=${region.countryCode}&l=${region.steamLanguage}"
    when (val res = network.getString(StoreId.STEAM, categoriesUrl)) {
      is StoreFetchResult.Success -> {
        when (val parsed = parseFeaturedCategories(res.data, region, res.fetchedAtEpochMs)) {
          is StoreFetchResult.Success -> mergeOffers(parsed.data, res.fetchedAtEpochMs)
          is StoreFetchResult.Error -> {
            if (firstFailure == null) firstFailure = parsed
            failureNotes += parsed.message
          }
          is StoreFetchResult.RateLimited -> {
            if (firstFailure == null) firstFailure = parsed
            failureNotes += parsed.message
          }
          is StoreFetchResult.Offline -> {
            if (firstFailure == null) firstFailure = parsed
            failureNotes += parsed.message
          }
        }
      }
      is StoreFetchResult.RateLimited -> {
        if (firstFailure == null) firstFailure = res
        failureNotes += res.message
      }
      is StoreFetchResult.Offline -> {
        if (firstFailure == null) firstFailure = res
        failureNotes += res.message
      }
      is StoreFetchResult.Error -> {
        if (firstFailure == null) firstFailure = res
        failureNotes += res.message
      }
    }

    // 2. Featured capsules (large_capsules, featured_win/mac/linux)
    val featuredUrl =
      "https://store.steampowered.com/api/featured/?cc=${region.countryCode}&l=${region.steamLanguage}"
    when (val res = network.getString(StoreId.STEAM, featuredUrl)) {
      is StoreFetchResult.Success -> {
        when (val parsed = parseFeaturedJson(res.data, region, res.fetchedAtEpochMs)) {
          is StoreFetchResult.Success -> mergeOffers(parsed.data, res.fetchedAtEpochMs)
          is StoreFetchResult.Error -> failureNotes += parsed.message
          is StoreFetchResult.RateLimited -> failureNotes += parsed.message
          is StoreFetchResult.Offline -> failureNotes += parsed.message
        }
      }
      is StoreFetchResult.RateLimited -> {
        if (firstFailure == null) firstFailure = res
        failureNotes += res.message
      }
      is StoreFetchResult.Offline -> {
        if (firstFailure == null) firstFailure = res
        failureNotes += res.message
      }
      is StoreFetchResult.Error -> {
        if (firstFailure == null) firstFailure = res
        failureNotes += res.message
      }
    }

    // 3. Dedicated free-specials search (catches all active 100%-off Steam giveaways outside featured slots)
    val freeSpecialsUrl =
      "https://store.steampowered.com/search/results/?query=&specials=1&maxprice=free&start=0&count=$SEARCH_PAGE_SIZE&infinite=1&json=1&cc=${region.countryCode}&l=${region.steamLanguage}"
    when (val res = network.getString(StoreId.STEAM, freeSpecialsUrl)) {
      is StoreFetchResult.Success -> {
        val page = parseSearchResultsPage(res.data, region, res.fetchedAtEpochMs)
        if (page.errorMessage == null) {
          mergeOffers(page.offers, res.fetchedAtEpochMs)
        } else {
          failureNotes += page.errorMessage
        }
      }
      is StoreFetchResult.RateLimited -> {
        if (firstFailure == null) firstFailure = res
        failureNotes += res.message
      }
      is StoreFetchResult.Offline -> {
        if (firstFailure == null) firstFailure = res
        failureNotes += res.message
      }
      is StoreFetchResult.Error -> {
        if (firstFailure == null) firstFailure = res
        failureNotes += res.message
      }
    }

    // 4. Paginated Steam specials search (expands beyond the ~10 featuredcategories specials)
    var start = 0
    for (pageIdx in 0 until MAX_SPECIALS_SEARCH_PAGES) {
      val specialsUrl =
        "https://store.steampowered.com/search/results/?query=&specials=1&start=$start&count=$SEARCH_PAGE_SIZE&infinite=1&json=1&cc=${region.countryCode}&l=${region.steamLanguage}"
      when (val res = network.getString(StoreId.STEAM, specialsUrl)) {
        is StoreFetchResult.Success -> {
          val page = parseSearchResultsPage(res.data, region, res.fetchedAtEpochMs)
          if (page.errorMessage != null) {
            failureNotes += page.errorMessage
            break
          }
          mergeOffers(page.offers, res.fetchedAtEpochMs)
          val total = page.totalCount ?: 0
          val pageSize = page.pageSize.takeIf { it > 0 } ?: SEARCH_PAGE_SIZE
          start += pageSize
          if (!page.hasHtml || page.rowCount == 0 || (total > 0 && start >= total)) {
            break
          }
        }
        is StoreFetchResult.RateLimited -> {
          if (firstFailure == null) firstFailure = res
          failureNotes += res.message
          break
        }
        is StoreFetchResult.Offline -> {
          if (firstFailure == null) firstFailure = res
          failureNotes += res.message
          break
        }
        is StoreFetchResult.Error -> {
          if (firstFailure == null) firstFailure = res
          failureNotes += res.message
          break
        }
      }
    }

    if (!anyFeedSucceeded) {
      val failure =
        firstFailure
          ?: StoreFetchResult.Error(StoreId.STEAM, "Steam storefront feeds unavailable")
      return SteamBatchOutcome(result = failure, pagesFetched = pagesFetched)
    }

    val partialReason =
      failureNotes.firstOrNull()?.let { note ->
        "Loaded ${mergedById.size} Steam offers across $pagesFetched feed(s); $note"
      }

    return SteamBatchOutcome(
      result =
        StoreFetchResult.Success(
          data = mergedById.values.toList(),
          fetchedAtEpochMs = latestFetchMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
        ),
      pagesFetched = pagesFetched,
      partialFailureReason = partialReason,
    )
  }

  suspend fun searchGames(query: String, region: StoreRegion): StoreFetchResult<List<StoreOffer>> {
    val encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
    val url =
      "https://store.steampowered.com/api/storesearch?term=$encoded&l=${region.steamLanguage}&cc=${region.countryCode}"
    return when (val res = network.getString(StoreId.STEAM, url)) {
      is StoreFetchResult.Success -> parseStoreSearch(res.data, region, res.fetchedAtEpochMs)
      is StoreFetchResult.RateLimited -> res
      is StoreFetchResult.Offline -> res
      is StoreFetchResult.Error -> res
    }
  }

  suspend fun fetchAppDetails(
    appId: String,
    region: StoreRegion,
  ): StoreFetchResult<SteamAppDetailsPayload> {
    val url =
      "https://store.steampowered.com/api/appdetails?appids=$appId&cc=${region.countryCode}&l=${region.steamLanguage}"
    return when (val res = network.getString(StoreId.STEAM, url)) {
      is StoreFetchResult.Success -> parseAppDetails(appId, res.data, region, res.fetchedAtEpochMs)
      is StoreFetchResult.RateLimited -> res
      is StoreFetchResult.Offline -> res
      is StoreFetchResult.Error -> res
    }
  }

  internal fun parseFeaturedCategories(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
  ): StoreFetchResult<List<StoreOffer>> {
    return try {
      val root = JSONObject(json)
      val merged = linkedMapOf<String, StoreOffer>()

      val preferredOrder = listOf("specials", "top_sellers", "new_releases", "coming_soon")
      val allKeys = buildList {
        preferredOrder.forEach { if (root.has(it)) add(it) }
        val iter = root.keys()
        while (iter.hasNext()) {
          val k = iter.next()
          if (k !in preferredOrder) add(k)
        }
      }

      for (categoryKey in allKeys) {
        val catObj = root.optJSONObject(categoryKey) ?: continue
        val items = catObj.optJSONArray("items") ?: continue
        parseItemArray(items, categoryKey == "specials", region, fetchedAtMs, merged)
      }
      StoreFetchResult.Success(merged.values.toList(), fetchedAtMs)
    } catch (e: Exception) {
      StoreFetchResult.Error(StoreId.STEAM, "Failed to parse Steam deals: ${e.localizedMessage}")
    }
  }

  internal fun parseFeaturedJson(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
  ): StoreFetchResult<List<StoreOffer>> {
    return try {
      val root = JSONObject(json)
      val merged = linkedMapOf<String, StoreOffer>()
      val arrayKeys = listOf("large_capsules", "featured_win", "featured_mac", "featured_linux")
      for (key in arrayKeys) {
        val arr = root.optJSONArray(key) ?: continue
        parseItemArray(arr, forceSpecial = false, region, fetchedAtMs, merged)
      }
      root.optJSONObject("specials")?.optJSONArray("items")?.let { specials ->
        parseItemArray(specials, forceSpecial = true, region, fetchedAtMs, merged)
      }
      StoreFetchResult.Success(merged.values.toList(), fetchedAtMs)
    } catch (e: Exception) {
      StoreFetchResult.Error(StoreId.STEAM, "Failed to parse Steam featured feed: ${e.localizedMessage}")
    }
  }

  internal fun parseSearchResultsJson(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
  ): StoreFetchResult<List<StoreOffer>> {
    val page = parseSearchResultsPage(json, region, fetchedAtMs)
    return if (page.errorMessage != null) {
      StoreFetchResult.Error(StoreId.STEAM, page.errorMessage)
    } else {
      StoreFetchResult.Success(page.offers, fetchedAtMs)
    }
  }

  private data class ParsedSearchPage(
    val offers: List<StoreOffer>,
    val rowCount: Int,
    val pageSize: Int,
    val totalCount: Int?,
    val hasHtml: Boolean,
    val errorMessage: String? = null,
  )

  private fun parseSearchResultsPage(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
  ): ParsedSearchPage {
    return try {
      val root = JSONObject(json)
      if (root.has("success") && root.optInt("success", 1) != 1) {
        return ParsedSearchPage(
          offers = emptyList(),
          rowCount = 0,
          pageSize = 0,
          totalCount = null,
          hasHtml = false,
          errorMessage = "Steam search returned unsuccessful status",
        )
      }
      val hasHtml = root.has("results_html")
      val html = root.optString("results_html", "")
      val pageSize = root.optInt("pagesize", 0)
      val totalCount = if (root.has("total_count")) root.optInt("total_count") else null

      if (html.isBlank()) {
        return ParsedSearchPage(
          offers = emptyList(),
          rowCount = 0,
          pageSize = pageSize,
          totalCount = totalCount,
          hasHtml = hasHtml,
        )
      }

      val offers = linkedMapOf<String, StoreOffer>()
      var matchedRows = 0

      for (match in searchRowRegex.findAll(html)) {
        matchedRows++
        val attrs = match.groupValues[1]
        val body = match.groupValues[2]

        val rawUrl = hrefAttrRegex.find(attrs)?.groupValues?.getOrNull(1)?.trim()
        val verifiedUrl = StoreUrlValidator.sanitizeVerifiedUrl(StoreId.STEAM, rawUrl)

        val appIdAttr = appIdAttrRegex.find(attrs)?.groupValues?.getOrNull(1)?.trim()
        val pkgIdAttr = pkgIdAttrRegex.find(attrs)?.groupValues?.getOrNull(1)?.trim()
        val bundleIdAttr = bundleIdAttrRegex.find(attrs)?.groupValues?.getOrNull(1)?.trim()

        val (kind, rawId) =
          resolveKindAndIdFromSearchRow(
            rawUrl = rawUrl,
            appIdAttr = appIdAttr,
            pkgIdAttr = pkgIdAttr,
            bundleIdAttr = bundleIdAttr,
          ) ?: continue

        val storeItemId = if (kind == "app") rawId else "$kind:$rawId"
        val rawTitle =
          titleSpanRegex.find(body)?.groupValues?.getOrNull(1)
            ?.replace(anyTagRegex, "")
            ?.let { HtmlCleaner.decodeEntities(it) }
            ?.trim()
            ?.takeIf { it.isNotEmpty() } ?: continue

        val isDemoTitle = demoOrTrialTitleRegex.containsMatchIn(rawTitle)

        val discountAttr = discountAttrRegex.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val discountTextPct =
          discountPctDivRegex.find(body)?.groupValues?.getOrNull(1)
            ?.replace(anyTagRegex, "")
            ?.let { Regex("""(\d+)""").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
        val discountPct = (discountAttr ?: discountTextPct ?: 0).coerceAtLeast(0)

        val origText =
          origPriceDivRegex.find(body)?.groupValues?.getOrNull(1)
            ?.replace(anyTagRegex, "")
            ?.let { HtmlCleaner.decodeEntities(it) }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val finalText =
          finalPriceDivRegex.find(body)?.groupValues?.getOrNull(1)
            ?.replace(anyTagRegex, "")
            ?.let { HtmlCleaner.decodeEntities(it) }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        val finalAttrMinor = priceFinalAttrRegex.find(body)?.groupValues?.getOrNull(1)?.toLongOrNull()
        val parsedFinalFromText = finalText?.let { parseSteamPriceTextToMinor(it, region.currencyCode) }
        val finalMinor =
          when {
            finalAttrMinor != null -> finalAttrMinor
            finalText != null && isFreeLabel(finalText) && (discountPct >= 100 || origText != null) -> 0L
            parsedFinalFromText != null -> parsedFinalFromText
            else -> continue
          }

        val origMinor = origText?.let { parseSteamPriceTextToMinor(it, region.currencyCode) }

        val isTempGiveaway =
          !isDemoTitle &&
            finalMinor == 0L &&
            (discountPct >= 100 || (origText != null && (origMinor ?: 1L) > 0L))
        if (finalMinor == 0L && !isTempGiveaway) continue

        val isPaidDeal = finalMinor > 0L && discountPct > 0
        if (!isTempGiveaway && !isPaidDeal) continue

        val coverUrl =
          if (kind == "app") {
            "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/$rawId/header.jpg"
          } else {
            imgSrcRegex.find(body)?.groupValues?.getOrNull(1)?.trim()?.ifBlank { null }
          }

        val priceInfo =
          PriceInfo(
            amountMinorUnits = finalMinor,
            originalAmountMinorUnits = origMinor?.takeIf { it > finalMinor },
            currencyCode = region.currencyCode,
            formattedFinal =
              if (isTempGiveaway) {
                "Free"
              } else {
                finalText ?: PriceComparator.formatCurrency(finalMinor, region.currencyCode)
              },
            formattedOriginal =
              origText ?: origMinor?.takeIf { it > finalMinor }?.let {
                PriceComparator.formatCurrency(it, region.currencyCode)
              },
            discountPercent = if (isTempGiveaway) 100 else discountPct,
            isConfirmedFree = isTempGiveaway,
            regionCode = region.countryCode,
            freeType = if (isTempGiveaway) OfferFreeType.TEMPORARY_GIVEAWAY else OfferFreeType.NONE,
          )

        val fallbackUrl = "https://store.steampowered.com/$kind/$rawId/"
        val finalUrl = verifiedUrl ?: StoreUrlValidator.sanitizeVerifiedUrl(StoreId.STEAM, fallbackUrl)

        val candidate =
          StoreOffer(
            store = StoreId.STEAM,
            storeItemId = storeItemId,
            title = rawTitle,
            coverImageUrl = coverUrl,
            price = priceInfo,
            storePageUrl = finalUrl,
            fetchedAtEpochMs = fetchedAtMs,
          )
        val existing = offers[storeItemId]
        if (existing == null || isBetterSteamOffer(candidate, existing)) {
          offers[storeItemId] = candidate
        }
      }

      ParsedSearchPage(
        offers = offers.values.toList(),
        rowCount = matchedRows,
        pageSize = pageSize,
        totalCount = totalCount,
        hasHtml = hasHtml,
      )
    } catch (e: Exception) {
      ParsedSearchPage(
        offers = emptyList(),
        rowCount = 0,
        pageSize = 0,
        totalCount = null,
        hasHtml = false,
        errorMessage = "Failed to parse Steam search specials: ${e.localizedMessage}",
      )
    }
  }

  private fun parseItemArray(
    items: JSONArray,
    forceSpecial: Boolean,
    region: StoreRegion,
    fetchedAtMs: Long,
    out: LinkedHashMap<String, StoreOffer>,
  ) {
    for (i in 0 until items.length()) {
      val item = items.optJSONObject(i) ?: continue
      val idNum = item.optInt("id", -1)
      if (idNum <= 0) continue
      val rawId = idNum.toString()
      val headerRaw = item.optString("header_image").trim()
      val largeCap = item.optString("large_capsule_image").trim()
      val smallCap = item.optString("small_capsule_image").trim()
      val kind = resolveSteamEntityKind(item, listOf(headerRaw, largeCap, smallCap))
      val storeItemId = if (kind == "app") rawId else "$kind:$rawId"

      val name = item.optString("name").trim()
      if (name.isEmpty()) continue
      val isDemoTitle = demoOrTrialTitleRegex.containsMatchIn(name)

      val discounted = item.optBoolean("discounted", false)
      val discountPct = item.optInt("discount_percent", 0)
      val finalPrice =
        if (item.has("final_price") && !item.isNull("final_price")) item.optLong("final_price", -1L)
        else -1L
      val originalPrice =
        if (item.has("original_price") && !item.isNull("original_price")) {
          item.optLong("original_price", -1L)
        } else -1L
      val currency = item.optString("currency").ifBlank { region.currencyCode }

      if (finalPrice < 0L) continue

      // Exclude permanently free / F2P / demo listings (finalPrice == 0 without a non-demo 100% giveaway)
      val isTempGiveaway =
        !isDemoTitle &&
          finalPrice == 0L &&
          ((originalPrice > 0L && (discountPct == 100 || discounted)) ||
            (discounted && discountPct == 100))
      if (finalPrice == 0L && !isTempGiveaway) continue

      val isPaidDeal = finalPrice > 0L && ((discounted && discountPct > 0) || forceSpecial)
      if (!isTempGiveaway && !isPaidDeal) continue

      val priceInfo =
        PriceInfo(
          amountMinorUnits = finalPrice,
          originalAmountMinorUnits = originalPrice.takeIf { it > 0L },
          currencyCode = currency,
          formattedFinal =
            if (isTempGiveaway) "Free" else PriceComparator.formatCurrency(finalPrice, currency),
          formattedOriginal =
            originalPrice
              .takeIf { it > finalPrice }
              ?.let { PriceComparator.formatCurrency(it, currency) },
          discountPercent = if (isTempGiveaway) 100 else if (discounted) discountPct else 0,
          isConfirmedFree = isTempGiveaway,
          regionCode = region.countryCode,
          freeType = if (isTempGiveaway) OfferFreeType.TEMPORARY_GIVEAWAY else OfferFreeType.NONE,
        )

      val expSec = item.optLong("discount_expiration", 0L)
      val headerImg =
        headerRaw
          .ifBlank { largeCap }
          .ifBlank { smallCap }
          .ifBlank {
            if (kind == "app") {
              "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/$rawId/header.jpg"
            } else ""
          }
          .ifBlank { null }

      val rawUrl =
        item.optString("url").trim().takeIf { it.isNotBlank() }
          ?: "https://store.steampowered.com/$kind/$rawId/"
      val verifiedUrl = StoreUrlValidator.sanitizeVerifiedUrl(StoreId.STEAM, rawUrl)

      val offer =
        StoreOffer(
          store = StoreId.STEAM,
          storeItemId = storeItemId,
          title = name,
          coverImageUrl = headerImg,
          price = priceInfo,
          storePageUrl = verifiedUrl,
          offerWindowStartEpochMs = null,
          offerWindowEndEpochMs = expSec.takeIf { it > 0L }?.times(1000L),
          fetchedAtEpochMs = fetchedAtMs,
        )

      val existing = out[storeItemId]
      if (existing == null || isBetterSteamOffer(offer, existing)) {
        out[storeItemId] = offer
      }
    }
  }

  private fun resolveKindAndIdFromSearchRow(
    rawUrl: String?,
    appIdAttr: String?,
    pkgIdAttr: String?,
    bundleIdAttr: String?,
  ): Pair<String, String>? {
    if (!rawUrl.isNullOrBlank()) {
      Regex("""/bundle/(\d+)""").find(rawUrl)?.groupValues?.getOrNull(1)?.let {
        return "bundle" to it
      }
      Regex("""/sub/(\d+)""").find(rawUrl)?.groupValues?.getOrNull(1)?.let {
        return "sub" to it
      }
      Regex("""/app/(\d+)""").find(rawUrl)?.groupValues?.getOrNull(1)?.let {
        return "app" to it
      }
    }
    bundleIdAttr?.split(',')?.firstOrNull()?.trim()?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
      ?.let { return "bundle" to it }
    pkgIdAttr?.split(',')?.firstOrNull()?.trim()?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
      ?.let { return "sub" to it }
    appIdAttr?.split(',')?.firstOrNull()?.trim()?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
      ?.let { return "app" to it }
    return null
  }

  private fun parseSteamPriceTextToMinor(text: String, currencyCode: String): Long? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    if (isFreeLabel(trimmed)) return 0L

    var cleaned = trimmed.replace(Regex("""[^0-9.,]"""), "")
    if (cleaned.isEmpty()) return null

    // Handle 1.234,56 vs 1,234.56 vs 9,99
    cleaned =
      when {
        cleaned.contains(',') && cleaned.contains('.') -> {
          if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
            cleaned.replace(".", "").replace(',', '.')
          } else {
            cleaned.replace(",", "")
          }
        }
        cleaned.contains(',') -> {
          val afterComma = cleaned.substringAfterLast(',')
          if (afterComma.length in 1..2) {
            cleaned.replace(',', '.')
          } else {
            cleaned.replace(",", "")
          }
        }
        else -> cleaned
      }

    return runCatching {
      val dec = BigDecimal(cleaned)
      if (currencyCode.equals("JPY", ignoreCase = true)) {
        dec.toLong()
      } else {
        dec.multiply(BigDecimal(100)).toLong()
      }
    }.getOrNull()
  }

  private fun isFreeLabel(text: String): Boolean {
    val lower = text.trim().lowercase()
    return lower == "free" || lower.contains("free to keep") || lower == "kostenlos" || lower == "gratuit"
  }

  private fun isBetterSteamOffer(candidate: StoreOffer, existing: StoreOffer): Boolean {
    val cTempFree = candidate.price?.isTemporaryFreePromotion == true
    val eTempFree = existing.price?.isTemporaryFreePromotion == true
    if (cTempFree != eTempFree) return cTempFree

    if ((candidate.offerWindowEndEpochMs != null) != (existing.offerWindowEndEpochMs != null)) {
      return candidate.offerWindowEndEpochMs != null
    }

    val cPrice = candidate.price
    val ePrice = existing.price
    if (cPrice != null && ePrice == null) return true
    if (cPrice == null && ePrice != null) return false
    if (cPrice != null && ePrice != null) {
      if (cPrice.discountPercent != ePrice.discountPercent) {
        return cPrice.discountPercent > ePrice.discountPercent
      }
      if (cPrice.amountMinorUnits != ePrice.amountMinorUnits) {
        return cPrice.amountMinorUnits < ePrice.amountMinorUnits
      }
    }
    return false
  }

  internal fun parseStoreSearch(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
  ): StoreFetchResult<List<StoreOffer>> {
    return try {
      val root = JSONObject(json)
      val items = root.optJSONArray("items") ?: JSONArray()
      val offers = mutableListOf<StoreOffer>()
      for (i in 0 until items.length()) {
        val item = items.optJSONObject(i) ?: continue
        val rawId = item.optInt("id", -1).takeIf { it > 0 }?.toString() ?: continue
        val name = item.optString("name").trim().takeIf { it.isNotEmpty() } ?: continue
        val tinyImage = item.optString("tiny_image").ifBlank { item.optString("logo") }.trim()
        val kind = resolveSteamEntityKind(item, listOf(tinyImage))
        val storeItemId = if (kind == "app") rawId else "$kind:$rawId"
        val coverImage =
          if (kind == "app") {
            "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/$rawId/header.jpg"
          } else {
            tinyImage.ifBlank { null }
          }

        val isDemo = demoOrTrialTitleRegex.containsMatchIn(name)
        val priceObj = item.optJSONObject("price")
        val priceInfo =
          if (priceObj != null) {
            val currency = priceObj.optString("currency").ifBlank { region.currencyCode }
            val initial = priceObj.optLong("initial", 0L)
            val finalVal = priceObj.optLong("final", -1L)
            val disc = priceObj.optInt("discount_percent", 0)
            if (finalVal >= 0L) {
              val isTempFree = finalVal == 0L && disc == 100 && initial > 0L && !isDemo
              val freeType =
                when {
                  isDemo && finalVal == 0L -> OfferFreeType.DEMO_OR_TRIAL
                  isTempFree -> OfferFreeType.TEMPORARY_GIVEAWAY
                  finalVal == 0L -> OfferFreeType.PERMANENTLY_FREE_OR_F2P
                  else -> OfferFreeType.NONE
                }
              val formattedFinal =
                when (freeType) {
                  OfferFreeType.TEMPORARY_GIVEAWAY -> "Free"
                  OfferFreeType.FREE_WEEKEND_OR_TRIAL -> "Free Weekend"
                  OfferFreeType.DEMO_OR_TRIAL -> "Demo"
                  OfferFreeType.PERMANENTLY_FREE_OR_F2P -> "Free to Play"
                  OfferFreeType.NONE -> PriceComparator.formatCurrency(finalVal, currency)
                }
              PriceInfo(
                amountMinorUnits = finalVal,
                originalAmountMinorUnits = initial.takeIf { it > finalVal },
                currencyCode = currency,
                formattedFinal = formattedFinal,
                formattedOriginal =
                  initial.takeIf { it > finalVal }?.let {
                    PriceComparator.formatCurrency(it, currency)
                  },
                discountPercent = disc,
                isConfirmedFree = isTempFree,
                regionCode = region.countryCode,
                freeType = freeType,
              )
            } else null
          } else {
            null
          }

        val rawUrl =
          item.optString("url").trim().takeIf { it.isNotBlank() }
            ?: "https://store.steampowered.com/$kind/$rawId/"
        val verifiedUrl = StoreUrlValidator.sanitizeVerifiedUrl(StoreId.STEAM, rawUrl)

        offers +=
          StoreOffer(
            store = StoreId.STEAM,
            storeItemId = storeItemId,
            title = name,
            coverImageUrl = coverImage,
            price = priceInfo,
            storePageUrl = verifiedUrl,
            fetchedAtEpochMs = fetchedAtMs,
          )
      }
      StoreFetchResult.Success(offers, fetchedAtMs)
    } catch (e: Exception) {
      StoreFetchResult.Error(StoreId.STEAM, "Failed to parse Steam search: ${e.localizedMessage}")
    }
  }

  private fun resolveSteamEntityKind(item: JSONObject, imageHints: List<String>): String {
    val rawUrl = item.optString("url").lowercase()
    when {
      rawUrl.contains("/sub/") -> return "sub"
      rawUrl.contains("/bundle/") -> return "bundle"
      rawUrl.contains("/app/") -> return "app"
    }

    val rawType = item.opt("type")
    when (rawType) {
      is Number ->
        when (rawType.toInt()) {
          1 -> return "sub"
          2 -> return "bundle"
          0 -> return "app"
        }
      is String ->
        when (rawType.trim().lowercase()) {
          "sub", "package" -> return "sub"
          "bundle" -> return "bundle"
          "app" -> return "app"
        }
    }

    for (hint in imageHints) {
      val lower = hint.lowercase()
      if (lower.contains("/subs/")) return "sub"
      if (lower.contains("/bundles/")) return "bundle"
      if (lower.contains("/apps/")) return "app"
    }
    return "app"
  }

  internal fun parseAppDetails(
    appId: String,
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
  ): StoreFetchResult<SteamAppDetailsPayload> {
    return try {
      val root = JSONObject(json)
      val appWrapper = root.optJSONObject(appId)
        ?: return StoreFetchResult.Error(StoreId.STEAM, "Steam app $appId not found in response")
      if (!appWrapper.optBoolean("success", false)) {
        return StoreFetchResult.Error(StoreId.STEAM, "Steam returned unavailable for app $appId")
      }
      val data = appWrapper.optJSONObject("data")
        ?: return StoreFetchResult.Error(StoreId.STEAM, "Steam details missing data block")

      val title = data.optString("name").trim()
      val appType = data.optString("type").trim()
      val coverUrl = data.optString("header_image").ifBlank { null }

      val candidateRawDescriptions =
        listOf(
          data.optString("about_the_game"),
          data.optString("detailed_description"),
          data.optString("short_description"),
        )
      val cleanedDesc =
        candidateRawDescriptions
          .asSequence()
          .mapNotNull { HtmlCleaner.cleanHtmlToPlainText(it) }
          .firstOrNull { HtmlCleaner.isValidReadableDescription(it) }
      val description = cleanedDesc?.let { SourcedValue(it, StoreId.STEAM) }

      val genresArr = data.optJSONArray("genres")
      val genresList =
        buildList {
          if (genresArr != null) {
            for (i in 0 until genresArr.length()) {
              val g = genresArr.optJSONObject(i)?.optString("description")?.trim()
              if (!g.isNullOrBlank()) add(g)
            }
          }
        }.takeIf { it.isNotEmpty() }?.let { SourcedValue(it, StoreId.STEAM) }

      val devs = jsonArrayToStringList(data.optJSONArray("developers"))?.let { SourcedValue(it, StoreId.STEAM) }
      val pubs = jsonArrayToStringList(data.optJSONArray("publishers"))?.let { SourcedValue(it, StoreId.STEAM) }

      val releaseObj = data.optJSONObject("release_date")
      val releaseDateStr =
        releaseObj?.optString("date")?.trim()?.takeIf { it.isNotEmpty() }?.let { dateText ->
          val label = if (releaseObj.optBoolean("coming_soon", false)) "Coming Soon ($dateText)" else dateText
          SourcedValue(label, StoreId.STEAM)
        }

      val platObj = data.optJSONObject("platforms")
      val platformList =
        buildList {
          if (platObj != null) {
            if (platObj.optBoolean("windows")) add("Windows")
            if (platObj.optBoolean("mac")) add("macOS")
            if (platObj.optBoolean("linux")) add("Linux")
          }
        }.takeIf { it.isNotEmpty() }?.let { SourcedValue(it, StoreId.STEAM) }

      val pcReq = data.optJSONObject("pc_requirements")
      val sysReq =
        SystemRequirementsParser.parse(
          minimumRaw = pcReq?.optString("minimum"),
          recommendedRaw = pcReq?.optString("recommended"),
          source = StoreId.STEAM,
        )

      val screenshots =
        buildList {
          val arr = data.optJSONArray("screenshots")
          if (arr != null) {
            for (i in 0 until arr.length()) {
              val s = arr.optJSONObject(i) ?: continue
              val thumb = s.optString("path_thumbnail").ifBlank { s.optString("path_full") }
              val full = s.optString("path_full").ifBlank { thumb }
              if (full.isNotBlank()) {
                add(MediaScreenshot(thumbnailUrl = thumb, fullUrl = full, source = StoreId.STEAM))
              }
            }
          }
        }

      val trailers =
        buildList {
          val movies = data.optJSONArray("movies")
          if (movies != null) {
            for (i in 0 until movies.length()) {
              val m = movies.optJSONObject(i) ?: continue
              val mName = m.optString("name").ifBlank { "Official Trailer" }
              val thumb = m.optString("thumbnail").ifBlank { null }
              val mp4Obj = m.optJSONObject("mp4")
              val webmObj = m.optJSONObject("webm")
              val mp4Url = mp4Obj?.optString("max")?.ifBlank { mp4Obj.optString("480") }?.ifBlank { null }
              val webmUrl = webmObj?.optString("max")?.ifBlank { webmObj.optString("480") }?.ifBlank { null }
              val hlsUrl = m.optString("hls_h264").ifBlank { null }

              val chosenUrl = mp4Url ?: hlsUrl ?: webmUrl
              if (!chosenUrl.isNullOrBlank()) {
                val safeUrl = chosenUrl.replace("http://", "https://")
                add(
                  MediaTrailer(
                    title = mName,
                    thumbnailUrl = thumb?.replace("http://", "https://"),
                    streamUrl = safeUrl,
                    source = StoreId.STEAM,
                    isHls = (mp4Url == null && hlsUrl != null),
                  )
                )
              }
            }
          }
        }

      val isFreeApp = data.optBoolean("is_free", false)
      val comingSoon = releaseObj?.optBoolean("coming_soon", false) == true
      val isDemo = appType.equals("demo", ignoreCase = true) || demoOrTrialTitleRegex.containsMatchIn(title)
      val priceOv = data.optJSONObject("price_overview")
      val priceInfo =
        when {
          priceOv != null -> {
            val curr = priceOv.optString("currency").ifBlank { region.currencyCode }
            val init = priceOv.optLong("initial", 0L)
            val fin = priceOv.optLong("final", 0L)
            val disc = priceOv.optInt("discount_percent", 0)
            val isTempGiveaway = fin == 0L && !comingSoon && !isDemo && init > 0L && disc == 100
            val freeType =
              when {
                isDemo && fin == 0L -> OfferFreeType.DEMO_OR_TRIAL
                isTempGiveaway -> OfferFreeType.TEMPORARY_GIVEAWAY
                fin == 0L -> OfferFreeType.PERMANENTLY_FREE_OR_F2P
                else -> OfferFreeType.NONE
              }
            val formattedFin =
              when (freeType) {
                OfferFreeType.TEMPORARY_GIVEAWAY -> "Free"
                OfferFreeType.FREE_WEEKEND_OR_TRIAL -> "Free Weekend"
                OfferFreeType.DEMO_OR_TRIAL -> "Demo"
                OfferFreeType.PERMANENTLY_FREE_OR_F2P -> "Free to Play"
                OfferFreeType.NONE ->
                  priceOv.optString("final_formatted").ifBlank {
                    PriceComparator.formatCurrency(fin, curr)
                  }
              }
            val formattedInit = priceOv.optString("initial_formatted").ifBlank { null }
            PriceInfo(
              amountMinorUnits = fin,
              originalAmountMinorUnits = init.takeIf { it > fin },
              currencyCode = curr,
              formattedFinal = formattedFin,
              formattedOriginal = formattedInit,
              discountPercent = disc,
              isConfirmedFree = isTempGiveaway,
              regionCode = region.countryCode,
              freeType = freeType,
            )
          }
          isFreeApp && !comingSoon -> {
            val freeType =
              if (isDemo) OfferFreeType.DEMO_OR_TRIAL else OfferFreeType.PERMANENTLY_FREE_OR_F2P
            PriceInfo(
              amountMinorUnits = 0L,
              originalAmountMinorUnits = null,
              currencyCode = region.currencyCode,
              formattedFinal = if (isDemo) "Demo" else "Free to Play",
              formattedOriginal = null,
              discountPercent = 0,
              isConfirmedFree = false,
              regionCode = region.countryCode,
              freeType = freeType,
            )
          }
          else -> null
        }

      val offer =
        if (title.isNotBlank()) {
          StoreOffer(
            store = StoreId.STEAM,
            storeItemId = appId,
            title = title,
            coverImageUrl = coverUrl,
            price = priceInfo,
            storePageUrl =
              StoreUrlValidator.sanitizeVerifiedUrl(
                StoreId.STEAM,
                "https://store.steampowered.com/app/$appId/",
              ),
            fetchedAtEpochMs = fetchedAtMs,
          )
        } else null

      StoreFetchResult.Success(
        SteamAppDetailsPayload(
          appId = appId,
          title = title,
          coverUrl = coverUrl,
          description = description,
          genres = genresList,
          developers = devs,
          publishers = pubs,
          releaseDate = releaseDateStr,
          platforms = platformList,
          systemRequirements = sysReq,
          trailers = trailers,
          screenshots = screenshots,
          offer = offer,
        ),
        fetchedAtMs,
      )
    } catch (e: Exception) {
      StoreFetchResult.Error(StoreId.STEAM, "Failed to parse Steam app details: ${e.localizedMessage}")
    }
  }

  private fun jsonArrayToStringList(arr: JSONArray?): List<String>? {
    if (arr == null || arr.length() == 0) return null
    return buildList {
      for (i in 0 until arr.length()) {
        val v = arr.optString(i).trim()
        if (v.isNotEmpty()) add(v)
      }
    }.takeIf { it.isNotEmpty() }
  }

  companion object {
    const val SEARCH_PAGE_SIZE = 50
    const val MAX_SPECIALS_SEARCH_PAGES = 3
  }
}
