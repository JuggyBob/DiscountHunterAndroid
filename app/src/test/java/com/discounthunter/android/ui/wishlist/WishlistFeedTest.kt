package com.discounthunter.android.ui.wishlist

import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.data.cache.SnapshotStore
import com.discounthunter.android.data.repo.DealRepository
import com.discounthunter.android.data.source.FakeEpic
import com.discounthunter.android.data.source.FakeGog
import com.discounthunter.android.data.source.FakeSteam
import com.discounthunter.android.data.source.epicGiveaway
import com.discounthunter.android.data.source.gogProduct
import com.discounthunter.android.data.wishlist.bestLiveDealFor
import com.discounthunter.android.data.wishlist.representsSame
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * The wishlist's feed is independent of the Deals tab.
 *
 * The old implementation was handed `DealsUiState.deals`: whatever was left after the store toggles
 * and the page size. A saved GOG game therefore looked unsold the moment GOG was hidden on the front
 * page. These tests pin the repository-level contract the wishlist now relies on — one request for
 * every major store, with no Deals filtering or paging — and that an excluded store's row still has
 * a real quoted price to show.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WishlistFeedTest {

    private fun repository(): DealRepository = DealRepository(
        steam = FakeSteam(deals = listOf(steamDeal(1))),
        gog = FakeGog(deals = listOf(gogProduct("gog1", "Gog Game"))),
        epic = FakeEpic(listOf(epicGiveaway("free_game", "Free Game"))),
        snapshots = SnapshotStore(
            Files.createTempDirectory("wishlist-feed-test").toFile(),
            UnconfinedTestDispatcher(),
        ),
    )

    private fun steamDeal(appId: Int) = Deal(
        id = "steam_$appId",
        title = "Steam Game $appId",
        thumbUrl = "",
        salePrice = 19.99,
        normalPrice = 39.99,
        savingsPercent = 50.0,
        store = StoreId.STEAM,
        identity = GameIdentity.steam(appId),
        storeUrl = "https://store.steampowered.com/app/$appId/",
    )

    @Test
    fun `the wishlist feed contains every store regardless of Deals store toggles and paging`() =
        runTest {
            val repository = repository()

            // The Deals tab, with two stores switched off and only its first page requested.
            val dealsTab = repository.refreshFeed("US", 25, setOf(StoreId.STEAM))
            // The wishlist: all major stores, a generous fetch size, no paging or filtering.
            val wishlist = repository.refreshFeed("US", WISHLIST_FEED_LIMIT, StoreId.MAJOR.toSet())

            assertEquals(1, dealsTab.deals.size)
            assertEquals(3, wishlist.deals.size)
            assertEquals(
                setOf(StoreId.STEAM, StoreId.GOG, StoreId.EPIC),
                wishlist.deals.map { it.store }.toSet(),
            )
        }

    @Test
    fun `the wishlist feed keeps deals below the Deals page cut-off`() = runTest {
        val deep = (1..55).map { steamDeal(it) }
        val repository = DealRepository(
            steam = FakeSteam(deals = deep),
            gog = FakeGog(),
            epic = FakeEpic(),
            snapshots = SnapshotStore(
                Files.createTempDirectory("wishlist-deep-feed-test").toFile(),
                UnconfinedTestDispatcher(),
            ),
        )

        val feed = repository.refreshFeed("US", WISHLIST_FEED_LIMIT, StoreId.MAJOR.toSet())

        assertEquals(55, feed.deals.size)
        assertTrue(feed.deals.any { it.id == "steam_55" })
    }

    @Test
    fun `a saved game on a store hidden on Deals still resolves to a priced on-sale deal`() =
        runTest {
            val wishlist = repository().refreshFeed("US", WISHLIST_FEED_LIMIT, StoreId.MAJOR.toSet())
            val gogDeal = wishlist.deals.single { it.store == StoreId.GOG }

            assertTrue("the store's own quoted amount must survive", gogDeal.hasKnownPrice)
            assertEquals(9.99, gogDeal.salePrice, 0.001)

            val entry = WishlistEntry(
                key = gogDeal.wishlistKey,
                titleKey = gogDeal.titleKey,
                title = gogDeal.title,
                store = StoreId.GOG,
                addedAt = 1_700_000_000_000L,
            )
            val best = bestLiveDealFor(
                entry.store,
                wishlist.deals.filter { representsSame(entry, it.wishlistKey, it.titleKey) },
            )

            assertEquals(StoreId.GOG, best?.store)
            assertEquals(9.99, best?.salePrice ?: 0.0, 0.001)
        }
}
