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

/**
 * Integrates with Steam's public Storefront API:
 * - https://store.steampowered.com/api/featuredcategories
 * - https://store.steampowered.com/api/storesearch
 * - https://store.steampowered.com/api/appdetails
 *
 * Note: Undocumented public storefront endpoints (~200 requests / 5 min soft limit per IP).
 */
class SteamDataSource(private val network: NetworkHelper) {

  private val demoOrTrialTitleRegex =
    Regex("""\b(demo|prologue|playtest|trial(?:\s+version)?|benchmark)\b""", RegexOption.IGNORE_CASE)

  suspend fun fetchFeaturedDeals(region: StoreRegion): StoreFetchResult<List<StoreOffer>> {
    val url =
      "https://store.steampowered.com/api/featuredcategories?cc=${region.countryCode}&l=${region.steamLanguage}"
    return when (val res = network.getString(StoreId.STEAM, url)) {
      is StoreFetchResult.Success -> parseFeaturedCategories(res.data, region, res.fetchedAtEpochMs)
      is StoreFetchResult.RateLimited -> res
      is StoreFetchResult.Offline -> res
      is StoreFetchResult.Error -> res
    }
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
      val offers = mutableListOf<StoreOffer>()
      val seenIds = mutableSetOf<String>()

      val categories = listOf("specials", "top_sellers", "new_releases")
      for (categoryKey in categories) {
        val catObj = root.optJSONObject(categoryKey) ?: continue
        val items = catObj.optJSONArray("items") ?: continue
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
          if (!seenIds.add(storeItemId)) continue

          val name = item.optString("name").trim()
          if (name.isEmpty()) continue
          if (demoOrTrialTitleRegex.containsMatchIn(name)) continue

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

          // Exclude permanently free / F2P listings (finalPrice == 0 without a 100% discount from a paid base price)
          val isTempGiveaway = finalPrice == 0L && discountPct == 100 && originalPrice > 0L
          if (finalPrice == 0L && !isTempGiveaway) continue

          val isPaidDeal = finalPrice > 0L && ((discounted && discountPct > 0) || categoryKey == "specials")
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
              freeType =
                if (isTempGiveaway) OfferFreeType.TEMPORARY_GIVEAWAY else OfferFreeType.NONE,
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

          offers +=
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
        }
      }
      StoreFetchResult.Success(offers, fetchedAtMs)
    } catch (e: Exception) {
      StoreFetchResult.Error(StoreId.STEAM, "Failed to parse Steam deals: ${e.localizedMessage}")
    }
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
            // Note: storesearch omits price object for Free-to-Play OR unreleased titles;
            // we leave priceInfo = null rather than assuming Free!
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
}
