package com.discounthunter.android.data.remote

import com.discounthunter.android.domain.logic.PriceComparator
import com.discounthunter.android.domain.model.MediaScreenshot
import com.discounthunter.android.domain.model.MediaTrailer
import com.discounthunter.android.domain.model.PriceInfo
import com.discounthunter.android.domain.model.SourcedValue
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreOffer
import com.discounthunter.android.domain.model.StoreRegion
import com.discounthunter.android.domain.model.SystemRequirements
import java.time.LocalDate
import java.time.ZoneId

/**
 * Offline/Demo Sample Catalog.
 *
 * Strictly labeled `isSampleData = true` on every offer and detail entry.
 * Never enabled by default and never presented as live store pricing.
 */
object SampleCatalogProvider {

  data class SampleBundle(
    val offers: List<StoreOffer>,
    val descriptions: Map<String, SourcedValue<String>>,
    val genres: Map<String, SourcedValue<List<String>>>,
    val developers: Map<String, SourcedValue<List<String>>>,
    val publishers: Map<String, SourcedValue<List<String>>>,
    val releaseDates: Map<String, SourcedValue<String>>,
    val platforms: Map<String, SourcedValue<List<String>>>,
    val requirements: Map<String, SystemRequirements>,
    val screenshots: Map<String, List<MediaScreenshot>>,
    val trailers: Map<String, List<MediaTrailer>>,
  )

  fun buildSampleCatalog(region: StoreRegion): SampleBundle {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val nowMs = System.currentTimeMillis()
    val todayStartMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val weekEndMs = today.plusDays(6).atTime(16, 0).atZone(zone).toInstant().toEpochMilli()
    val nextWeekStartMs = today.plusDays(7).atTime(16, 0).atZone(zone).toInstant().toEpochMilli()
    val nextWeekEndMs = today.plusDays(14).atTime(16, 0).atZone(zone).toInstant().toEpochMilli()
    val mysteryStartMs = today.plusDays(14).atTime(16, 0).atZone(zone).toInstant().toEpochMilli()
    val mysteryEndMs = today.plusDays(21).atTime(16, 0).atZone(zone).toInstant().toEpochMilli()

    val curr = region.currencyCode
    val cc = region.countryCode

    fun price(finalMinor: Long, origMinor: Long?, disc: Int, isFree: Boolean = false) =
      PriceInfo(
        amountMinorUnits = finalMinor,
        originalAmountMinorUnits = origMinor,
        currencyCode = curr,
        formattedFinal = if (isFree) "Free" else PriceComparator.formatCurrency(finalMinor, curr),
        formattedOriginal = origMinor?.let { PriceComparator.formatCurrency(it, curr) },
        discountPercent = disc,
        isConfirmedFree = isFree,
        regionCode = cc,
      )

    val offers =
      listOf(
        // 1. Active Epic Weekly Freebie (also priced on Steam & GOG for clear price comparison)
        StoreOffer(
          store = StoreId.EPIC,
          storeItemId = "sample_epic_celeste",
          storeSlug = "celeste",
          epicNamespace = "sample-ns-celeste",
          title = "Celeste",
          coverImageUrl = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/504230/header.jpg",
          price = price(0L, 1999L, 100, isFree = true),
          storePageUrl = "https://store.epicgames.com/en-US/p/celeste",
          offerWindowStartEpochMs = todayStartMs,
          offerWindowEndEpochMs = weekEndMs,
          isSampleData = true,
          fetchedAtEpochMs = nowMs,
        ),
        StoreOffer(
          store = StoreId.STEAM,
          storeItemId = "504230",
          title = "Celeste",
          coverImageUrl = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/504230/header.jpg",
          price = price(499L, 1999L, 75),
          storePageUrl = "https://store.steampowered.com/app/504230/",
          offerWindowStartEpochMs = todayStartMs,
          offerWindowEndEpochMs = weekEndMs,
          isSampleData = true,
          fetchedAtEpochMs = nowMs,
        ),
        // 2. Hades across Steam & Epic
        StoreOffer(
          store = StoreId.STEAM,
          storeItemId = "1145360",
          title = "Hades",
          coverImageUrl = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/1145360/header.jpg",
          price = price(999L, 2499L, 60),
          storePageUrl = "https://store.steampowered.com/app/1145360/",
          offerWindowStartEpochMs = todayStartMs,
          offerWindowEndEpochMs = today.plusDays(4).atTime(23, 59).atZone(zone).toInstant().toEpochMilli(),
          isSampleData = true,
          fetchedAtEpochMs = nowMs,
        ),
        StoreOffer(
          store = StoreId.EPIC,
          storeItemId = "sample_epic_hades",
          storeSlug = "hades",
          title = "Hades",
          coverImageUrl = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/1145360/header.jpg",
          price = price(1249L, 2499L, 50),
          storePageUrl = "https://store.epicgames.com/en-US/p/hades",
          offerWindowStartEpochMs = todayStartMs,
          offerWindowEndEpochMs = today.plusDays(4).atTime(23, 59).atZone(zone).toInstant().toEpochMilli(),
          isSampleData = true,
          fetchedAtEpochMs = nowMs,
        ),
        // 3. The Witcher 3: Wild Hunt - Complete Edition (GOG cheapest)
        StoreOffer(
          store = StoreId.GOG,
          storeItemId = "1495134320",
          storeSlug = "the_witcher_3_wild_hunt_game_of_the_year_edition",
          title = "The Witcher 3: Wild Hunt - Complete Edition",
          editionNote = "Complete Edition",
          coverImageUrl = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/292030/header.jpg",
          price = price(999L, 4999L, 80),
          storePageUrl = "https://www.gog.com/en/game/the_witcher_3_wild_hunt_game_of_the_year_edition",
          offerWindowStartEpochMs = todayStartMs,
          offerWindowEndEpochMs = today.plusDays(5).atTime(23, 59).atZone(zone).toInstant().toEpochMilli(),
          isSampleData = true,
          fetchedAtEpochMs = nowMs,
        ),
        StoreOffer(
          store = StoreId.STEAM,
          storeItemId = "292030",
          title = "The Witcher 3: Wild Hunt - Complete Edition",
          editionNote = "Complete Edition",
          coverImageUrl = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/292030/header.jpg",
          price = price(1249L, 4999L, 75),
          storePageUrl = "https://store.steampowered.com/app/292030/",
          offerWindowStartEpochMs = todayStartMs,
          offerWindowEndEpochMs = today.plusDays(5).atTime(23, 59).atZone(zone).toInstant().toEpochMilli(),
          isSampleData = true,
          fetchedAtEpochMs = nowMs,
        ),
        // 4. Cyberpunk 2077 (Steam vs GOG vs Epic)
        StoreOffer(
          store = StoreId.GOG,
          storeItemId = "1423049311",
          storeSlug = "cyberpunk_2077",
          title = "Cyberpunk 2077",
          coverImageUrl = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/1091500/header.jpg",
          price = price(2699L, 5999L, 55),
          storePageUrl = "https://www.gog.com/en/game/cyberpunk_2077",
          offerWindowStartEpochMs = todayStartMs,
          offerWindowEndEpochMs = today.plusDays(3).atTime(23, 59).atZone(zone).toInstant().toEpochMilli(),
          isSampleData = true,
          fetchedAtEpochMs = nowMs,
        ),
        StoreOffer(
          store = StoreId.STEAM,
          storeItemId = "1091500",
          title = "Cyberpunk 2077",
          coverImageUrl = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/1091500/header.jpg",
          price = price(2999L, 5999L, 50),
          storePageUrl = "https://store.steampowered.com/app/1091500/",
          offerWindowStartEpochMs = todayStartMs,
          offerWindowEndEpochMs = today.plusDays(3).atTime(23, 59).atZone(zone).toInstant().toEpochMilli(),
          isSampleData = true,
          fetchedAtEpochMs = nowMs,
        ),
        // 5. Scheduled Next-Week Epic Freebie
        StoreOffer(
          store = StoreId.EPIC,
          storeItemId = "sample_epic_upcoming_hollow",
          storeSlug = "hollow-knight",
          title = "Hollow Knight",
          coverImageUrl = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/367520/header.jpg",
          price = price(0L, 1499L, 100, isFree = true),
          storePageUrl = "https://store.epicgames.com/en-US/p/hollow-knight",
          offerWindowStartEpochMs = nextWeekStartMs,
          offerWindowEndEpochMs = nextWeekEndMs,
          isScheduledUpcoming = true,
          isSampleData = true,
          fetchedAtEpochMs = nowMs,
        ),
        // 6. Unannounced Mystery Epic Slot
        StoreOffer(
          store = StoreId.EPIC,
          storeItemId = "sample_epic_mystery_vault",
          title = "Mystery Offer — Not announced yet",
          coverImageUrl = null,
          price = null,
          storePageUrl = "https://store.epicgames.com/en-US/free-games",
          offerWindowStartEpochMs = mysteryStartMs,
          offerWindowEndEpochMs = mysteryEndMs,
          isScheduledUpcoming = true,
          isMysteryUnannounced = true,
          isSampleData = true,
          fetchedAtEpochMs = nowMs,
        ),
      )

    val descriptions =
      mapOf(
        "celeste" to
          SourcedValue(
            "Help Madeline survive her inner demons on her journey to the top of Celeste Mountain, in this super-tight platformer from the creators of TowerFall.",
            StoreId.STEAM,
          ),
        "hades" to
          SourcedValue(
            "Defy the god of the dead as you hack and slash out of the Underworld in this rogue-like dungeon crawler from Supergiant Games.",
            StoreId.STEAM,
          ),
        "witcher 3" to
          SourcedValue(
            "You are Geralt of Rivia, mercenary monster slayer. Before you stands a war-torn, monster-infested continent you can explore at will.",
            StoreId.GOG,
          ),
        "cyberpunk" to
          SourcedValue(
            "Cyberpunk 2077 is an open-world, action-adventure RPG set in the megalopolis of Night City, where you play as a cyberpunk mercenary wrapped up in a do-or-die fight for survival.",
            StoreId.GOG,
          ),
        "hollow knight" to
          SourcedValue(
            "Forge your own path in Hollow Knight! An epic action adventure through a vast ruined kingdom of insects and heroes.",
            StoreId.EPIC,
          ),
      )

    val genres =
      mapOf(
        "celeste" to SourcedValue(listOf("Platformer", "Indie", "Action"), StoreId.STEAM),
        "hades" to SourcedValue(listOf("Action Roguelike", "Indie", "RPG"), StoreId.STEAM),
        "witcher 3" to SourcedValue(listOf("RPG", "Open World", "Story Rich"), StoreId.GOG),
        "cyberpunk" to SourcedValue(listOf("RPG", "Action", "Sci-Fi"), StoreId.GOG),
        "hollow knight" to SourcedValue(listOf("Metroidvania", "Indie", "Action"), StoreId.EPIC),
      )

    val developers =
      mapOf(
        "celeste" to SourcedValue(listOf("Maddy Makes Games", "Extremely OK Games"), StoreId.STEAM),
        "hades" to SourcedValue(listOf("Supergiant Games"), StoreId.STEAM),
        "witcher 3" to SourcedValue(listOf("CD PROJEKT RED"), StoreId.GOG),
        "cyberpunk" to SourcedValue(listOf("CD PROJEKT RED"), StoreId.GOG),
        "hollow knight" to SourcedValue(listOf("Team Cherry"), StoreId.EPIC),
      )

    val publishers =
      mapOf(
        "celeste" to SourcedValue(listOf("Maddy Makes Games"), StoreId.STEAM),
        "hades" to SourcedValue(listOf("Supergiant Games"), StoreId.STEAM),
        "witcher 3" to SourcedValue(listOf("CD PROJEKT RED"), StoreId.GOG),
        "cyberpunk" to SourcedValue(listOf("CD PROJEKT RED"), StoreId.GOG),
        "hollow knight" to SourcedValue(listOf("Team Cherry"), StoreId.EPIC),
      )

    val releaseDates =
      mapOf(
        "celeste" to SourcedValue("2018-01-25", StoreId.STEAM),
        "hades" to SourcedValue("2020-09-17", StoreId.STEAM),
        "witcher 3" to SourcedValue("2016-08-30", StoreId.GOG),
        "cyberpunk" to SourcedValue("2020-12-10", StoreId.GOG),
        "hollow knight" to SourcedValue("2017-02-24", StoreId.EPIC),
      )

    val platforms =
      mapOf(
        "celeste" to SourcedValue(listOf("Windows", "macOS", "Linux"), StoreId.STEAM),
        "hades" to SourcedValue(listOf("Windows", "macOS"), StoreId.STEAM),
        "witcher 3" to SourcedValue(listOf("Windows"), StoreId.GOG),
        "cyberpunk" to SourcedValue(listOf("Windows"), StoreId.GOG),
        "hollow knight" to SourcedValue(listOf("Windows", "macOS", "Linux"), StoreId.EPIC),
      )

    val requirements =
      mapOf(
        "celeste" to
          com.discounthunter.android.domain.logic.SystemRequirementsParser.parse(
            minimumRaw = "OS: Windows 7 or newer\nProcessor: Intel Core i3 M380\nMemory: 2 GB RAM\nGraphics: Intel HD 4000\nStorage: 1200 MB available space",
            recommendedRaw = null,
            source = StoreId.STEAM,
          )!!,
        "hades" to
          com.discounthunter.android.domain.logic.SystemRequirementsParser.parse(
            minimumRaw = "OS: Windows 7 SP1\nProcessor: Dual Core 2.4 GHz\nMemory: 4 GB RAM\nGraphics: 1GB VRAM / DirectX 10+\nStorage: 15 GB available space",
            recommendedRaw = "OS: Windows 7 SP1\nProcessor: Dual Core 3.0 GHz+\nMemory: 8 GB RAM\nGraphics: 2GB VRAM / DirectX 10+\nStorage: 20 GB available space",
            source = StoreId.STEAM,
          )!!,
        "cyberpunk" to
          com.discounthunter.android.domain.logic.SystemRequirementsParser.parse(
            minimumRaw = "OS: 64-bit Windows 10\nProcessor: Core i7-6700 or Ryzen 5 1600\nMemory: 12 GB RAM\nGraphics: GeForce GTX 1060 6GB or Radeon RX 580 8GB\nStorage: 70 GB SSD",
            recommendedRaw = "OS: 64-bit Windows 10\nProcessor: Core i7-12700 or Ryzen 7 7800X3D\nMemory: 16 GB RAM\nGraphics: GeForce RTX 2060 SUPER or Radeon RX 5700 XT\nStorage: 70 GB SSD",
            source = StoreId.STEAM,
          )!!,
      )

    return SampleBundle(
      offers = offers,
      descriptions = descriptions,
      genres = genres,
      developers = developers,
      publishers = publishers,
      releaseDates = releaseDates,
      platforms = platforms,
      requirements = requirements,
      screenshots = emptyMap(),
      trailers = emptyMap(),
    )
  }
}
