package com.discounthunter.android.data.epic

import com.discounthunter.android.core.model.EpicGiveaway
import com.discounthunter.android.core.model.ScheduleStatus
import com.discounthunter.android.data.cache.CacheKeys
import com.discounthunter.android.data.cache.PayloadCache
import com.discounthunter.android.data.net.HttpClient
import com.discounthunter.android.data.net.Outcome
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

/**
 * Epic's promotion windows are synthetic here: a non-giveaway discount must never enter the
 * free-games feed, and a zero regular price must stay unknown rather than become "Free 0.00".
 */
class EpicServiceTest {

    private val service = EpicService(
        http = com.discounthunter.android.data.net.HttpClient(okhttp3.OkHttpClient(), maxRetries = 0),
        cache = com.discounthunter.android.data.cache.PayloadCache(
            File(System.getProperty("java.io.tmpdir"), "epic-service-test"),
        ),
    )

    private fun promotions(json: String): JsonObject =
        com.discounthunter.android.core.text.Json.parse(json.trimIndent())!! as JsonObject

    private fun window(percent: Double, start: String, end: String, now: Long) = service.findOfferWindow(
        promotions(
            """
            {
              "promotionalOffers": [{
                "promotionalOffers": [{
                  "startDate": "$start",
                  "endDate": "$end",
                  "discountSetting": {"discountType": "PERCENTAGE", "discountPercentage": $percent}
                }]
              }]
            }
            """,
        ),
        now,
    )

    @Test
    fun `a running hundred percent giveaway is current`() {
        val result = window(
            percent = 100.0,
            start = "1970-01-01T00:00:00Z",
            end = "1970-01-02T00:00:00Z",
            now = 43_200_000L,
        )

        assertEquals(ScheduleStatus.CURRENT, result?.first)
        assertEquals(0L, result?.second)
        assertEquals(86_400_000L, result?.third)
    }

    @Test
    fun `a future hundred percent giveaway is upcoming`() {
        val result = window(
            percent = 100.0,
            start = "1970-01-03T00:00:00Z",
            end = "1970-01-04T00:00:00Z",
            now = 0L,
        )

        assertEquals(ScheduleStatus.UPCOMING, result?.first)
    }

    @Test
    fun `an upcoming ordinary discount is not a giveaway`() {
        assertNull(
            window(
                percent = 50.0,
                start = "1970-01-03T00:00:00Z",
                end = "1970-01-04T00:00:00Z",
                now = 0L,
            ),
        )
    }

    @Test
    fun `a discount with no valid percentage is not a giveaway`() {
        val promos = promotions(
            """
            {"promotionalOffers":[{"promotionalOffers":[{
              "startDate":"1970-01-01T00:00:00Z","endDate":"1970-01-02T00:00:00Z"
            }]}]}
            """,
        )

        assertNull(service.findOfferWindow(promos, 43_200_000L))
    }

    @Test
    fun `a zero original price stays unknown`() {
        val element = com.discounthunter.android.core.text.Json.parse(
            """{"price":{"totalPrice":{"originalPrice":0,"discountPrice":0}}}""",
        )

        assertTrue("no regular price was published", service.normalPrice(element).isNaN())
    }

    @Test
    fun `a published regular price is converted to major units`() {
        val element = com.discounthunter.android.core.text.Json.parse(
            """{"price":{"totalPrice":{"originalPrice":1999,"discountPrice":0}}}""",
        )

        assertEquals(19.99, service.normalPrice(element), 0.001)
    }

    // ------------------------------------------------------------------ live feed encodings

    @Test
    fun `a running zero percent window is a giveaway`() {
        val result = window(
            percent = 0.0,
            start = "1970-01-01T00:00:00Z",
            end = "1970-01-02T00:00:00Z",
            now = 43_200_000L,
        )

        assertEquals(ScheduleStatus.CURRENT, result?.first)
    }

    private fun offerDates(group: String): Pair<String, String> {
        // The service reads the wall clock itself, so anchor the windows to it — these tests must
        // never depend on the day they happen to run.
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        return if (group == "promotionalOffers") {
            Instant.ofEpochMilli(now - day).toString() to Instant.ofEpochMilli(now + day).toString()
        } else {
            Instant.ofEpochMilli(now + day).toString() to Instant.ofEpochMilli(now + 2 * day).toString()
        }
    }

    private fun epicElement(
        title: String,
        slug: String,
        percent: Int,
        discountPrice: Int,
        originalPrice: Int,
        group: String = "promotionalOffers",
        slugInOfferMappings: Boolean = false,
    ): String {
        val (start, end) = offerDates(group)
        val slugField = if (slugInOfferMappings) {
            "\"offerMappings\": [{\"pageSlug\": \"$slug\"}]"
        } else {
            "\"productSlug\": \"$slug\""
        }
        return """
        {
          "title": "$title",
          "description": "Description of $title",
          $slugField,
          "keyImages": [{"type": "DieselStoreFrontWide", "url": "https://cdn.epicgames.com/$slug-wide.jpg"}],
          "price": {"totalPrice": {"discountPrice": $discountPrice, "originalPrice": $originalPrice}},
          "promotions": {
            "$group": [{"promotionalOffers": [{
              "startDate": "$start",
              "endDate": "$end",
              "discountSetting": {"discountType": "PERCENTAGE", "discountPercentage": $percent}
            }]}]
          }
        }
        """.trimIndent()
    }

    private fun feedOf(vararg elements: String): List<EpicGiveaway> {
        // A fresh cache per call: fetchFreeGames reads the cache before the network, so injecting a
        // payload there exercises the real feed parser without opening a socket.
        val cache = PayloadCache(File(System.getProperty("java.io.tmpdir"), "epic-feed-${System.nanoTime()}"))
        val feed = EpicService(HttpClient(OkHttpClient(), maxRetries = 0), cache)
        val payload = """{"data":{"Catalog":{"searchStore":{"elements":[${elements.joinToString(",")}]}}}}"""
        return runBlocking {
            cache.write(CacheKeys.epicFreeGames("US"), payload)
            val outcome = feed.fetchFreeGames("US")
            (outcome as? Outcome.Success<List<EpicGiveaway>>)?.value ?: error("feed failed: $outcome")
        }
    }

    @Test
    fun `current live giveaway uses a zero percent window`() {
        val game = feedOf(
            epicElement(
                title = "Bread and Fred",
                slug = "bread-and-fred",
                percent = 0,
                discountPrice = 0,
                originalPrice = 1499,
            ),
        ).single()

        assertEquals("bread-and-fred", game.slug)
        assertEquals(ScheduleStatus.CURRENT, game.status)
        assertEquals(14.99, game.normalPrice, 0.001)
        assertEquals("https://store.epicgames.com/en-US/p/bread-and-fred", game.url)
    }

    @Test
    fun `upcoming giveaway still quotes a nonzero discount price`() {
        val game = feedOf(
            epicElement(
                title = "Strange Antiquities",
                slug = "strange-antiquities",
                percent = 0,
                discountPrice = 1799,
                originalPrice = 1799,
                group = "upcomingPromotionalOffers",
            ),
        ).single()

        assertEquals(ScheduleStatus.UPCOMING, game.status)
        assertEquals(17.99, game.normalPrice, 0.001)
        assertNull("announced giveaways must not become live FREE deals", game.toDeal())
    }

    @Test
    fun `legacy hundred percent giveaway is still parsed`() {
        val game = feedOf(
            epicElement(
                title = "Legacy Free Game",
                slug = "legacy-free-game",
                percent = 100,
                discountPrice = 0,
                originalPrice = 1999,
            ),
        ).single()

        assertEquals(ScheduleStatus.CURRENT, game.status)
        assertEquals(19.99, game.normalPrice, 0.001)
    }

    @Test
    fun `ordinary sale with a partial discount is rejected`() {
        assertTrue(
            feedOf(
                epicElement(
                    title = "Ordinary Sale",
                    slug = "ordinary-sale",
                    percent = 40,
                    discountPrice = 899,
                    originalPrice = 1499,
                ),
            ).isEmpty(),
        )
    }

    @Test
    fun `current zero percent entry with a nonzero discount price is not free`() {
        assertTrue(
            feedOf(
                epicElement(
                    title = "Paid Game",
                    slug = "paid-game",
                    percent = 0,
                    discountPrice = 999,
                    originalPrice = 999,
                ),
            ).isEmpty(),
        )
    }

    @Test
    fun `a live giveaway with no published regular price stays unknown`() {
        val game = feedOf(
            epicElement(
                title = "Firestone",
                slug = "firestone",
                percent = 0,
                discountPrice = 0,
                originalPrice = 0,
            ),
        ).single()

        assertEquals(ScheduleStatus.CURRENT, game.status)
        assertTrue("no regular price was published", game.normalPrice.isNaN())
    }

    @Test
    fun `slug extraction from offer mappings is unchanged`() {
        val game = feedOf(
            epicElement(
                title = "Mapping Slug Game",
                slug = "mapped-slug",
                percent = 0,
                discountPrice = 0,
                originalPrice = 999,
                slugInOfferMappings = true,
            ),
        ).single()

        assertEquals("mapped-slug", game.slug)
    }

    @Test
    fun `a live giveaway is not skipped by an earlier upcoming duplicate`() {
        // Epic repeats a product across catalog namespaces. The old loop claimed the slug for the
        // first (upcoming) copy, so the live copy that followed was discarded and the game never
        // appeared as FREE. Grouping by slug first picks the best window instead.
        val games = feedOf(
            epicElement(
                title = "Duplicate Game",
                slug = "duplicate-game",
                percent = 0,
                discountPrice = 1799,
                originalPrice = 1799,
                group = "upcomingPromotionalOffers",
            ),
            epicElement(
                title = "Duplicate Game",
                slug = "duplicate-game",
                percent = 0,
                discountPrice = 0,
                originalPrice = 1499,
                group = "promotionalOffers",
            ),
        )

        assertEquals(1, games.size)
        val game = games.single()
        assertEquals(ScheduleStatus.CURRENT, game.status)
        assertEquals("duplicate-game", game.slug)
        assertTrue("the live row must still produce a free deal", game.toDeal()?.isFree == true)
    }
}
