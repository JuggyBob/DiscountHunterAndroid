package com.discounthunter.android

import androidx.compose.ui.graphics.Color
import com.discounthunter.android.config.SupportLinksConfig
import com.discounthunter.android.data.local.AccentPreset
import com.discounthunter.android.data.local.AppFontOption
import com.discounthunter.android.data.local.AppThemeMode
import com.discounthunter.android.data.local.UserSettings
import com.discounthunter.android.data.remote.HtmlCleaner
import com.discounthunter.android.data.remote.NetworkHelper
import com.discounthunter.android.data.remote.StoreFetchResult
import com.discounthunter.android.data.remote.epic.EpicDataSource
import com.discounthunter.android.data.remote.gog.GogDataSource
import com.discounthunter.android.data.remote.steam.SteamDataSource
import com.discounthunter.android.data.repository.DealsRepository
import com.discounthunter.android.domain.logic.AppUpdateCheckResult
import com.discounthunter.android.domain.logic.AppUpdateLogic
import com.discounthunter.android.domain.logic.DealAlertType
import com.discounthunter.android.domain.logic.DealNotificationEvaluator
import com.discounthunter.android.domain.logic.DealSortOption
import com.discounthunter.android.domain.logic.DealSorter
import com.discounthunter.android.domain.logic.DescriptionBlock
import com.discounthunter.android.domain.logic.DescriptionFormatter
import com.discounthunter.android.domain.logic.GameMatcher
import com.discounthunter.android.domain.logic.PriceComparator
import com.discounthunter.android.domain.logic.SearchRelevanceRanker
import com.discounthunter.android.domain.logic.StoreUrlValidator
import com.discounthunter.android.domain.logic.SystemRequirementsParser
import com.discounthunter.android.domain.model.OfferFreeType
import com.discounthunter.android.domain.model.PriceInfo
import com.discounthunter.android.domain.model.SourcedValue
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreOffer
import com.discounthunter.android.domain.model.StoreRegion
import com.discounthunter.android.data.local.CachedStoreSnapshotEntity
import com.discounthunter.android.data.local.StoreCacheDao
import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.domain.model.StoreSyncStatus
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DealLogicAndParserTest {

  @Test
  fun `deal sorter places every wishlisted game above every non-wishlisted game across all sort options`() {
    val freeNormal = sampleOffer(StoreId.EPIC, "f1", "Alpha Free Normal", 0L, isFree = true)
    val freeWish = sampleOffer(StoreId.EPIC, "f2", "Zeta Free Wish", 0L, isFree = true)
    val paidNormalLow = sampleOffer(StoreId.STEAM, "p1", "Beta Paid Low", 499L, isFree = false)
    val paidWishHigh = sampleOffer(StoreId.GOG, "p2", "Omega Paid Wish", 2999L, isFree = false)
    val paidNormalHigh = sampleOffer(StoreId.STEAM, "p3", "Gamma Paid High", 4999L, isFree = false)

    val wishMap = mapOf(
      GameMatcher.computeMatchKey("Zeta Free Wish").toCanonicalId() to 100L,
      GameMatcher.computeMatchKey("Omega Paid Wish").toCanonicalId() to 200L,
    )
    val orderIndex = mapOf(
      GameMatcher.computeMatchKey("Alpha Free Normal").toCanonicalId() to 0,
      GameMatcher.computeMatchKey("Zeta Free Wish").toCanonicalId() to 1,
      GameMatcher.computeMatchKey("Beta Paid Low").toCanonicalId() to 2,
      GameMatcher.computeMatchKey("Omega Paid Wish").toCanonicalId() to 3,
      GameMatcher.computeMatchKey("Gamma Paid High").toCanonicalId() to 4,
    )

    val grouped =
      GameMatcher.groupOffers(
        offers = listOf(paidNormalLow, freeNormal, paidWishHigh, freeWish, paidNormalHigh),
        wishlistedIds = wishMap,
        existingOrderIndex = orderIndex,
      )

    // DEFAULT: all wishlisted first (free wish before paid wish), then free non-wish, then paid non-wish
    assertEquals(
      listOf("Zeta Free Wish", "Omega Paid Wish", "Alpha Free Normal", "Beta Paid Low", "Gamma Paid High"),
      DealSorter.sort(grouped, DealSortOption.DEFAULT).map { it.canonicalTitle },
    )

    // NAME_ASC: wishlisted sorted A-Z first, then non-wishlisted sorted A-Z
    assertEquals(
      listOf("Omega Paid Wish", "Zeta Free Wish", "Alpha Free Normal", "Beta Paid Low", "Gamma Paid High"),
      DealSorter.sort(grouped, DealSortOption.NAME_ASC).map { it.canonicalTitle },
    )

    // PRICE_DESC: wishlisted sorted high-to-low first, then non-wishlisted high-to-low
    assertEquals(
      listOf("Omega Paid Wish", "Zeta Free Wish", "Gamma Paid High", "Beta Paid Low", "Alpha Free Normal"),
      DealSorter.sort(grouped, DealSortOption.PRICE_DESC).map { it.canonicalTitle },
    )

    // PRICE_ASC: wishlisted sorted low-to-high first, then non-wishlisted low-to-high
    assertEquals(
      listOf("Zeta Free Wish", "Omega Paid Wish", "Alpha Free Normal", "Beta Paid Low", "Gamma Paid High"),
      DealSorter.sort(grouped, DealSortOption.PRICE_ASC).map { it.canonicalTitle },
    )
  }

  @Test
  fun `toggling wishlist immediately promotes deal to top of its group`() {
    val paidA = sampleOffer(StoreId.STEAM, "p1", "Alpha Game", 999L)
    val paidB = sampleOffer(StoreId.STEAM, "p2", "Beta Game", 1499L)
    val baseDeals =
      GameMatcher.groupOffers(
        offers = listOf(paidA, paidB),
        existingOrderIndex =
          mapOf(
            GameMatcher.computeMatchKey("Alpha Game").toCanonicalId() to 0,
            GameMatcher.computeMatchKey("Beta Game").toCanonicalId() to 1,
          ),
      )

    val initialSorted = DealSorter.sort(baseDeals)
    assertEquals(listOf("Alpha Game", "Beta Game"), initialSorted.map { it.canonicalTitle })

    // Simulate optimistic star toggle on Beta Game
    val toggled =
      baseDeals.map { deal ->
        if (deal.canonicalTitle == "Beta Game") {
          deal.copy(isWishlisted = true, wishlistAddedAtEpochMs = 500L)
        } else {
          deal
        }
      }
    val afterStar = DealSorter.sort(toggled)
    assertEquals(listOf("Beta Game", "Alpha Game"), afterStar.map { it.canonicalTitle })
  }

  @Test
  fun `game matcher merges same base game across stores but separates distinct editions and soundtracks`() {
    val steamStd = sampleOffer(StoreId.STEAM, "100", "Cyberpunk 2077", 2999L)
    val gogStd = sampleOffer(StoreId.GOG, "200", "Cyberpunk 2077", 2699L)
    val steamDeluxe = sampleOffer(StoreId.STEAM, "101", "Cyberpunk 2077 - Deluxe Edition", 4499L)
    val steamOst = sampleOffer(StoreId.STEAM, "102", "Cyberpunk 2077 Soundtrack", 499L)

    val grouped = GameMatcher.groupOffers(listOf(steamStd, gogStd, steamDeluxe, steamOst))

    assertEquals(3, grouped.size)
    val stdDeal = grouped.first { it.canonicalTitle == "Cyberpunk 2077" }
    assertEquals(StoreId.GOG, stdDeal.bestAvailableOffer?.store)
    assertEquals("100", stdDeal.identifiers.steamAppId)
    assertEquals("200", stdDeal.identifiers.gogProductId)

    val deluxeDeal = grouped.first { it.canonicalTitle.contains("Deluxe") }
    assertNotEquals(stdDeal.id, deluxeDeal.id)
  }

  @Test
  fun `price comparator picks confirmed free and detects currency mismatch`() {
    val usdOffer =
      sampleOffer(StoreId.STEAM, "1", "Test Game", 1500L, currency = "USD")
    val eurOffer =
      sampleOffer(StoreId.GOG, "2", "Test Game", 1000L, currency = "EUR")

    val res = PriceComparator.pickBestOffer(listOf(usdOffer, eurOffer))
    assertTrue(res.hasCurrencyMismatch)
    assertEquals(StoreId.GOG, res.bestOffer?.store)
  }

  @Test
  fun `html cleaner strips media tags and OBJ placeholders while rejecting raw json or object strings`() {
    val cyberpunkStyleHtml =
      """
      <p><img src="https://cdn.example.com/banner.jpg" /><video autoplay loop><source src="clip.webm"></video></p>
      <h2>Enter Night City</h2>
      <p>Cyberpunk 2077 is an open-world, action-adventure RPG set in the dark future.</p>
      <ul>
        <li>Create your own cyberpunk mercenary</li>
        <li>Explore a sprawling megalopolis</li>
      </ul>
      <p>\uFFFC [OBJ]</p>
      """.trimIndent().replace("\\uFFFC", "\uFFFC")

    val cleaned = HtmlCleaner.cleanHtmlToPlainText(cyberpunkStyleHtml)
    assertNotNull(cleaned)
    assertFalse(cleaned!!.contains("OBJ"))
    assertFalse(cleaned.contains('\uFFFC'))
    assertTrue(cleaned.contains("Enter Night City"))
    assertTrue(cleaned.contains("Cyberpunk 2077 is an open-world"))
    assertTrue(HtmlCleaner.isValidReadableDescription(cleaned))

    // Media-only HTML (e.g., an embed banner without text) must not yield "OBJ"
    val mediaOnlyHtml = """<img src="https://example.com/about.png" />"""
    assertNull(HtmlCleaner.cleanHtmlToPlainText(mediaOnlyHtml))

    // Raw JSON / JS object strings must be rejected
    assertNull(HtmlCleaner.cleanHtmlToPlainText("""{"blocks":[{"type":"image"}]}"""))
    assertNull(HtmlCleaner.cleanHtmlToPlainText("[object Object]"))
    assertFalse(HtmlCleaner.isValidReadableDescription("OBJ"))
  }

  @Test
  fun `description formatter creates headings paragraphs bullets and highlights`() {
    val text =
      """
      WORLD OF NIGHT CITY

      Cyberpunk 2077 is an open-world action-adventure RPG set in Night City, a megalopolis obsessed with power and glamour.

      KEY FEATURES
      • Play as a cyber-enhanced mercenary outlaw
      • Customize cyberware, skillsets, and playstyles
      • Explore six distinct urban districts
      """.trimIndent()

    val formatted = DescriptionFormatter.format(text)
    assertTrue(formatted.blocks.any { it is DescriptionBlock.Heading })
    assertTrue(formatted.blocks.any { it is DescriptionBlock.Paragraph })
    assertTrue(formatted.blocks.any { it is DescriptionBlock.BulletList })
    assertEquals(3, formatted.highlights.size)
  }

  @Test
  fun `system requirements parser removes duplicate minimum recommended labels and deduplicates rows`() {
    val minHtml =
      """
      <strong>Minimum:</strong><br>
      <ul class="bb_ul">
        <li>Requires a 64-bit processor and operating system</li>
        <li><strong>OS:</strong> 64-bit Windows 10</li>
        <li><strong>OS:</strong> 64-bit Windows 10</li>
        <li><strong>Processor:</strong> Core i7-6700 or Ryzen 5 1600</li>
        <li><strong>Memory:</strong> 12 GB RAM</li>
      </ul>
      """.trimIndent()
    val recHtml =
      """
      <strong>Recommended:</strong><br>
      <ul>
        <li><strong>OS:</strong> 64-bit Windows 10</li>
        <li><strong>Graphics:</strong> GeForce RTX 2060 SUPER</li>
      </ul>
      """.trimIndent()

    val req = SystemRequirementsParser.parse(minHtml, recHtml, StoreId.STEAM)
    assertNotNull(req)
    assertFalse(req!!.minimumEntries.any { it.value.equals("Minimum:", ignoreCase = true) })
    assertFalse(req.recommendedEntries.any { it.value.equals("Recommended:", ignoreCase = true) })
    assertEquals(1, req.minimumEntries.count { it.label == "OS" })
    assertEquals("64-bit Windows 10", req.minimumEntries.first { it.label == "OS" }.value)
    assertEquals("GeForce RTX 2060 SUPER", req.recommendedEntries.first { it.label == "Graphics" }.value)
  }

  @Test
  fun `epic parser handles active freebie, upcoming next week freebie, mystery slot, and excludes demos`() {
    val epic = EpicDataSource(NetworkHelper(null))
    val json =
      """
      {
        "data": {
          "Catalog": {
            "searchStore": {
              "elements": [
                {
                  "title": "Celeste",
                  "id": "e1",
                  "namespace": "ns1",
                  "productSlug": "celeste",
                  "offerType": "BASE_GAME",
                  "price": { "totalPrice": { "originalPrice": 1999, "discountPrice": 0, "currencyCode": "USD" } },
                  "promotions": {
                    "promotionalOffers": [
                      { "promotionalOffers": [ { "startDate": "2026-12-01T16:00:00.000Z", "endDate": "2026-12-08T16:00:00.000Z", "discountSetting": { "discountPercentage": 0 } } ] }
                    ],
                    "upcomingPromotionalOffers": []
                  }
                },
                {
                  "title": "Sample Game Demo",
                  "id": "e_demo",
                  "namespace": "ns_demo",
                  "offerType": "DEMO",
                  "price": { "totalPrice": { "originalPrice": 0, "discountPrice": 0, "currencyCode": "USD" } },
                  "promotions": { "promotionalOffers": [], "upcomingPromotionalOffers": [] }
                },
                {
                  "title": "Mystery Game",
                  "id": "e_mystery",
                  "namespace": "ns_m",
                  "offerType": "MYSTERY",
                  "price": { "totalPrice": { "originalPrice": 0, "discountPrice": 0, "currencyCode": "USD" } },
                  "promotions": {
                    "promotionalOffers": [],
                    "upcomingPromotionalOffers": [
                      { "promotionalOffers": [ { "startDate": "2026-12-08T16:00:00.000Z", "endDate": "2026-12-15T16:00:00.000Z", "discountSetting": { "discountPercentage": 0 } } ] }
                    ]
                  }
                }
              ]
            }
          }
        }
      }
      """.trimIndent()

    val res = epic.parseFreeGamesJson(
      json,
      StoreRegion.US,
      1000L,
      nowEpochMs = Instant.parse("2026-12-02T12:00:00.000Z").toEpochMilli(),
    )
    assertTrue(res is StoreFetchResult.Success)
    val items = (res as StoreFetchResult.Success).data
    assertEquals(2, items.size)

    val celeste = items[0].offer
    assertTrue(celeste.price?.isConfirmedFree == true)
    assertTrue(celeste.price?.isTemporaryFreePromotion == true)
    assertFalse(celeste.isScheduledUpcoming)
    assertEquals("https://store.epicgames.com/en-US/p/celeste", celeste.storePageUrl)

    val mystery = items[1].offer
    assertTrue(mystery.isMysteryUnannounced)
    assertTrue(mystery.isScheduledUpcoming)
    assertNull(mystery.price)
    assertEquals("Mystery Offer — Not announced yet", mystery.title)
  }

  @Test
  fun `steam featured categories excludes permanently free to play and demos`() {
    val steam = SteamDataSource(NetworkHelper(null))
    val json =
      """
      {
        "specials": {
          "items": [
            { "id": 10, "name": "Counter-Strike 2", "discounted": false, "discount_percent": 0, "final_price": 0, "original_price": 0, "currency": "USD" },
            { "id": 11, "name": "Awesome RPG Demo", "discounted": false, "discount_percent": 0, "final_price": 0, "original_price": 0, "currency": "USD" },
            { "id": 12, "name": "Paid Deal Game", "discounted": true, "discount_percent": 50, "final_price": 999, "original_price": 1999, "currency": "USD" },
            { "id": 13, "name": "Weekend Keep Giveaway", "discounted": true, "discount_percent": 100, "final_price": 0, "original_price": 1499, "currency": "USD" }
          ]
        }
      }
      """.trimIndent()

    val res = steam.parseFeaturedCategories(json, StoreRegion.US, 1000L) as StoreFetchResult.Success
    assertEquals(listOf("Paid Deal Game", "Weekend Keep Giveaway"), res.data.map { it.title })
    assertEquals(OfferFreeType.TEMPORARY_GIVEAWAY, res.data[1].price?.freeType)
  }

  @Test
  fun `steam storesearch without price object does not falsely mark game as free`() {
    val steam = SteamDataSource(NetworkHelper(null))
    val json =
      """
      {
        "items": [
          { "id": 999999, "name": "Unpriced Upcoming Game", "tiny_image": "https://example.com/img.jpg" }
        ]
      }
      """.trimIndent()

    val res = steam.parseStoreSearch(json, StoreRegion.US, 1000L) as StoreFetchResult.Success
    assertEquals(1, res.data.size)
    assertNull(res.data[0].price)
  }

  @Test
  fun `gog catalog parser formats image template and discount accurately and excludes f2p from temporary free`() {
    val gog = GogDataSource(NetworkHelper(null))
    val json =
      """
      {
        "products": [
          {
            "id": 1495134320,
            "title": "The Witcher 3",
            "slug": "the_witcher_3",
            "coverHorizontal": "https://images.gog-statics.com/abc_{formatter}.jpg",
            "price": {
              "isDiscounted": true,
              "discountPercentage": 80,
              "finalMoney": { "amount": "9.99", "currency": "USD" },
              "baseMoney": { "amount": "49.99", "currency": "USD" }
            }
          },
          {
            "id": 12345,
            "title": "Gwent Free Edition",
            "slug": "gwent",
            "price": {
              "isDiscounted": false,
              "discountPercentage": 0,
              "finalMoney": { "amount": "0.00", "currency": "USD" },
              "baseMoney": { "amount": "0.00", "currency": "USD" }
            }
          }
        ]
      }
      """.trimIndent()

    val res = gog.parseCatalogResponse(json, StoreRegion.US, 1000L) as StoreFetchResult.Success
    assertEquals(2, res.data.size)
    val paidOffer = res.data[0].offer
    assertEquals(999L, paidOffer.price?.amountMinorUnits)
    assertEquals(80, paidOffer.price?.discountPercent)
    assertFalse(paidOffer.coverImageUrl!!.contains("{formatter}"))

    val f2pOffer = res.data[1].offer
    assertEquals(OfferFreeType.PERMANENTLY_FREE_OR_F2P, f2pOffer.price?.freeType)
    assertFalse(f2pOffer.price?.isTemporaryFreePromotion == true)
  }

  @Test
  fun `exactly 15 font options and all 3 support profiles exist`() {
    assertEquals(15, AppFontOption.entries.size)
    assertEquals(listOf("JuggyBob", "JuggyCode", "JuggyBob"), SupportLinksConfig.profiles.map { it.displayName })
  }

  @Test
  fun `search relevance ranker normalizes punctuation, excludes unrelated hits, and ignores wishlist status`() {
    val noiseOffer = sampleOffer(StoreId.GOG, "n1", "Gabriel Knight: Sins of the Fathers", 599L)
    val sequelOffer = sampleOffer(StoreId.STEAM, "s2", "STEINS;GATE 0", 1399L)
    val exactOffer = sampleOffer(StoreId.STEAM, "s1", "STEINS;GATE", 1199L)
    val ostOffer = sampleOffer(StoreId.STEAM, "s3", "STEINS;GATE Soundtrack", 499L)

    val wishMap = mapOf(
      GameMatcher.computeMatchKey("STEINS;GATE 0").toCanonicalId() to 999L,
    )
    val grouped = GameMatcher.groupOffers(listOf(noiseOffer, sequelOffer, exactOffer, ostOffer), wishlistedIds = wishMap)
    val ranked = SearchRelevanceRanker.rankAndFilter("Steins Gate", grouped)

    assertEquals(listOf("STEINS;GATE", "STEINS;GATE 0", "STEINS;GATE Soundtrack"), ranked.map { it.canonicalTitle })
    assertFalse(ranked.any { it.canonicalTitle.contains("Gabriel Knight") })
    assertTrue(SearchRelevanceRanker.matchesInDealsFeed("steins gate", ranked.first()))
    assertFalse(SearchRelevanceRanker.matchesInDealsFeed("steins gate", grouped.first { it.canonicalTitle.contains("Gabriel Knight") }))
  }

  @Test
  fun `store url validator rejects homepages and steam parser preserves sub and bundle paths`() {
    assertNull(StoreUrlValidator.sanitizeVerifiedUrl(StoreId.STEAM, "https://store.steampowered.com/"))
    assertNull(StoreUrlValidator.sanitizeVerifiedUrl(StoreId.EPIC, "https://store.epicgames.com/en-US/p/null"))
    assertNull(StoreUrlValidator.sanitizeVerifiedUrl(StoreId.EPIC, "https://store.epicgames.com/en-US/free-games"))
    assertNotNull(StoreUrlValidator.sanitizeVerifiedUrl(StoreId.EPIC, "https://store.epicgames.com/en-US/free-games", isMysteryUnannounced = true))
    assertNull(StoreUrlValidator.sanitizeVerifiedUrl(StoreId.GOG, "https://www.gog.com/"))

    val steam = SteamDataSource(NetworkHelper(null))
    val json =
      """
      {
        "specials": {
          "items": [
            {
              "id": 99451,
              "type": 1,
              "name": "Warhammer 40,000: Dawn of War 4 Commander Edition",
              "discounted": true,
              "discount_percent": 20,
              "final_price": 4799,
              "original_price": 5999,
              "currency": "USD"
            },
            {
              "id": 35122,
              "type": 2,
              "name": "Valve Complete Pack",
              "discounted": true,
              "discount_percent": 50,
              "final_price": 4999,
              "original_price": 9999,
              "currency": "USD",
              "url": "https://store.steampowered.com/bundle/35122/Valve_Complete_Pack/"
            }
          ]
        }
      }
      """.trimIndent()

    val res = steam.parseFeaturedCategories(json, StoreRegion.US, 1000L) as StoreFetchResult.Success
    assertEquals(2, res.data.size)
    assertEquals("sub:99451", res.data[0].storeItemId)
    assertEquals("https://store.steampowered.com/sub/99451/", res.data[0].storePageUrl)
    assertEquals("bundle:35122", res.data[1].storeItemId)
    assertEquals("https://store.steampowered.com/bundle/35122/Valve_Complete_Pack/", res.data[1].storePageUrl)
  }

  @Test
  fun `gog product details parser supports string description as well as object`() {
    val gog = GogDataSource(NetworkHelper(null))
    val json =
      """
      {
        "description": "<p>Cyberpunk 2077 is an open-world action-adventure RPG set in Night City.</p><p>[OBJ]</p>"
      }
      """.trimIndent()

    val res = gog.parseProductDetails("1423049311", json, 1000L) as StoreFetchResult.Success
    assertNotNull(res.data.description)
    assertTrue(res.data.description!!.value.contains("Cyberpunk 2077"))
    assertFalse(res.data.description!!.value.contains("OBJ"))
  }

  @Test
  fun `deal notification evaluator alerts wishlisted sales and temp giveaways without emojis or F2P noise`() {
    val now = 2_000_000L
    val wishGame = sampleOffer(StoreId.STEAM, "100", "Hollow Knight", 749L).copy(
      offerWindowStartEpochMs = now - 60_000L,
      offerWindowEndEpochMs = now + 3_600_000L,
    )
    val epicFree = sampleOffer(StoreId.EPIC, "e1", "Celeste", 0L, isFree = true).copy(
      offerWindowStartEpochMs = now - 60_000L,
      offerWindowEndEpochMs = now + 3_600_000L,
    )
    val steamF2p = sampleOffer(StoreId.STEAM, "570", "Dota 2", 0L, isFree = true).let {
      it.copy(
        price = it.price!!.copy(
          originalAmountMinorUnits = null,
          formattedOriginal = null,
          discountPercent = 0,
          isConfirmedFree = false,
          freeType = OfferFreeType.PERMANENTLY_FREE_OR_F2P,
        )
      )
    }
    val sampleFree = sampleOffer(StoreId.EPIC, "s1", "Sample Only", 0L, isFree = true).copy(
      isSampleData = true
    )
    val futureGiveaway = sampleOffer(StoreId.EPIC, "f1", "Future Free", 0L, isFree = true).copy(
      isScheduledUpcoming = true,
      offerWindowStartEpochMs = now + 100_000L,
      offerWindowEndEpochMs = now + 500_000L,
    )

    val deals = GameMatcher.groupOffers(
      offers = listOf(wishGame, epicFree, steamF2p, sampleFree, futureGiveaway),
      wishlistedIds = mapOf(GameMatcher.computeMatchKey("Hollow Knight").toCanonicalId() to 1L),
    )

    val alerts = DealNotificationEvaluator.evaluate(
      deals = deals,
      wishlistedIds = setOf(GameMatcher.computeMatchKey("Hollow Knight").toCanonicalId()),
      alreadyAlertedKeys = emptySet(),
      nowEpochMs = now,
    )

    assertEquals(2, alerts.size)
    val giveawayAlert = alerts.first { it.type == DealAlertType.TEMPORARY_GIVEAWAY }
    assertTrue(giveawayAlert.title.contains("Celeste"))

    val wishAlert = alerts.first { it.type == DealAlertType.WISHLIST_SALE }
    assertTrue(wishAlert.title.contains("Hollow Knight"))
    assertTrue(wishAlert.title.contains("-50%"))

    // Verify no emojis (no surrogate pairs)
    alerts.forEach { alert ->
      assertFalse((alert.title + alert.body).any { Character.isSurrogate(it) })
    }

    // Deduplication blocks repeat alerts
    val repeatAlerts = DealNotificationEvaluator.evaluate(
      deals = deals,
      wishlistedIds = setOf(GameMatcher.computeMatchKey("Hollow Knight").toCanonicalId()),
      alreadyAlertedKeys = alerts.map { it.dedupeKey }.toSet(),
      nowEpochMs = now,
    )
    assertTrue(repeatAlerts.isEmpty())
  }

  @Test
  fun `description fallback follows strict steam then epic then gog order and returns null when all unusable`() {
    val imageOnlyHeadingHtml =
      """
      <h2>ABOUT THE GAME</h2>
      <p><img src="https://cdn.example.com/cyberpunk_gif_1.gif" /></p>
      <h2>KEY FEATURES</h2>
      <p><video><source src="https://cdn.example.com/clip.mp4" /></video></p>
      """.trimIndent()
    val steamImageRemnant = HtmlCleaner.cleanHtmlToPlainText(imageOnlyHeadingHtml)
    // Heading-only text left after stripping GIFs/videos must be rejected as non-readable prose
    assertFalse(DealsRepository.isReadableDescription(steamImageRemnant))

    val steamGood = SourcedValue("Steam full overview of Night City and its mercenary underworld.", StoreId.STEAM)
    val epicGood = SourcedValue("Epic overview describing Night City gangs, fixer contracts, and cyberware.", StoreId.EPIC)
    val gogGood = SourcedValue("GOG overview of Cyberpunk 2077 DRM-free edition in Night City.", StoreId.GOG)
    val steamHeadingOnly = steamImageRemnant?.let { SourcedValue(it, StoreId.STEAM) }

    // 1. Steam readable -> picks Steam
    assertEquals(
      StoreId.STEAM,
      DealsRepository.selectDescriptionByFallbackOrder(steamGood, epicGood, gogGood)?.source,
    )
    // 2. Steam image/heading-only -> falls back to Epic
    assertEquals(
      StoreId.EPIC,
      DealsRepository.selectDescriptionByFallbackOrder(steamHeadingOnly, epicGood, gogGood)?.source,
    )
    // 3. Steam & Epic missing -> falls back to GOG
    assertEquals(
      StoreId.GOG,
      DealsRepository.selectDescriptionByFallbackOrder(null, null, gogGood)?.source,
    )
    // 4. All unusable -> null (section hidden cleanly)
    assertNull(
      DealsRepository.selectDescriptionByFallbackOrder(
        steamHeadingOnly,
        SourcedValue("[OBJ]", StoreId.EPIC),
        SourcedValue("https://www.gog.com/en/game/cyberpunk_2077", StoreId.GOG),
      )
    )
  }

  @Test
  fun `multi-store filter supports any store combination and returns empty when all stores are off`() {
    val steamPaid = sampleOffer(StoreId.STEAM, "s1", "Steam Only", 999L)
    val epicFree = sampleOffer(StoreId.EPIC, "e1", "Epic Freebie", 0L, isFree = true)
    val gogPaid = sampleOffer(StoreId.GOG, "g1", "GOG Classic", 599L)
    val grouped = GameMatcher.groupOffers(listOf(steamPaid, epicFree, gogPaid))

    // Steam + GOG selected -> excludes Epic
    val steamAndGog =
      DealSorter.filterByStoresAndFree(
        deals = grouped,
        selectedStores = setOf(StoreId.STEAM, StoreId.GOG),
        freeOnly = false,
      )
    assertEquals(setOf("Steam Only", "GOG Classic"), steamAndGog.map { it.canonicalTitle }.toSet())

    // All stores off -> strictly empty (never silent unfiltered)
    val noneSelected =
      DealSorter.filterByStoresAndFree(
        deals = grouped,
        selectedStores = emptySet(),
        freeOnly = false,
      )
    assertTrue(noneSelected.isEmpty())

    // Epic + Free Only -> returns Epic Freebie only
    val epicFreeOnly =
      DealSorter.filterByStoresAndFree(
        deals = grouped,
        selectedStores = setOf(StoreId.EPIC),
        freeOnly = true,
      )
    assertEquals(listOf("Epic Freebie"), epicFreeOnly.map { it.canonicalTitle })
  }

  @Test
  fun `search sorter pins wishlisted matches at top while keeping non-wishlisted in relevance order`() {
    val noiseOffer = sampleOffer(StoreId.GOG, "n1", "Gabriel Knight: Sins of the Fathers", 599L)
    val unrelatedWish = sampleOffer(StoreId.STEAM, "u1", "Hollow Knight", 749L)
    val exactOffer = sampleOffer(StoreId.STEAM, "s1", "STEINS;GATE", 1199L)
    val sequelOffer = sampleOffer(StoreId.STEAM, "s2", "STEINS;GATE 0", 1399L)
    val eliteOffer = sampleOffer(StoreId.STEAM, "s3", "STEINS;GATE ELITE", 2399L)

    val wishMap =
      mapOf(
        GameMatcher.computeMatchKey("Hollow Knight").toCanonicalId() to 100L,
        GameMatcher.computeMatchKey("STEINS;GATE ELITE").toCanonicalId() to 500L,
      )
    val grouped =
      GameMatcher.groupOffers(
        offers = listOf(noiseOffer, unrelatedWish, sequelOffer, eliteOffer, exactOffer),
        wishlistedIds = wishMap,
      )
    val ranked = SearchRelevanceRanker.rankAndFilter("Steins Gate", grouped)
    val sorted = DealSorter.sortSearchResults(ranked, DealSortOption.DEFAULT)

    // Matching wishlisted item moves to top; non-wishlisted remain in relevance order;
    // unrelated wishlisted ("Hollow Knight") & noise ("Gabriel Knight") are never injected.
    assertEquals(
      listOf("STEINS;GATE ELITE", "STEINS;GATE", "STEINS;GATE 0"),
      sorted.map { it.canonicalTitle },
    )

    // Price ascending still keeps wishlisted match pinned at top, then sorts remaining low-to-high
    val priceAsc = DealSorter.sortSearchResults(ranked, DealSortOption.PRICE_ASC)
    assertEquals(
      listOf("STEINS;GATE ELITE", "STEINS;GATE", "STEINS;GATE 0"),
      priceAsc.map { it.canonicalTitle },
    )
  }

  @Test
  fun `user settings defaults to onboarding incomplete and resolves preset and custom accent colors`() {
    val defaults = UserSettings()
    assertFalse(defaults.hasCompletedOnboarding)
    assertTrue(defaults.checkForUpdatesOnStart)
    assertNull(defaults.ignoredUpdateVersion)
    assertEquals(AppThemeMode.SYSTEM, defaults.themeMode)
    assertEquals(Color(AccentPreset.CYAN_PULSE.colorArgb), defaults.effectiveAccentColor)

    val customSettings =
      defaults.copy(
        themeMode = AppThemeMode.AMOLED,
        accentPreset = AccentPreset.CUSTOM,
        customAccentArgb = 0xFF123456,
        hasCompletedOnboarding = true,
      )
    assertTrue(customSettings.hasCompletedOnboarding)
    assertEquals(AppThemeMode.AMOLED, customSettings.themeMode)
    assertEquals(Color(0xFF123456), customSettings.effectiveAccentColor)
  }

  private fun sampleOffer(
    store: StoreId,
    id: String,
    title: String,
    priceMinor: Long,
    isFree: Boolean = false,
    currency: String = "USD",
  ): StoreOffer {
    return StoreOffer(
      store = store,
      storeItemId = id,
      title = title,
      price =
        PriceInfo(
          amountMinorUnits = priceMinor,
          originalAmountMinorUnits = if (isFree) 1999L else priceMinor + 500L,
          currencyCode = currency,
          formattedFinal = if (isFree) "Free" else PriceComparator.formatCurrency(priceMinor, currency),
          formattedOriginal = PriceComparator.formatCurrency(priceMinor + 500L, currency),
          discountPercent = if (isFree) 100 else 50,
          isConfirmedFree = isFree,
          regionCode = "US",
          freeType = if (isFree) OfferFreeType.TEMPORARY_GIVEAWAY else OfferFreeType.NONE,
        ),
      storePageUrl = "https://example.com/$id",
    )
  }

  @Test
  fun `epic parser retains multiple active free games and handles multi-window promos and regional decimals`() {
    val epic = EpicDataSource(NetworkHelper(null))
    val nowMs = Instant.parse("2026-12-02T12:00:00.000Z").toEpochMilli()
    val json =
      """
      {
        "data": {
          "Catalog": {
            "searchStore": {
              "paging": { "count": 4, "total": 4 },
              "elements": [
                {
                  "title": "Celeste",
                  "id": "free_1",
                  "namespace": "ns_1",
                  "productSlug": "celeste",
                  "offerType": "BASE_GAME",
                  "price": { "totalPrice": { "originalPrice": 1999, "discountPrice": 0, "currencyCode": "GBP", "currencyInfo": { "decimals": 2 } } },
                  "promotions": {
                    "promotionalOffers": [
                      {
                        "promotionalOffers": [
                          { "startDate": "2026-11-20T16:00:00.000Z", "endDate": "2026-11-27T16:00:00.000Z", "discountSetting": { "discountPercentage": 50 } },
                          { "startDate": "2026-12-01T16:00:00.000Z", "endDate": "2026-12-08T16:00:00.000Z", "discountSetting": { "discountPercentage": 0 } }
                        ]
                      }
                    ],
                    "upcomingPromotionalOffers": []
                  }
                },
                {
                  "title": "Trial of Valor",
                  "id": "free_2",
                  "namespace": "ns_2",
                  "productSlug": "trial-of-valor",
                  "offerType": "BASE_GAME",
                  "price": { "totalPrice": { "originalPrice": 1500, "discountPrice": 0, "currencyCode": "JPY", "currencyInfo": { "decimals": 0 } } },
                  "promotions": {
                    "promotionalOffers": [],
                    "upcomingPromotionalOffers": [
                      {
                        "promotionalOffers": [
                          { "startDate": "2026-12-01T16:00:00.000Z", "endDate": "2026-12-08T16:00:00.000Z", "discountSetting": { "discountPercentage": 0 } }
                        ]
                      }
                    ]
                  }
                },
                {
                  "title": "Always Free Online",
                  "id": "f2p_1",
                  "namespace": "ns_f2p",
                  "offerType": "BASE_GAME",
                  "price": { "totalPrice": { "originalPrice": 0, "discountPrice": 0, "currencyCode": "GBP" } },
                  "promotions": { "promotionalOffers": [], "upcomingPromotionalOffers": [] }
                },
                {
                  "title": "Next Week Gift",
                  "id": "free_next",
                  "namespace": "ns_next",
                  "productSlug": "next-week-gift",
                  "offerType": "BASE_GAME",
                  "price": { "totalPrice": { "originalPrice": 1499, "discountPrice": 1499, "currencyCode": "GBP" } },
                  "promotions": {
                    "promotionalOffers": [],
                    "upcomingPromotionalOffers": [
                      {
                        "promotionalOffers": [
                          { "startDate": "2026-12-08T16:00:00.000Z", "endDate": "2026-12-15T16:00:00.000Z", "discountSetting": { "discountPercentage": 0 } }
                        ]
                      }
                    ]
                  }
                }
              ]
            }
          }
        }
      }
      """.trimIndent()

    val outcome = epic.parseFreeGamesJsonWithStats(json, StoreRegion.GB, nowMs, nowEpochMs = nowMs)
    val items = (outcome.result as StoreFetchResult.Success).data
    assertEquals(3, items.size)
    assertEquals(2, outcome.stats.parsedActiveFree)
    assertEquals(1, outcome.stats.parsedUpcomingFree)
    assertEquals(1, outcome.stats.excludedPermanentlyFree)

    val first = items[0].offer
    val second = items[1].offer
    val upcoming = items[2].offer

    assertEquals("https://store.epicgames.com/en-GB/p/celeste", first.storePageUrl)
    assertFalse(first.isScheduledUpcoming)
    assertEquals("Trial of Valor", second.title)
    assertFalse(second.isScheduledUpcoming)
    assertEquals("¥1,500", second.price?.formattedOriginal)
    assertTrue(upcoming.isScheduledUpcoming)
    assertEquals(OfferFreeType.TEMPORARY_GIVEAWAY, upcoming.price?.freeType)

    val grouped = GameMatcher.groupOffers(items.map { it.offer })
    assertEquals(3, grouped.size)
  }

  @Test
  fun `epic catalog paginates across multiple pages and repository flags partial failures accurately`() = runBlocking {
    val requestedUrls = mutableListOf<String>()
    val requestedStarts = mutableListOf<Int>()
    var failSecondGraphQlPage = false
    val activeStartIso = Instant.now().minusSeconds(86_400L).toString()
    val activeEndIso = Instant.now().plusSeconds(86_400L * 7L).toString()
    val paidEndIso = Instant.now().plusSeconds(86_400L * 9L).toString()

    val fakeNetwork =
      object : NetworkHelper(null) {
        override suspend fun getString(
          store: StoreId,
          url: String,
          headers: Map<String, String>,
        ): StoreFetchResult<String> {
          requestedUrls += url
          return when {
            url.startsWith(EpicDataSource.FREE_GAMES_CDN_PRIMARY) ->
              StoreFetchResult.Error(StoreId.EPIC, "Primary CDN edge reset", httpCode = 502)
            url.startsWith(EpicDataSource.FREE_GAMES_CDN_FALLBACK) ->
              StoreFetchResult.Success(
                """
                {
                  "data": {
                    "Catalog": {
                      "searchStore": {
                        "elements": [
                          {
                            "title": "Active Freebie One",
                            "id": "free_a",
                            "namespace": "ns_a",
                            "productSlug": "active-freebie-one",
                            "offerType": "BASE_GAME",
                            "price": { "totalPrice": { "originalPrice": 1999, "discountPrice": 0, "currencyCode": "USD" } },
                            "promotions": { "promotionalOffers": [ { "promotionalOffers": [ { "startDate": "$activeStartIso", "endDate": "$activeEndIso", "discountSetting": { "discountPercentage": 0 } } ] } ] }
                          },
                          {
                            "title": "Active Freebie Two",
                            "id": "free_b",
                            "namespace": "ns_b",
                            "productSlug": "active-freebie-two",
                            "offerType": "BASE_GAME",
                            "price": { "totalPrice": { "originalPrice": 2499, "discountPrice": 0, "currencyCode": "USD" } },
                            "promotions": { "promotionalOffers": [ { "promotionalOffers": [ { "startDate": "$activeStartIso", "endDate": "$activeEndIso", "discountSetting": { "discountPercentage": 0 } } ] } ] }
                          }
                        ]
                      }
                    }
                  }
                }
                """.trimIndent()
              )
            store == StoreId.STEAM -> StoreFetchResult.Success("""{"specials":{"items":[]}}""")
            store == StoreId.GOG -> StoreFetchResult.Success("""{"products":[]}""")
            else -> StoreFetchResult.Error(store, "Unexpected GET $url")
          }
        }

        override suspend fun postJson(
          store: StoreId,
          url: String,
          jsonBody: String,
          headers: Map<String, String>,
        ): StoreFetchResult<String> {
          requestedUrls += url
          val start = JSONObject(jsonBody).getJSONObject("variables").optInt("start", 0)
          requestedStarts += start
          if (start == 0) {
            return StoreFetchResult.Success(
              """
              {
                "data": {
                  "Catalog": {
                    "searchStore": {
                      "paging": { "count": 40, "total": 4 },
                      "elements": [
                        {
                          "title": "Active Freebie One",
                          "id": "free_a",
                          "namespace": "ns_a",
                          "productSlug": "active-freebie-one",
                          "offerType": "BASE_GAME",
                          "price": { "totalPrice": { "originalPrice": 1999, "discountPrice": 0, "currencyCode": "USD" } }
                        },
                        {
                          "title": "Paid Epic Deal One",
                          "id": "paid_1",
                          "namespace": "ns_p1",
                          "productSlug": "paid-epic-deal-one",
                          "offerType": "BASE_GAME",
                          "price": {
                            "totalPrice": { "originalPrice": 2999, "discountPrice": 1499, "currencyCode": "USD" },
                            "lineOffers": [ { "appliedRules": [ { "endDate": "$paidEndIso", "discountSetting": { "discountPercentage": 50 } } ] } ]
                          }
                        },
                        {
                          "title": "Zero Discount Item",
                          "id": "nondisc_1",
                          "namespace": "ns_nd",
                          "offerType": "BASE_GAME",
                          "price": { "totalPrice": { "originalPrice": 1999, "discountPrice": 1999, "currencyCode": "USD" } }
                        }
                      ]
                    }
                  }
                }
              }
              """.trimIndent()
            )
          }
          if (failSecondGraphQlPage) {
            return StoreFetchResult.RateLimited(StoreId.EPIC, "HTTP 429 on page 2")
          }
          return StoreFetchResult.Success(
            """
            {
              "data": {
                "Catalog": {
                  "searchStore": {
                    "paging": { "count": 40, "total": 4 },
                    "elements": [
                      {
                        "title": "Paid Epic Deal Page Two",
                        "id": "paid_2",
                        "namespace": "ns_p2",
                        "productSlug": "paid-epic-deal-page-two",
                        "offerType": "BASE_GAME",
                        "price": { "totalPrice": { "originalPrice": 3999, "discountPrice": 999, "currencyCode": "USD" } }
                      }
                    ]
                  }
                }
              }
            }
            """.trimIndent()
          )
        }
      }

    val cacheDao =
      object : StoreCacheDao {
        private val map = mutableMapOf<String, CachedStoreSnapshotEntity>()
        override suspend fun getSnapshot(cacheKey: String) = map[cacheKey]
        override suspend fun getAllSnapshots() = map.values.toList()
        override suspend fun upsertSnapshot(snapshot: CachedStoreSnapshotEntity) {
          map[snapshot.cacheKey] = snapshot
        }
        override suspend fun clearAll() {
          map.clear()
        }
      }

    val repo =
      DealsRepository(
        steamDataSource = SteamDataSource(fakeNetwork),
        epicDataSource = EpicDataSource(fakeNetwork),
        gogDataSource = GogDataSource(fakeNetwork),
        storeCacheDao = cacheDao,
        networkHelper = fakeNetwork,
      )

    // Case A: Full paginated load across page 0 + page 1
    val fullSnapshot = repo.fetchAllDeals(StoreRegion.US, useSampleMode = false, emptyMap(), emptyMap())
    assertTrue(requestedUrls.any { it.startsWith(EpicDataSource.FREE_GAMES_CDN_PRIMARY) })
    assertFalse(requestedUrls.any { it.contains("static-ak.epicgames.com") })
    assertEquals(listOf(0, 3), requestedStarts)
    assertTrue(fullSnapshot.storeStatuses[StoreId.EPIC] is StoreSyncStatus.Loaded)

    val epicTitles =
      fullSnapshot.deals
        .filter { it.storeOffers[StoreId.EPIC] is StoreOfferState.Available }
        .map { it.canonicalTitle }
        .toSet()
    assertEquals(
      setOf("Active Freebie One", "Active Freebie Two", "Paid Epic Deal One", "Paid Epic Deal Page Two"),
      epicTitles,
    )
    val page1PaidDeal = fullSnapshot.deals.first { it.canonicalTitle == "Paid Epic Deal One" }
    assertNotNull(page1PaidDeal.offerEndEpochMs)

    val diag = repo.lastEpicIngestionDiagnostics
    assertNotNull(diag)
    assertEquals(2, diag!!.catalogPagesFetched)
    assertEquals(4, diag.catalogReportedTotal)
    assertEquals(1, diag.excludedNonDiscounted)
    assertEquals(1, diag.deduplicatedWithinEpic)
    assertEquals(4, diag.finalGroupedEpicDeals)

    // Case B: Page 2 fails -> preserves page 1 + freebies AND marks status Partial (not Loaded, not Stale)
    failSecondGraphQlPage = true
    requestedStarts.clear()
    val partialSnapshot = repo.fetchAllDeals(StoreRegion.US, useSampleMode = false, emptyMap(), emptyMap())
    val partialStatus = partialSnapshot.storeStatuses[StoreId.EPIC]
    assertTrue(partialStatus is StoreSyncStatus.Partial)
    assertTrue(partialSnapshot.deals.any { it.canonicalTitle == "Paid Epic Deal One" })
    assertTrue(partialSnapshot.deals.any { it.canonicalTitle == "Active Freebie Two" })
    assertTrue(partialSnapshot.deals.none { it.isStaleCache })
  }

  @Test
  fun `game matcher prefers temporary giveaway over permanently free or upcoming on zero price tie`() {
    val permFree =
      sampleOffer(StoreId.EPIC, "perm", "Moonlit Quest", 0L, isFree = false).let {
        it.copy(
          price =
            it.price!!.copy(
              originalAmountMinorUnits = null,
              formattedFinal = "Free to Play",
              formattedOriginal = null,
              discountPercent = 0,
              isConfirmedFree = false,
              freeType = OfferFreeType.PERMANENTLY_FREE_OR_F2P,
            )
        )
      }
    val activeGiveaway = sampleOffer(StoreId.EPIC, "giveaway", "Moonlit Quest", 0L, isFree = true)
    val upcomingGiveaway =
      sampleOffer(StoreId.EPIC, "giveaway_up", "Moonlit Quest", 0L, isFree = true)
        .copy(isScheduledUpcoming = true)

    val grouped = GameMatcher.groupOffers(listOf(permFree, upcomingGiveaway, activeGiveaway))
    assertEquals(1, grouped.size)
    val chosen = grouped.first()
    assertTrue(chosen.isFreeOffer)
    assertFalse(chosen.isScheduledUpcoming)
    assertEquals("giveaway", chosen.identifiers.epicOfferId)
  }

  @Test
  fun `app update logic compares semantic versions, formats markdown changelog, and chooses release apk`() {
    assertFalse(AppUpdateLogic.isNewerVersion("v1.0", "1.0"))
    assertFalse(AppUpdateLogic.isNewerVersion("1.0.0", "1.0"))
    assertFalse(AppUpdateLogic.isNewerVersion("v1.1.0-beta.1", "1.1.0"))
    assertTrue(AppUpdateLogic.isNewerVersion("v1.0.1", "1.0"))
    assertTrue(AppUpdateLogic.isNewerVersion("v1.10.0", "1.2.0"))
    assertTrue(AppUpdateLogic.isNewerVersion("2.0", "1.9.9"))

    val payload =
      """
      {
        "tag_name": "v1.2.0",
        "name": "Discount Hunter v1.2.0",
        "draft": false,
        "prerelease": false,
        "published_at": "2026-12-01T12:00:00Z",
        "html_url": "https://github.com/JuggyBob/DiscountHunterAndroid/releases/tag/v1.2.0",
        "body": "## What's New\n- Improved **Epic Games** paging\n* Added [release notes](https://github.com/JuggyBob/DiscountHunterAndroid) viewer\n- Fixed `Light` theme borders",
        "assets": [
          {
            "name": "app-debug.apk",
            "state": "uploaded",
            "size": 12000000,
            "browser_download_url": "https://github.com/JuggyBob/DiscountHunterAndroid/releases/download/v1.2.0/app-debug.apk"
          },
          {
            "name": "discount-hunter-v1.2.0-release.apk",
            "state": "uploaded",
            "size": 15728640,
            "browser_download_url": "https://github.com/JuggyBob/DiscountHunterAndroid/releases/download/v1.2.0/discount-hunter-v1.2.0-release.apk"
          }
        ]
      }
      """.trimIndent()

    val parsed = AppUpdateLogic.parseLatestReleasePayload(payload, currentVersion = "1.0")
    assertTrue(parsed is AppUpdateCheckResult.UpdateAvailable)
    val available = parsed as AppUpdateCheckResult.UpdateAvailable
    assertEquals("v1.2.0", available.release.tagName)
    assertEquals("1.2.0", available.release.normalizedVersion)
    assertEquals("discount-hunter-v1.2.0-release.apk", available.release.apkFileName)
    assertTrue(available.release.hasDirectApk)
    assertEquals(
      "https://github.com/JuggyBob/DiscountHunterAndroid/releases/download/v1.2.0/discount-hunter-v1.2.0-release.apk",
      available.release.installTargetUrl,
    )
    assertTrue(available.release.changelog.contains("What's New"))
    assertTrue(available.release.changelog.contains("• Improved Epic Games paging"))
    assertTrue(available.release.changelog.contains("• Added release notes viewer"))
    assertFalse(available.release.changelog.contains("**"))
    assertFalse(available.release.changelog.contains("`"))

    // Ignored version check matches normalized or tagged versions and allows newer versions through
    assertTrue(AppUpdateLogic.isVersionIgnored(available.release, "1.2.0"))
    assertTrue(AppUpdateLogic.isVersionIgnored(available.release, "v1.2.0"))
    assertFalse(AppUpdateLogic.isVersionIgnored(available.release, "1.1.0"))

    // Up to date when installed version matches
    val upToDate = AppUpdateLogic.parseLatestReleasePayload(payload, currentVersion = "1.2.0")
    assertTrue(upToDate is AppUpdateCheckResult.UpToDate)

    // Untrusted non-GitHub download URLs are rejected
    assertNull(AppUpdateLogic.sanitizeGitHubUrl("http://github.com/JuggyBob/DiscountHunterAndroid"))
    assertNull(AppUpdateLogic.sanitizeGitHubUrl("https://evil.example.com/app.apk"))

    // Empty releases list yields honest UpToDate note rather than failure
    val emptyListResult = AppUpdateLogic.parseReleasesListPayload("[]", currentVersion = "1.0")
    assertTrue(emptyListResult is AppUpdateCheckResult.UpToDate)
    assertNotNull((emptyListResult as AppUpdateCheckResult.UpToDate).note)
  }

  @Test
  fun `gog paginated discount and zero-price feeds retain multiple giveaways while excluding f2p`() = runBlocking {
    val fakeNetwork =
      object : NetworkHelper(null) {
        override suspend fun getString(
          store: StoreId,
          url: String,
          headers: Map<String, String>,
        ): StoreFetchResult<String> {
          if (store == StoreId.STEAM) return StoreFetchResult.Success("""{"specials":{"items":[]}}""")
          if (store == StoreId.GOG) {
            return when {
              url.contains("order=desc:discount") && url.contains("page=1") ->
                StoreFetchResult.Success(
                  """
                  {
                    "pages": 2,
                    "products": [
                      {
                        "id": 2001,
                        "title": "GOG Giveaway Alpha",
                        "slug": "gog_giveaway_alpha",
                        "price": {
                          "isDiscounted": true,
                          "discountPercentage": 100,
                          "finalMoney": { "amount": "0.00", "currency": "USD" },
                          "baseMoney": { "amount": "19.99", "currency": "USD" }
                        }
                      }
                    ]
                  }
                  """.trimIndent()
                )
              url.contains("order=desc:discount") && url.contains("page=2") ->
                StoreFetchResult.Success(
                  """
                  {
                    "pages": 2,
                    "products": [
                      {
                        "id": 2002,
                        "title": "GOG Deep Discount",
                        "slug": "gog_deep_discount",
                        "price": {
                          "isDiscounted": true,
                          "discountPercentage": 90,
                          "finalMoney": { "amount": "1.99", "currency": "USD" },
                          "baseMoney": { "amount": "19.99", "currency": "USD" }
                        }
                      }
                    ]
                  }
                  """.trimIndent()
                )
              url.contains("price=between:0,0") && url.contains("page=1") ->
                StoreFetchResult.Success(
                  """
                  {
                    "pages": 1,
                    "products": [
                      {
                        "id": 2003,
                        "title": "GOG Flash Giveaway Beta",
                        "slug": "gog_flash_giveaway_beta",
                        "price": {
                          "isDiscounted": false,
                          "discountPercentage": 100,
                          "finalMoney": { "amount": "0.00", "currency": "USD" },
                          "baseMoney": { "amount": "14.99", "currency": "USD" }
                        }
                      },
                      {
                        "id": 2004,
                        "title": "GOG Permanently Free Classic",
                        "slug": "gog_perm_free",
                        "price": {
                          "isDiscounted": false,
                          "discountPercentage": 0,
                          "finalMoney": { "amount": "0.00", "currency": "USD" },
                          "baseMoney": { "amount": "0.00", "currency": "USD" }
                        }
                      }
                    ]
                  }
                  """.trimIndent()
                )
              url.contains("order=desc:bestselling") && url.contains("page=1") ->
                StoreFetchResult.Success(
                  """
                  {
                    "pages": 1,
                    "products": [
                      {
                        "id": 2005,
                        "title": "GOG Top Bestseller Deal",
                        "slug": "gog_top_bestseller",
                        "price": {
                          "isDiscounted": true,
                          "discountPercentage": 50,
                          "finalMoney": { "amount": "14.99", "currency": "USD" },
                          "baseMoney": { "amount": "29.99", "currency": "USD" }
                        }
                      }
                    ]
                  }
                  """.trimIndent()
                )
              else -> StoreFetchResult.Success("""{"pages":1,"products":[]}""")
            }
          }
          return StoreFetchResult.Error(store, "Unexpected GET")
        }

        override suspend fun postJson(
          store: StoreId,
          url: String,
          jsonBody: String,
          headers: Map<String, String>,
        ): StoreFetchResult<String> {
          return StoreFetchResult.Success("""{"data":{"Catalog":{"searchStore":{"elements":[]}}}}""")
        }
      }

    val cacheDao =
      object : StoreCacheDao {
        private val map = mutableMapOf<String, CachedStoreSnapshotEntity>()
        override suspend fun getSnapshot(cacheKey: String) = map[cacheKey]
        override suspend fun getAllSnapshots() = map.values.toList()
        override suspend fun upsertSnapshot(snapshot: CachedStoreSnapshotEntity) {
          map[snapshot.cacheKey] = snapshot
        }
        override suspend fun clearAll() {
          map.clear()
        }
      }

    val repo =
      DealsRepository(
        steamDataSource = SteamDataSource(fakeNetwork),
        epicDataSource = EpicDataSource(fakeNetwork),
        gogDataSource = GogDataSource(fakeNetwork),
        storeCacheDao = cacheDao,
        networkHelper = fakeNetwork,
      )

    val snapshot = repo.fetchAllDeals(StoreRegion.US, useSampleMode = false, emptyMap(), emptyMap())
    val gogDeals =
      snapshot.deals.filter { it.storeOffers[StoreId.GOG] is StoreOfferState.Available }
    val titles = gogDeals.map { it.canonicalTitle }.toSet()

    assertEquals(
      setOf("GOG Giveaway Alpha", "GOG Deep Discount", "GOG Flash Giveaway Beta", "GOG Top Bestseller Deal"),
      titles,
    )
    assertFalse("Permanently free GOG game must remain excluded from Deals", titles.contains("GOG Permanently Free Classic"))
    assertEquals(2, gogDeals.count { it.isFreeOffer })
    assertTrue(snapshot.storeStatuses[StoreId.GOG] is StoreSyncStatus.Loaded)
  }

  @Test
  fun `steam expanded featured and search specials retain 100 percent giveaways while excluding f2p`() = runBlocking {
    val fakeNetwork =
      object : NetworkHelper(null) {
        override suspend fun getString(
          store: StoreId,
          url: String,
          headers: Map<String, String>,
        ): StoreFetchResult<String> {
          if (store != StoreId.STEAM) return StoreFetchResult.Success("""{"products":[]}""")
          return when {
            url.contains("/api/featuredcategories") ->
              StoreFetchResult.Success(
                """
                {
                  "specials": {
                    "items": [
                      { "id": 1001, "name": "Steam Carousel Deal", "discounted": true, "discount_percent": 60, "final_price": 799, "original_price": 1999, "currency": "USD" }
                    ]
                  }
                }
                """.trimIndent()
              )
            url.contains("/api/featured/") ->
              StoreFetchResult.Success(
                """
                {
                  "large_capsules": [
                    { "id": 1002, "name": "Steam Capsule Giveaway", "discounted": true, "discount_percent": 100, "final_price": 0, "original_price": 1499, "currency": "USD" }
                  ]
                }
                """.trimIndent()
              )
            url.contains("/search/results/") && url.contains("maxprice=free") ->
              StoreFetchResult.Success(
                """
                {
                  "success": 1,
                  "pagesize": 50,
                  "total_count": 2,
                  "results_html": "<a href=\"https://store.steampowered.com/app/1003/Hidden_Free_Game/\" class=\"search_result_row\" data-ds-appid=\"1003\"><span class=\"title\">Hidden Free Game</span><div class=\"discount_block search_discount_block\" data-price-final=\"0\" data-discount=\"100\"><div class=\"discount_pct\">-100%</div><div class=\"discount_original_price\">$9.99</div><div class=\"discount_final_price\">Free</div></div></a><a href=\"https://store.steampowered.com/app/1004/Always_Free_F2P/\" class=\"search_result_row\" data-ds-appid=\"1004\"><span class=\"title\">Always Free F2P</span><div class=\"search_price_block\" data-price-final=\"0\"><div class=\"discount_final_price\">Free to Play</div></div></a>"
                }
                """.trimIndent()
              )
            url.contains("/search/results/") && url.contains("start=0") ->
              StoreFetchResult.Success(
                """
                {
                  "success": 1,
                  "pagesize": 50,
                  "total_count": 1,
                  "results_html": "<a href=\"https://store.steampowered.com/app/1005/Non_Featured_Sale/\" class=\"search_result_row\" data-ds-appid=\"1005\"><span class=\"title\">Non Featured Sale</span><div class=\"discount_block search_discount_block\" data-price-final=\"499\" data-discount=\"75\"><div class=\"discount_pct\">-75%</div><div class=\"discount_original_price\">$19.99</div><div class=\"discount_final_price\">$4.99</div></div></a>"
                }
                """.trimIndent()
              )
            else -> StoreFetchResult.Success("""{"success":1,"pagesize":50,"total_count":1,"results_html":""}""")
          }
        }
      }

    val steam = SteamDataSource(fakeNetwork)
    val outcome = steam.fetchFeaturedDealsWithDiagnostics(StoreRegion.US)
    val offers = (outcome.result as StoreFetchResult.Success).data
    val titles = offers.map { it.title }.toSet()

    assertEquals(
      setOf("Steam Carousel Deal", "Steam Capsule Giveaway", "Hidden Free Game", "Non Featured Sale"),
      titles,
    )
    assertFalse("Permanently F2P title must not be parsed as giveaway", titles.contains("Always Free F2P"))

    val hiddenFree = offers.first { it.storeItemId == "1003" }
    assertTrue(hiddenFree.price?.isTemporaryFreePromotion == true)
    assertEquals(OfferFreeType.TEMPORARY_GIVEAWAY, hiddenFree.price?.freeType)
    assertEquals("$9.99", hiddenFree.price?.formattedOriginal)
  }

  @Test
  fun `steam retains paid discounted games containing trial or prologue in title while dropping zero-price demos`() = runBlocking {
    val fakeNetwork =
      object : NetworkHelper(null) {
        override suspend fun getString(
          store: StoreId,
          url: String,
          headers: Map<String, String>,
        ): StoreFetchResult<String> {
          if (store != StoreId.STEAM) return StoreFetchResult.Success("""{"products":[]}""")
          return when {
            url.contains("/api/featuredcategories") ->
              StoreFetchResult.Success(
                """
                {
                  "specials": {
                    "items": [
                      { "id": 3001, "name": "Phantom: Prologue", "discounted": true, "discount_percent": 50, "final_price": 799, "original_price": 1599, "currency": "USD" },
                      { "id": 3002, "name": "Phantom: Demo", "discounted": true, "discount_percent": 100, "final_price": 0, "original_price": 999, "currency": "USD" }
                    ]
                  }
                }
                """.trimIndent()
              )
            url.contains("/search/results/") && url.contains("start=0") && !url.contains("maxprice=free") ->
              StoreFetchResult.Success(
                """
                {
                  "success": 1,
                  "pagesize": 50,
                  "total_count": 2,
                  "results_html": "<a href=\"https://store.steampowered.com/app/3003/Trials_of_Odin/\" class=\"search_result_row\" data-ds-appid=\"3003\"><span class=\"title\">Trial of Steel</span><div class=\"discount_block search_discount_block\" data-price-final=\"499\" data-discount=\"50\"><div class=\"discount_pct\">-50%</div><div class=\"discount_original_price\">$9.99</div><div class=\"discount_final_price\">$4.99</div></div></a><a href=\"https://store.steampowered.com/app/3004/Free_Demo/\" class=\"search_result_row\" data-ds-appid=\"3004\"><span class=\"title\">Free Trial Demo</span><div class=\"discount_block search_discount_block\" data-price-final=\"0\" data-discount=\"100\"><div class=\"discount_pct\">-100%</div><div class=\"discount_original_price\">$9.99</div><div class=\"discount_final_price\">Free</div></div></a>"
                }
                """.trimIndent()
              )
            else -> StoreFetchResult.Success("""{"success":1,"pagesize":50,"total_count":0,"results_html":""}""")
          }
        }
      }

    val steam = SteamDataSource(fakeNetwork)
    val offers = (steam.fetchFeaturedDealsWithDiagnostics(StoreRegion.US).result as StoreFetchResult.Success).data
    val titles = offers.map { it.title }.toSet()

    assertTrue(titles.contains("Phantom: Prologue"))
    assertTrue(titles.contains("Trial of Steel"))
    assertFalse(titles.contains("Phantom: Demo"))
    assertFalse(titles.contains("Free Trial Demo"))
  }

  @Test
  fun `releases fallback parser skips draft and prerelease entries to find stable update`() {
    val json =
      """
      [
        { "tag_name": "v2.0.0-rc1", "draft": false, "prerelease": true, "html_url": "https://github.com/JuggyBob/DiscountHunterAndroid/releases/tag/v2.0.0-rc1" },
        { "tag_name": "v1.9.0", "draft": true, "prerelease": false, "html_url": "https://github.com/JuggyBob/DiscountHunterAndroid/releases/tag/v1.9.0" },
        { "tag_name": "v1.5.0", "name": "Discount Hunter v1.5.0", "draft": false, "prerelease": false, "body": "- Stable build", "html_url": "https://github.com/JuggyBob/DiscountHunterAndroid/releases/tag/v1.5.0" }
      ]
      """.trimIndent()

    val res = AppUpdateLogic.parseReleasesListPayload(json, currentVersion = "1.0")
    assertTrue(res is AppUpdateCheckResult.UpdateAvailable)
    assertEquals("v1.5.0", (res as AppUpdateCheckResult.UpdateAvailable).release.tagName)
  }
}
