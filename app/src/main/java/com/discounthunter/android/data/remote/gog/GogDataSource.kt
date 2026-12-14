package com.discounthunter.android.data.remote.gog

import com.discounthunter.android.data.remote.HtmlCleaner
import com.discounthunter.android.data.remote.NetworkHelper
import com.discounthunter.android.data.remote.StoreFetchResult
import com.discounthunter.android.domain.logic.PriceComparator
import com.discounthunter.android.domain.logic.StoreUrlValidator
import com.discounthunter.android.domain.model.MediaScreenshot
import com.discounthunter.android.domain.model.MediaTrailer
import com.discounthunter.android.domain.model.OfferFreeType
import com.discounthunter.android.domain.model.PriceInfo
import com.discounthunter.android.domain.model.SourcedValue
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreOffer
import com.discounthunter.android.domain.model.StoreRegion
import java.math.BigDecimal
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONArray
import org.json.JSONObject

data class GogCatalogItem(
  val offer: StoreOffer,
  val genres: SourcedValue<List<String>>?,
  val developers: SourcedValue<List<String>>?,
  val publishers: SourcedValue<List<String>>?,
  val releaseDate: SourcedValue<String>?,
  val platforms: SourcedValue<List<String>>?,
)

data class GogProductDetailsPayload(
  val productId: String,
  val description: SourcedValue<String>?,
  val screenshots: List<MediaScreenshot>,
  val trailers: List<MediaTrailer>,
  val platforms: SourcedValue<List<String>>?,
)

data class GogBatchOutcome(
  val result: StoreFetchResult<List<GogCatalogItem>>,
  val pagesFetched: Int = 0,
  val reportedTotal: Int? = null,
  val partialFailureReason: String? = null,
)

/**
 * Integrates with GOG's public Catalog & Product APIs:
 * - https://catalog.gog.com/v1/catalog (paginated across discount-sorted, zero-price, and bestselling feeds)
 * - https://api.gog.com/products/{id}?expand=description,screenshots,videos
 */
class GogDataSource(private val network: NetworkHelper) {

  private val demoOrTrialTitleRegex =
    Regex("""\b(demo|prologue|playtest|trial(?:\s+version)?)\b""", RegexOption.IGNORE_CASE)

  suspend fun fetchDeals(region: StoreRegion): StoreFetchResult<List<GogCatalogItem>> {
    return fetchDealsWithDiagnostics(region).result
  }

  /**
   * Queries GOG's public catalog across three complementary views so neither 100%-off giveaways
   * nor deep discounts ranked past bestseller #40 are dropped:
   * 1. Discount-sorted (`order=desc:discount&discounted=eq:true`) — puts all 100%-off giveaways first.
   * 2. Zero-price (`price=between:0,0`) — catches any temporary $0.00 giveaway omitted by discount sort,
   *    while parseGogPrice strictly marks base==0 non-discounted entries as PERMANENTLY_FREE_OR_F2P.
   * 3. Bestselling discounted (`order=desc:bestselling&discounted=eq:true`) across multiple pages.
   */
  suspend fun fetchDealsWithDiagnostics(region: StoreRegion): GogBatchOutcome {
    val mergedById = linkedMapOf<String, GogCatalogItem>()
    val failureNotes = mutableListOf<String>()
    var firstFailure: StoreFetchResult<List<GogCatalogItem>>? = null
    var pagesFetched = 0
    var reportedTotal: Int? = null
    var latestFetchMs = 0L
    var anyFeedSucceeded = false

    val feedSpecs =
      listOf(
        FeedSpec(
          name = "discount-sorted deals",
          maxPages = MAX_DISCOUNT_PAGES,
          urlForPage = { page ->
            "https://catalog.gog.com/v1/catalog?limit=$CATALOG_PAGE_SIZE&page=$page" +
              "&countryCode=${region.countryCode}&currencyCode=${region.currencyCode}" +
              "&locale=${region.gogLocale}&order=desc:discount&discounted=eq:true&productType=in:game,pack"
          },
        ),
        FeedSpec(
          name = "zero-price giveaway check",
          maxPages = MAX_FREE_PAGES,
          urlForPage = { page ->
            "https://catalog.gog.com/v1/catalog?limit=$CATALOG_PAGE_SIZE&page=$page" +
              "&countryCode=${region.countryCode}&currencyCode=${region.currencyCode}" +
              "&locale=${region.gogLocale}&price=between:0,0&productType=in:game,pack"
          },
        ),
        FeedSpec(
          name = "bestselling deals",
          maxPages = MAX_BESTSELLING_PAGES,
          urlForPage = { page ->
            "https://catalog.gog.com/v1/catalog?limit=$CATALOG_PAGE_SIZE&page=$page" +
              "&countryCode=${region.countryCode}&currencyCode=${region.currencyCode}" +
              "&locale=${region.gogLocale}&order=desc:bestselling&discounted=eq:true&productType=in:game,pack"
          },
        ),
      )

    for (spec in feedSpecs) {
      var page = 1
      while (page <= spec.maxPages) {
        val url = spec.urlForPage(page)
        when (val res = network.getString(StoreId.GOG, url)) {
          is StoreFetchResult.Success -> {
            val pageOutcome = parseCatalogPage(res.data, region, res.fetchedAtEpochMs)
            if (pageOutcome.errorMessage != null) {
              if (firstFailure == null) {
                firstFailure = StoreFetchResult.Error(StoreId.GOG, pageOutcome.errorMessage)
              }
              failureNotes += "${spec.name} page $page parse error: ${pageOutcome.errorMessage}"
              break
            }
            anyFeedSucceeded = true
            pagesFetched++
            latestFetchMs = maxOf(latestFetchMs, res.fetchedAtEpochMs)
            if (spec.name == "bestselling deals" && pageOutcome.totalResults != null) {
              reportedTotal = pageOutcome.totalResults
            }

            for (item in pageOutcome.items) {
              val id = item.offer.storeItemId
              val existing = mergedById[id]
              if (existing == null || isBetterGogItem(item, existing)) {
                mergedById[id] = item
              }
            }

            if (pageOutcome.rawCount == 0 || page >= pageOutcome.totalPages) {
              break
            }
            page++
          }
          is StoreFetchResult.RateLimited -> {
            if (firstFailure == null) firstFailure = res
            failureNotes += "${spec.name} page $page rate-limited: ${res.message}"
            break
          }
          is StoreFetchResult.Offline -> {
            if (firstFailure == null) firstFailure = res
            failureNotes += "${spec.name} page $page offline: ${res.message}"
            break
          }
          is StoreFetchResult.Error -> {
            if (firstFailure == null) firstFailure = res
            failureNotes += "${spec.name} page $page failed: ${res.message}"
            break
          }
        }
      }
    }

    if (!anyFeedSucceeded) {
      val failure =
        firstFailure
          ?: StoreFetchResult.Error(StoreId.GOG, "GOG catalog returned no readable pages")
      return GogBatchOutcome(result = failure, pagesFetched = pagesFetched)
    }

    val partialReason =
      failureNotes.firstOrNull()?.let { note ->
        "Loaded ${mergedById.size} GOG entries across $pagesFetched page(s); $note"
      }

    return GogBatchOutcome(
      result =
        StoreFetchResult.Success(
          data = mergedById.values.toList(),
          fetchedAtEpochMs = latestFetchMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
        ),
      pagesFetched = pagesFetched,
      reportedTotal = reportedTotal,
      partialFailureReason = partialReason,
    )
  }

  suspend fun searchGames(query: String, region: StoreRegion): StoreFetchResult<List<GogCatalogItem>> {
    val encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
    val url =
      "https://catalog.gog.com/v1/catalog?limit=24&page=1&countryCode=${region.countryCode}&currencyCode=${region.currencyCode}&locale=${region.gogLocale}&query=like:$encoded&productType=in:game,pack"
    return when (val res = network.getString(StoreId.GOG, url)) {
      is StoreFetchResult.Success -> parseCatalogResponse(res.data, region, res.fetchedAtEpochMs)
      is StoreFetchResult.RateLimited -> res
      is StoreFetchResult.Offline -> res
      is StoreFetchResult.Error -> res
    }
  }

  suspend fun fetchProductDetails(
    productId: String,
    region: StoreRegion,
  ): StoreFetchResult<GogProductDetailsPayload> {
    val url =
      "https://api.gog.com/products/$productId?expand=description,screenshots,videos&locale=${region.gogLocale}"
    return when (val res = network.getString(StoreId.GOG, url)) {
      is StoreFetchResult.Success -> parseProductDetails(productId, res.data, res.fetchedAtEpochMs)
      is StoreFetchResult.RateLimited -> res
      is StoreFetchResult.Offline -> res
      is StoreFetchResult.Error -> res
    }
  }

  internal fun parseCatalogResponse(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
  ): StoreFetchResult<List<GogCatalogItem>> {
    val parsed = parseCatalogPage(json, region, fetchedAtMs)
    return if (parsed.errorMessage != null) {
      StoreFetchResult.Error(StoreId.GOG, parsed.errorMessage)
    } else {
      StoreFetchResult.Success(parsed.items, fetchedAtMs)
    }
  }

  private data class ParsedCatalogPage(
    val items: List<GogCatalogItem>,
    val rawCount: Int,
    val totalPages: Int,
    val totalResults: Int?,
    val errorMessage: String? = null,
  )

  private fun parseCatalogPage(
    json: String,
    region: StoreRegion,
    fetchedAtMs: Long,
  ): ParsedCatalogPage {
    return try {
      val root = JSONObject(json)
      val products = root.optJSONArray("products") ?: JSONArray()
      val totalPages = root.optInt("pages", 1).coerceAtLeast(1)
      val totalResults =
        when {
          root.has("productCount") -> root.optInt("productCount").takeIf { it >= 0 }
          root.has("totalResults") -> root.optInt("totalResults").takeIf { it >= 0 }
          else -> null
        }
      val items = mutableListOf<GogCatalogItem>()

      for (i in 0 until products.length()) {
        val p = products.optJSONObject(i) ?: continue
        val id = p.opt("id")?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        val title = p.optString("title").trim().takeIf { it.isNotEmpty() } ?: continue
        val slug =
          p.optString("slug").trim().takeIf {
            it.isNotEmpty() && !it.equals("null", ignoreCase = true)
          }
        val productType = p.optString("productType").trim()
        val rawStoreLink =
          p.optString("storeLink").trim().takeIf { it.startsWith("http") }
            ?: slug?.let { "https://www.gog.com/en/game/$it" }
        val storeLink = StoreUrlValidator.sanitizeVerifiedUrl(StoreId.GOG, rawStoreLink)

        val coverUrl =
          formatGogImageUrl(
            p.optString("coverHorizontal").ifBlank { p.optString("coverVertical") },
            formatter = "product_card_v2_mobile_slider_639",
          )

        val isDemo =
          productType.equals("demo", ignoreCase = true) ||
            demoOrTrialTitleRegex.containsMatchIn(title)
        val priceObj = p.optJSONObject("price")
        val priceInfo = parseGogPrice(priceObj, region, isDemo)

        val genres = jsonArrayStrings(p.optJSONArray("genres"))?.let { SourcedValue(it, StoreId.GOG) }
        val devs = jsonArrayStrings(p.optJSONArray("developers"))?.let { SourcedValue(it, StoreId.GOG) }
        val pubs = jsonArrayStrings(p.optJSONArray("publishers"))?.let { SourcedValue(it, StoreId.GOG) }

        val releaseDate =
          p.optString("releaseDate").trim().takeIf { it.isNotEmpty() }?.let { rawDate ->
            val formatted =
              rawDate.toLongOrNull()?.let { epochSec ->
                Instant.ofEpochSecond(epochSec)
                  .atZone(ZoneId.systemDefault())
                  .toLocalDate()
                  .format(DateTimeFormatter.ISO_LOCAL_DATE)
              } ?: rawDate.take(10)
            SourcedValue(formatted, StoreId.GOG)
          }

        val osList =
          jsonArrayStrings(p.optJSONArray("operatingSystems"))
            ?.map { os ->
              when (os.lowercase()) {
                "windows" -> "Windows"
                "osx", "mac" -> "macOS"
                "linux" -> "Linux"
                else -> os.replaceFirstChar { it.uppercase() }
              }
            }
            ?.let { SourcedValue(it, StoreId.GOG) }

        val offer =
          StoreOffer(
            store = StoreId.GOG,
            storeItemId = id,
            storeSlug = slug,
            title = title,
            coverImageUrl = coverUrl,
            price = priceInfo,
            storePageUrl = storeLink,
            fetchedAtEpochMs = fetchedAtMs,
          )

        items +=
          GogCatalogItem(
            offer = offer,
            genres = genres,
            developers = devs,
            publishers = pubs,
            releaseDate = releaseDate,
            platforms = osList,
          )
      }
      ParsedCatalogPage(
        items = items,
        rawCount = products.length(),
        totalPages = totalPages,
        totalResults = totalResults,
      )
    } catch (e: Exception) {
      ParsedCatalogPage(
        items = emptyList(),
        rawCount = 0,
        totalPages = 1,
        totalResults = null,
        errorMessage = "Failed to parse GOG catalog: ${e.localizedMessage}",
      )
    }
  }

  internal fun parseProductDetails(
    productId: String,
    json: String,
    fetchedAtMs: Long,
  ): StoreFetchResult<GogProductDetailsPayload> {
    return try {
      val root = JSONObject(json)
      val rawDesc = root.opt("description")
      val combinedDesc =
        when (rawDesc) {
          is JSONObject -> {
            val cleanedLead =
              HtmlCleaner.cleanHtmlToPlainText(rawDesc.optString("lead"))
                ?.takeIf { HtmlCleaner.isValidReadableDescription(it) }
            val cleanedFull =
              HtmlCleaner.cleanHtmlToPlainText(rawDesc.optString("full"))
                ?.takeIf { HtmlCleaner.isValidReadableDescription(it) }
            when {
              cleanedLead != null && cleanedFull != null -> {
                if (cleanedFull.startsWith(cleanedLead, ignoreCase = true) ||
                  cleanedFull.contains(cleanedLead, ignoreCase = true)
                ) {
                  cleanedFull
                } else {
                  "$cleanedLead\n\n$cleanedFull"
                }
              }
              cleanedFull != null -> cleanedFull
              else -> cleanedLead
            }
          }
          is String -> {
            HtmlCleaner.cleanHtmlToPlainText(rawDesc)
              ?.takeIf { HtmlCleaner.isValidReadableDescription(it) }
          }
          else -> null
        } ?: HtmlCleaner.cleanHtmlToPlainText(root.optString("summary"))
          ?.takeIf { HtmlCleaner.isValidReadableDescription(it) }
      val cleanedDesc = combinedDesc?.let { SourcedValue(it, StoreId.GOG) }

      val screenshots =
        buildList {
          val arr = root.optJSONArray("screenshots")
          if (arr != null) {
            for (i in 0 until arr.length()) {
              val s = arr.optJSONObject(i) ?: continue
              val formattedImages = s.optJSONArray("formatted_images")
              var thumb: String? = null
              var full: String? = null
              if (formattedImages != null) {
                for (j in 0 until formattedImages.length()) {
                  val fi = formattedImages.optJSONObject(j) ?: continue
                  val fn = fi.optString("formatter_name")
                  val imgUrl = fi.optString("image_url").trim()
                  if (imgUrl.isNotEmpty()) {
                    if (fn.contains("640") || fn.contains("320")) thumb = imgUrl
                    if (fn.contains("1600") || fn.contains("1920") || fn.contains("bg")) full = imgUrl
                    if (full == null) full = imgUrl
                    if (thumb == null) thumb = imgUrl
                  }
                }
              }
              if (full == null) {
                val template = s.optString("image_url_template")
                if (template.isNotBlank()) {
                  full = formatGogImageUrl(template, "glx_bg_1920")
                  thumb = formatGogImageUrl(template, "product_card_v2_mobile_slider_639")
                }
              }
              if (!full.isNullOrBlank()) {
                add(
                  MediaScreenshot(
                    thumbnailUrl = thumb ?: full,
                    fullUrl = full,
                    source = StoreId.GOG,
                  )
                )
              }
            }
          }
        }

      val trailers =
        buildList {
          val vids = root.optJSONArray("videos")
          if (vids != null) {
            for (i in 0 until vids.length()) {
              val v = vids.optJSONObject(i) ?: continue
              val videoUrl = v.optString("video_url").trim()
              val thumbUrl = v.optString("thumbnail_url").trim().ifBlank { null }
              // GOG videos can sometimes be direct mp4/webm OR YouTube embed links; ExoPlayer plays direct streams.
              val isDirectVideo =
                videoUrl.endsWith(".mp4", ignoreCase = true) ||
                  videoUrl.endsWith(".webm", ignoreCase = true) ||
                  videoUrl.endsWith(".m3u8", ignoreCase = true)
              if (videoUrl.isNotBlank() && isDirectVideo) {
                add(
                  MediaTrailer(
                    title = "GOG Trailer ${i + 1}",
                    thumbnailUrl = thumbUrl?.let { normalizeProtocol(it) },
                    streamUrl = normalizeProtocol(videoUrl),
                    source = StoreId.GOG,
                    isHls = videoUrl.endsWith(".m3u8", ignoreCase = true),
                  )
                )
              }
            }
          }
        }

      val compatObj = root.optJSONObject("content_system_compatibility")
      val platforms =
        buildList {
          if (compatObj != null) {
            if (compatObj.optBoolean("windows")) add("Windows")
            if (compatObj.optBoolean("osx")) add("macOS")
            if (compatObj.optBoolean("linux")) add("Linux")
          }
        }.takeIf { it.isNotEmpty() }?.let { SourcedValue(it, StoreId.GOG) }

      StoreFetchResult.Success(
        GogProductDetailsPayload(
          productId = productId,
          description = cleanedDesc,
          screenshots = screenshots,
          trailers = trailers,
          platforms = platforms,
        ),
        fetchedAtMs,
      )
    } catch (e: Exception) {
      StoreFetchResult.Error(StoreId.GOG, "Failed to parse GOG product details: ${e.localizedMessage}")
    }
  }

  private fun parseGogPrice(priceObj: JSONObject?, region: StoreRegion, isDemo: Boolean): PriceInfo? {
    if (priceObj == null) return null
    val finalMoney = priceObj.optJSONObject("finalMoney")
    val baseMoney = priceObj.optJSONObject("baseMoney")
    val currency =
      finalMoney?.optString("currency")?.ifBlank { null }
        ?: priceObj.optString("currency").ifBlank { region.currencyCode }

    val finalStr =
      finalMoney?.optString("amount")?.ifBlank { null }
        ?: priceObj.optString("finalAmount").ifBlank { null }
        ?: priceObj.optString("final").ifBlank { null }
        ?: return null
    val baseStr =
      baseMoney?.optString("amount")?.ifBlank { null }
        ?: priceObj.optString("baseAmount").ifBlank { null }
        ?: priceObj.optString("base").ifBlank { null }

    val finalMinor = parseAmountToMinor(finalStr, currency) ?: return null
    val baseMinor = baseStr?.let { parseAmountToMinor(it, currency) }
    val isDiscounted = priceObj.optBoolean("isDiscounted", false)
    val discountPct = priceObj.optInt("discountPercentage", 0)
    val isZero = finalMinor == 0L
    val hasPositiveBase = (baseMinor ?: 0L) > 0L

    // Only a genuine 100%-off sale from a positive base price (or an explicit 100% discount flag)
    // is treated as a temporary giveaway; permanently free F2P titles remain excluded.
    val isTempGiveaway =
      isZero &&
        !isDemo &&
        (hasPositiveBase || (isDiscounted && discountPct >= 100))

    val freeType =
      when {
        isDemo && isZero -> OfferFreeType.DEMO_OR_TRIAL
        isTempGiveaway -> OfferFreeType.TEMPORARY_GIVEAWAY
        isZero -> OfferFreeType.PERMANENTLY_FREE_OR_F2P
        else -> OfferFreeType.NONE
      }
    val formattedFinal =
      when (freeType) {
        OfferFreeType.TEMPORARY_GIVEAWAY -> "Free"
        OfferFreeType.FREE_WEEKEND_OR_TRIAL -> "Free Weekend"
        OfferFreeType.DEMO_OR_TRIAL -> "Demo"
        OfferFreeType.PERMANENTLY_FREE_OR_F2P -> "Free to Play"
        OfferFreeType.NONE -> PriceComparator.formatCurrency(finalMinor, currency)
      }

    val computedDiscountPct =
      when {
        isTempGiveaway -> 100
        discountPct > 0 && (isDiscounted || (baseMinor != null && baseMinor > finalMinor)) ->
          discountPct
        baseMinor != null && baseMinor > finalMinor && baseMinor > 0L ->
          (((baseMinor - finalMinor) * 100L) / baseMinor).toInt().coerceIn(1, 99)
        else -> 0
      }

    return PriceInfo(
      amountMinorUnits = finalMinor,
      originalAmountMinorUnits = baseMinor?.takeIf { it > finalMinor },
      currencyCode = currency,
      formattedFinal = formattedFinal,
      formattedOriginal =
        baseMinor?.takeIf { it > finalMinor }?.let {
          PriceComparator.formatCurrency(it, currency)
        },
      discountPercent = computedDiscountPct,
      isConfirmedFree = isTempGiveaway,
      regionCode = region.countryCode,
      freeType = freeType,
    )
  }

  private fun parseAmountToMinor(raw: String, currency: String): Long? {
    val trimmed = raw.trim()
    if (trimmed.equals("free", ignoreCase = true)) return 0L
    val normalized =
      if (trimmed.contains(',') && !trimmed.contains('.')) {
        trimmed.replace(',', '.')
      } else {
        trimmed
      }
    val clean = normalized.replace(Regex("""[^0-9.]"""), "")
    if (clean.isEmpty()) return null
    return runCatching {
      val dec = BigDecimal(clean)
      if (currency.equals("JPY", ignoreCase = true)) {
        dec.toLong()
      } else {
        dec.multiply(BigDecimal(100)).toLong()
      }
    }.getOrNull()
  }

  private fun isBetterGogItem(candidate: GogCatalogItem, existing: GogCatalogItem): Boolean {
    val cTempFree = candidate.offer.price?.isTemporaryFreePromotion == true
    val eTempFree = existing.offer.price?.isTemporaryFreePromotion == true
    if (cTempFree != eTempFree) return cTempFree

    val cPrice = candidate.offer.price
    val ePrice = existing.offer.price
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

  private fun formatGogImageUrl(raw: String?, formatter: String): String? {
    if (raw.isNullOrBlank()) return null
    val normalized = normalizeProtocol(raw.trim())
    return normalized.replace("{formatter}", formatter).replace("_{formatter}", "_$formatter")
  }

  private fun normalizeProtocol(url: String): String {
    return if (url.startsWith("//")) "https:$url" else url
  }

  private fun jsonArrayStrings(arr: JSONArray?): List<String>? {
    if (arr == null || arr.length() == 0) return null
    return buildList {
      for (i in 0 until arr.length()) {
        val obj = arr.opt(i)
        val value =
          when (obj) {
            is String -> obj.trim()
            is JSONObject -> obj.optString("name").ifBlank { obj.optString("title") }.trim()
            else -> ""
          }
        if (value.isNotEmpty()) add(value)
      }
    }.takeIf { it.isNotEmpty() }
  }

  private data class FeedSpec(
    val name: String,
    val maxPages: Int,
    val urlForPage: (Int) -> String,
  )

  companion object {
    const val CATALOG_PAGE_SIZE = 48
    const val MAX_DISCOUNT_PAGES = 4
    const val MAX_FREE_PAGES = 3
    const val MAX_BESTSELLING_PAGES = 4
  }
}
