package com.discounthunter.android.data.wishlist

import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.core.model.ScheduleStatus
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which deal a wishlist row advertises.
 *
 * The reported bug was that every saved game read "Best: FREE" while the Deals tab showed a real
 * price for it. The cause is that the ranking used to consider *every* offer for the game, so a
 * free giveaway anywhere beat a discounted price on the store the user actually saved — while the
 * row's badge still named the saved store, so the row contradicted itself.
 */
class BestLiveDealTest {

    private fun deal(
        store: StoreId,
        id: String,
        salePrice: Double,
        savings: Double = 20.0,
    ) = Deal(
        id = "$store:$id",
        title = "Elden Ring",
        thumbUrl = "",
        salePrice = salePrice,
        normalPrice = 59.99,
        savingsPercent = savings,
        store = store,
        identity = GameIdentity(store, id),
        storeUrl = "",
    )

    @Test
    fun `the saved store wins over a free giveaway elsewhere`() {
        val best = bestLiveDealFor(
            savedStore = StoreId.GOG,
            candidates = listOf(
                deal(StoreId.GOG, "elden_ring", salePrice = 11.99, savings = 80.0),
                deal(StoreId.EPIC, "elden-ring", salePrice = 0.0, savings = 100.0),
            ),
        )

        assertEquals(StoreId.GOG, best?.store)
        assertEquals(11.99, best!!.salePrice, 0.001)
    }

    @Test
    fun `another store is used only when the saved store has nothing`() {
        val best = bestLiveDealFor(
            savedStore = StoreId.GOG,
            candidates = listOf(
                deal(StoreId.EPIC, "elden-ring", salePrice = 0.0, savings = 100.0),
            ),
        )

        assertEquals(StoreId.EPIC, best?.store)
    }

    @Test
    fun `a free offer on the saved store is still the best`() {
        val best = bestLiveDealFor(
            savedStore = StoreId.EPIC,
            candidates = listOf(
                deal(StoreId.EPIC, "elden-ring", salePrice = 0.0, savings = 100.0),
                deal(StoreId.GOG, "elden_ring", salePrice = 1.99, savings = 96.0),
            ),
        )

        assertEquals(StoreId.EPIC, best?.store)
        assertTrue(best!!.isFree)
    }

    @Test
    fun `the deepest discount on the saved store wins`() {
        val best = bestLiveDealFor(
            savedStore = StoreId.STEAM,
            candidates = listOf(
                deal(StoreId.STEAM, "1245620", salePrice = 47.99, savings = 20.0),
                deal(StoreId.STEAM, "1245620", salePrice = 11.99, savings = 80.0),
            ),
        )

        assertEquals(11.99, best!!.salePrice, 0.001)
    }

    @Test
    fun `no candidates yields nothing rather than a wrong game`() {
        assertNull(bestLiveDealFor(savedStore = StoreId.STEAM, candidates = emptyList()))
    }

    @Test
    fun `a second wishlisted game does not borrow the first one's sale`() {
        val discounted = deal(StoreId.STEAM, "1245620", salePrice = 11.99, savings = 80.0)
            .copy(title = "Elden Ring")
        val unsaved = deal(StoreId.STEAM, "367520", salePrice = 19.99, savings = 10.0)
            .copy(title = "Hollow Knight")
        val entryWithSale = WishlistEntry.fromDeal(discounted, 1_000L)
        val otherEntry = WishlistEntry.fromDeal(unsaved, 2_000L)

        val deals = listOf(discounted)

        assertEquals(discounted.id, bestLiveDealForEntry(entryWithSale, deals)?.id)
        assertNull(
            "a saved game with no matching deal must not advertise another game's discount",
            bestLiveDealForEntry(otherEntry, deals),
        )
    }

    @Test
    fun `an unknown price is ignored for a wishlist row`() {
        val entry = WishlistEntry.fromDeal(deal(StoreId.STEAM, "1", salePrice = 10.0), 1L)
        val unknown = deal(StoreId.STEAM, "1", salePrice = Double.NaN, savings = 90.0)

        assertNull(bestLiveDealForEntry(entry, listOf(unknown)))
    }

    @Test
    fun `an unknown price is ignored even when the deal claims to be free`() {
        val unknown = deal(StoreId.EPIC, "elden-ring", salePrice = Double.NaN, savings = 100.0)
        val entry = WishlistEntry.fromDeal(unknown, 1L)

        assertNull(bestLiveDealForEntry(entry, listOf(unknown)))
    }

    @Test
    fun `an upcoming giveaway is not advertised on a wishlist row`() {
        val upcoming = deal(StoreId.EPIC, "elden-ring", salePrice = 0.0, savings = 100.0)
            .copy(scheduleStatus = ScheduleStatus.UPCOMING)
        val entry = WishlistEntry.fromDeal(upcoming, 1L)

        assertNull(bestLiveDealForEntry(entry, listOf(upcoming)))
    }

    @Test
    fun `two durable id entries with identical titles never borrow each other's deal`() {
        // Both rows carry their own store id, so an identical (even short) title must not make one
        // row advertise the other's discount.
        val discounted = deal(StoreId.STEAM, "111", salePrice = 11.99, savings = 80.0)
            .copy(title = "Star Wars Battlefront 2")
        val other = deal(StoreId.STEAM, "222", salePrice = 19.99, savings = 10.0)
            .copy(title = "Star Wars Battlefront 2")
        assertEquals(discounted.titleKey, other.titleKey)

        val short = discounted.copy(title = "Hades")
        val otherShort = other.copy(title = "Hades")
        val savedShort = WishlistEntry.fromDeal(otherShort, 2L)

        assertNull(bestLiveDealForEntry(WishlistEntry.fromDeal(other, 2L), listOf(discounted)))
        assertNull(bestLiveDealForEntry(savedShort, listOf(short)))
    }

    @Test
    fun `a long exact title matches across different stores`() {
        val title = "The Long Adventure Game Title"
        val saved = WishlistEntry.fromDeal(
            deal(StoreId.STEAM, "111", salePrice = 59.99).copy(title = title),
            1L,
        )
        val otherStoreDeal = deal(StoreId.GOG, "long_adventure", salePrice = 29.99).copy(title = title)

        assertTrue(saved.titleKey.length >= WishlistRepository.DISTINCTIVE_LENGTH)
        assertTrue(
            representsSame(saved, otherStoreDeal.wishlistKey, otherStoreDeal.titleKey, otherStoreDeal.title),
        )
        assertEquals(otherStoreDeal.id, bestLiveDealForEntry(saved, listOf(otherStoreDeal))?.id)
    }

    @Test
    fun `different editions on different stores never borrow a deal`() {
        // The identity key deliberately drops "Remastered Deluxe", so a cross-store match must not
        // rely on it alone: the displayed spelling has to agree too.
        val base = deal(StoreId.STEAM, "111", salePrice = 59.99)
            .copy(title = "Baldur's Gate 3")
        val deluxe = deal(StoreId.GOG, "baldurs_gate_3_deluxe", salePrice = 29.99)
            .copy(title = "Baldur's Gate 3 Remastered Deluxe")
        assertEquals(base.titleKey, deluxe.titleKey)

        val saved = WishlistEntry.fromDeal(base, 1L)
        assertFalse(
            representsSame(saved, deluxe.wishlistKey, deluxe.titleKey, deluxe.title),
        )
        assertNull(bestLiveDealForEntry(saved, listOf(deluxe)))
    }

    @Test
    fun `two durable ids on the same store never borrow even with identical titles`() {
        val title = "Star Wars Battlefront 2"
        val one = deal(StoreId.STEAM, "111", salePrice = 11.99, savings = 80.0).copy(title = title)
        val two = deal(StoreId.STEAM, "222", salePrice = 19.99, savings = 10.0).copy(title = title)
        val saved = WishlistEntry.fromDeal(two, 1L)

        assertEquals(one.titleKey, two.titleKey)
        assertNull(bestLiveDealForEntry(saved, listOf(one)))
    }

    @Test
    fun `equal discounts fall back to the lower price`() {
        val best = bestLiveDealFor(
            savedStore = StoreId.STEAM,
            candidates = listOf(
                deal(StoreId.STEAM, "a", salePrice = 9.99, savings = 50.0),
                deal(StoreId.STEAM, "b", salePrice = 4.99, savings = 50.0),
            ),
        )

        assertEquals(4.99, best!!.salePrice, 0.001)
    }
}