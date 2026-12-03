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

/**
 * Integrates with GOG's public Catalog & Product APIs:
 * - https://catalog.gog.com/v1/catalog
 * - https://api.gog.com/products/{id}?expand=description,screenshots,videos
 */
class GogDataSource(private val network: NetworkHelper) {

  private val demoOrTrialTitleRegex =
    Regex("""\b(demo|prologue|playtest|trial(?:\s+version)?)\b""", RegexOption.IGNORE_CASE)

  suspend fun fetchDeals(region: StoreRegion): StoreFetchResult<List<GogCatalogItem>> {
    val dealsUrl =
      "https://catalog.gog.com/v1/catalog?limit=40&page=1&countryCode=${region.countryCode}&currencyCode=${region.currencyCode}&locale=${region.gogLocale}&order=desc:bestselling&discounted=true&productType=in:game,pack"
    return when (val res = network.getString(StoreId.GOG, dealsUrl)) {
      is StoreFetchResult.Success -> parseCatalogResponse(res.data, region, res.fetchedAtEpochMs)
      is StoreFetchResult.RateLimited -> res
      is StoreFetchResult.Offline -> res
      is StoreFetchResult.Error -> res
    }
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
    return try {
      val root = JSONObject(json)
      val products = root.optJSONArray("products") ?: JSONArray()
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
      StoreFetchResult.Success(items, fetchedAtMs)
    } catch (e: Exception) {
      StoreFetchResult.Error(StoreId.GOG, "Failed to parse GOG catalog: ${e.localizedMessage}")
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

    // Only a genuine 100%-off sale from a positive base price is a temporary giveaway
    val isTempGiveaway = isZero && !isDemo && isDiscounted && (baseMinor ?: 0L) > 0L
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

    return PriceInfo(
      amountMinorUnits = finalMinor,
      originalAmountMinorUnits = baseMinor?.takeIf { it > finalMinor },
      currencyCode = currency,
      formattedFinal = formattedFinal,
      formattedOriginal =
        baseMinor?.takeIf { it > finalMinor }?.let {
          PriceComparator.formatCurrency(it, currency)
        },
      discountPercent =
        when {
          isTempGiveaway -> 100
          isDiscounted && discountPct > 0 -> discountPct
          else -> 0
        },
      isConfirmedFree = isTempGiveaway,
      regionCode = region.countryCode,
      freeType = freeType,
    )
  }

  private fun parseAmountToMinor(raw: String, currency: String): Long? {
    val clean = raw.replace(Regex("""[^0-9.]"""), "")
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
}
