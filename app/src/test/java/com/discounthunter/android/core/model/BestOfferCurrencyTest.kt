package com.discounthunter.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The cheapest offer is the cheapest row *within one currency band* — no conversion, no target.
 *
 * The old implementation converted both rows into a target currency to rank them. That made the
 * same game show three different winners in three places when a rate was missing. Now no amount is
 * ever changed: rows are grouped by their quoted code first and only then compared by raw number.
 * Rows whose price was never published cannot win at all. Callers pass the device region's currency
 * code as [GameDetail.bestOffer]'s target, but it remains an ignored display hint.
 */
class BestOfferCurrencyTest {

    private fun offer(
        store: StoreId,
        price: Double,
        currency: String,
    ) = StoreOffer(
        store = store,
        price = price,
        retailPrice = price * 2,
        savingsPercent = 50.0,
        url = "",
        currencyCode = currency,
    )

    private fun detail(vararg offers: StoreOffer) = GameDetail(
        identity = null,
        acceptedIdentities = emptySet(),
        title = "Game",
        heroUrl = "",
        shortDescription = "",
        aboutText = "",
        minimumRequirements = "",
        recommendedRequirements = "",
        developers = emptyList(),
        publishers = emptyList(),
        releaseDate = "",
        genres = emptyList(),
        categories = emptyList(),
        features = emptyList(),
        price = null,
        isFreeToPlay = false,
        screenshots = emptyList(),
        trailers = emptyList(),
        offers = offers.toList(),
        sources = emptyList(),
        storeUrls = emptyMap(),
        steamAppId = null,
        gogSlug = "",
        epicSlug = "",
        epicUpcoming = false,
    )

    @Test
    fun `the lowest quoted number wins inside one currency`() {
        val page = detail(
            offer(StoreId.GOG, 5.50, "USD"),
            offer(StoreId.STEAM, 4.99, "USD"),
        )

        assertEquals(StoreId.STEAM, page.bestOffer("USD", FxRates())?.store)
        assertEquals(StoreId.STEAM, page.bestOffer("EUR", null)?.store)
    }

    @Test
    fun `different currencies are grouped by code rather than comparing raw numbers`() {
        val page = detail(
            offer(StoreId.GOG, 1.99, "USD"),
            offer(StoreId.STEAM, 19.99, "GBP"),
        )

        // 1.99 USD is not "cheaper" than 19.99 GBP — the amounts are in different units. The GBP
        // band sorts first by code; no conversion is attempted and no number is relabelled.
        assertEquals(StoreId.STEAM, page.bestOffer("USD", FxRates())?.store)
        assertEquals(19.99, page.bestOffer("USD", null)?.price ?: 0.0, 0.001)
    }

    @Test
    fun `target and fx are ignored entirely`() {
        val page = detail(
            offer(StoreId.GOG, 1.99, "USD"),
            offer(StoreId.STEAM, 9.99, "USD"),
        )

        assertEquals(1.99, page.bestOffer("GBP", FxRates())?.price ?: 0.0, 0.001)
        assertEquals(1.99, page.bestOffer("USD", null)?.price ?: 0.0, 0.001)
    }

    @Test
    fun `a free offer wins whatever the currency`() {
        val page = detail(
            offer(StoreId.GOG, 9.99, "USD"),
            offer(StoreId.EPIC, 0.0, "EUR"),
        )

        assertEquals(StoreId.EPIC, page.bestOffer("USD", FxRates())?.store)
    }

    @Test
    fun `an unknown price never wins, even with a tiny number`() {
        val unknown = offer(StoreId.STEAM, Double.NaN, "USD")
        val page = detail(
            unknown,
            offer(StoreId.GOG, 59.99, "USD"),
        )

        val best = page.bestOffer("USD", FxRates())
        assertEquals(StoreId.GOG, best?.store)
        assertEquals(true, best?.hasKnownPrice)
    }

    @Test
    fun `negative quoted amounts are treated as unknown`() {
        val page = detail(
            offer(StoreId.STEAM, -1.0, "GBP"),
            offer(StoreId.GOG, 19.99, "USD"),
        )

        assertEquals(StoreId.GOG, page.bestOffer("USD", null)?.store)
    }

    @Test
    fun `when every price is unknown there is no best offer`() {
        val page = detail(
            offer(StoreId.STEAM, Double.NaN, ""),
            offer(StoreId.GOG, Double.NaN, ""),
        )

        assertNull(page.bestOffer("USD", FxRates()))
    }

    @Test
    fun `a blank currency does not disqualify a known price`() {
        // Featured rows carry no code; the number is still real and can be compared with others.
        val page = detail(
            offer(StoreId.STEAM, 4.99, ""),
            offer(StoreId.GOG, 9.99, "USD"),
        )

        assertEquals(StoreId.STEAM, page.bestOffer("USD", null)?.store)
    }

    @Test
    fun `an empty offers table has no best`() {
        assertNull(detail().bestOffer("USD", FxRates()))
    }
}
