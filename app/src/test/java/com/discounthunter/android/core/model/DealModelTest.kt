package com.discounthunter.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Honest "free" semantics.
 *
 * A 100% badge on a row whose price was never quoted is the classic way a price-less product ends
 * up advertised as FREE. Both [Deal] and [StoreOffer] must know the amount before they claim that.
 */
class DealModelTest {

    private fun deal(salePrice: Double, savings: Double = 100.0) = Deal(
        id = "steam_1",
        title = "Game",
        thumbUrl = "",
        salePrice = salePrice,
        normalPrice = 59.99,
        savingsPercent = savings,
        store = StoreId.STEAM,
        identity = null,
        storeUrl = "",
    )

    private fun offer(price: Double, savings: Double = 100.0) = StoreOffer(
        store = StoreId.STEAM,
        price = price,
        retailPrice = 59.99,
        savingsPercent = savings,
        url = "",
    )

    private fun giveaway(status: ScheduleStatus, normalPrice: Double = 19.99) = EpicGiveaway(
        title = "Free Game",
        description = "",
        thumbUrl = "",
        startMillis = 1_700_000_000_000,
        endMillis = 1_700_600_000_000,
        status = status,
        slug = "free-game",
        url = "https://store.epicgames.com/en-US/p/free-game",
        normalPrice = normalPrice,
    )

    @Test
    fun `a nan sale price with a full discount badge is not free`() {
        val entry = deal(Double.NaN)

        assertFalse(entry.hasKnownPrice)
        assertFalse(entry.isFree)
        assertEquals(
            PriceFormat.UNAVAILABLE_LABEL,
            PriceFormat.priceWith(entry.salePrice, "USD", entry.currencyCode, null),
        )
    }

    @Test
    fun `a negative sale price with a full discount badge is not free`() {
        val entry = deal(-5.0)

        assertFalse(entry.hasKnownPrice)
        assertFalse(entry.isFree)
        assertEquals(PriceFormat.UNAVAILABLE_LABEL, PriceFormat.priceWith(entry.salePrice, "USD", "", null))
    }

    @Test
    fun `a genuine zero price with a full discount badge is free`() {
        assertTrue(deal(0.0).isFree)
    }

    @Test
    fun `a non-zero price with a full discount badge is not free`() {
        // The old 99.5% rule called a $5.99 row free, which hid the price row the user needed.
        val entry = deal(5.99)
        assertTrue(entry.hasKnownPrice)
        assertFalse(entry.isFree)
        assertEquals("-100%", entry.savingsLabel) // the badge is still displayed as reported
        assertTrue(entry.showsOriginalPrice)
    }

    @Test
    fun `a store offer with an unknown price is not free`() {
        assertFalse(offer(Double.NaN).isFree)
        assertFalse(offer(-1.0).isFree)
        assertTrue(offer(0.0).isFree)
    }

    @Test
    fun `an upcoming epic giveaway never becomes a live free deal`() {
        // Even with a perfectly known regular price, an announced giveaway is not claimable yet.
        assertNull(giveaway(ScheduleStatus.UPCOMING).toDeal())
    }

    @Test
    fun `a running epic giveaway is still a free deal`() {
        val result = giveaway(ScheduleStatus.CURRENT).toDeal()

        assertTrue(result != null)
        assertTrue(result!!.isFree)
        assertEquals(ScheduleStatus.CURRENT, result.scheduleStatus)
    }
}
