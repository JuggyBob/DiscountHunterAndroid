package com.discounthunter.android.ui.wishlist

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.core.model.ScheduleStatus
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.data.cache.SnapshotStore
import com.discounthunter.android.data.net.Outcome
import com.discounthunter.android.data.repo.DealRepository
import com.discounthunter.android.data.repo.GameDetailRepository
import com.discounthunter.android.data.settings.DeviceRegion
import com.discounthunter.android.data.settings.SettingsRepository
import com.discounthunter.android.data.source.FakeEpic
import com.discounthunter.android.data.source.FakeGog
import com.discounthunter.android.data.source.FakeSteam
import com.discounthunter.android.data.source.SteamSource
import com.discounthunter.android.data.source.StoreFetch
import com.discounthunter.android.data.source.steamDetails
import com.discounthunter.android.data.wishlist.WishlistRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

/**
 * The wishlist rows always show a *real* price, not merely the presence of a quote.
 *
 * A saved game that appears in the feed gets its quote from that deal; a saved game the feed missed
 * gets one from the detail repository's price-only lookup. Either way "on sale" is derived from an
 * actual discount, and a single failed lookup cannot blank the other rows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WishlistViewModelTest {

    /** One virtual-time scope per test; its dispatcher is also installed as `Dispatchers.Main`. */
    private lateinit var testScope: TestScope
    private lateinit var directory: java.io.File

    private val dispatcher: CoroutineDispatcher get() = testScope.coroutineContext[CoroutineDispatcher]!!

    @Before
    fun setUp() {
        testScope = TestScope()
        Dispatchers.setMain(dispatcher)
        directory = Files.createTempDirectory("wishlist-vm-test").toFile()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        directory.deleteRecursively()
    }

    private fun deal(id: String, price: Double, retail: Double, savings: Double) = Deal(
        id = id,
        title = "A Saved Game",
        thumbUrl = "",
        salePrice = price,
        normalPrice = retail,
        savingsPercent = savings,
        store = StoreId.STEAM,
        identity = GameIdentity.steam(id.removePrefix("steam_").toInt()),
        storeUrl = "https://store.steampowered.com/app/$id/",
    )

    private suspend fun TestScope.wishlistRepository(entries: List<WishlistEntry>): WishlistRepository {
        val settings = SettingsRepository(MemoryDataStore())
        settings.setWishlist(entries)
        val wishlist = WishlistRepository(settings, this)
        wishlist.loadOnce()
        return wishlist
    }

    private fun dealsRepository(vararg sources: FakeSteam): DealRepository = DealRepository(
        steam = sources.firstOrNull() ?: FakeSteam(),
        gog = FakeGog(),
        epic = FakeEpic(),
        snapshots = SnapshotStore(directory, dispatcher),
    )

    private fun detailRepository(steam: SteamSource = FakeSteam()) =
        GameDetailRepository(steam, FakeGog(), FakeEpic())

    private fun createWishlistViewModel(
        wishlist: WishlistRepository,
        deals: DealRepository,
        detail: GameDetailRepository,
    ) = WishlistViewModel(
        wishlistRepository = wishlist,
        dealsRepository = deals,
        region = DeviceRegion.from("US"),
        detailRepository = detail,
    )

    /** Collects long enough for the init refresh and all price lookups to settle. */
    private suspend fun TestScope.settledState(vm: WishlistViewModel): WishlistUiState {
        var latest = WishlistUiState()
        val job = launch { vm.uiState.collect { latest = it } }
        runCurrent()
        advanceUntilIdle()
        job.cancel()
        return latest
    }

    @Test
    fun `a non discounted wishlist game still has a quote but is not on sale`() = runTest(dispatcher) {
        val fullPrice = deal("steam_101", price = 59.99, retail = 59.99, savings = 0.0)
        val entry = WishlistEntry.fromDeal(fullPrice, 1_700_000_000_000L)
        val vm = createWishlistViewModel(
            wishlist = wishlistRepository(listOf(entry)),
            deals = dealsRepository(FakeSteam(deals = listOf(fullPrice))),
            detail = detailRepository(),
        )

        val row = settledState(vm).rows.single()

        assertNotNull("a real price must be shown even without a discount", row.priceQuote)
        assertEquals(59.99, row.priceQuote!!.price, 0.001)
        assertEquals(59.99, row.priceQuote!!.retailPrice!!, 0.001)
        assertFalse(row.priceQuote!!.isOnSale)
        assertFalse(row.isOnSale)
        assertNotNull("the deal stays available for the Get-deal hand-off", row.liveDeal)
    }

    @Test
    fun `a saved game missing from the feed gets a real price from the detail lookup`() =
        runTest(dispatcher) {
            val entry = WishlistEntry(
                key = "s1:a202",
                titleKey = "shadowofthetitangame",
                title = "Shadow of the Titan Game",
                store = StoreId.STEAM,
                appId = 202,
                addedAt = 1_700_000_000_000L,
            )
            val steam = FakeSteam(
                detailsByAppId = mapOf(
                    "202" to steamDetails(
                        appId = 202,
                        name = "Shadow of the Titan Game",
                        finalPrice = 19.99,
                        initialPrice = 59.99,
                        discountPercent = 67,
                    ),
                ),
            )
            val vm = createWishlistViewModel(
                wishlist = wishlistRepository(listOf(entry)),
                deals = dealsRepository(),
                detail = detailRepository(steam),
            )

            val row = settledState(vm).rows.single()

            assertNull("no feed match means no live deal", row.liveDeal)
            assertNotNull("a real price must still resolve", row.priceQuote)
            assertEquals(19.99, row.priceQuote!!.price, 0.001)
            assertEquals("USD", row.priceQuote!!.currencyCode)
            assertEquals(StoreId.STEAM, row.priceQuote!!.store)
            assertTrue(row.priceQuote!!.isOnSale)
            assertTrue(row.isOnSale)
        }

    @Test
    fun `a first fetch failure is recovered by refresh without recreating the screen`() =
        runTest(dispatcher) {
            val discounted = deal("steam_303", price = 9.99, retail = 39.99, savings = 75.0)
            var attempts = 0
            val flaky = object : SteamSource by FakeSteam(deals = listOf(discounted)) {
                // DealRepository calls fetchDealsDetailed, not fetchDeals. Overriding only the
                // latter left the first fetch succeeding and the failure assertion meaningless.
                override suspend fun fetchDealsDetailed(
                    limit: Int,
                    country: String,
                    currencyCode: String,
                ): StoreFetch<List<Deal>> {
                    attempts++
                    if (attempts == 1) throw IllegalStateException("Steam is down")
                    return FakeSteam(deals = listOf(discounted))
                        .fetchDealsDetailed(limit, country, currencyCode)
                }
            }
            val entry = WishlistEntry.fromDeal(discounted, 1_700_000_000_000L)
            val vm = createWishlistViewModel(
                wishlist = wishlistRepository(listOf(entry)),
                deals = DealRepository(flaky, FakeGog(), FakeEpic(), SnapshotStore(directory, dispatcher)),
                detail = detailRepository(),
            )

            val first = settledState(vm)
            assertTrue("the first load still settles", first.hasLoadedFeed)
            assertTrue(first.liveDeals.isEmpty())

            vm.refresh()
            val afterRefresh = settledState(vm)

            assertEquals(1, afterRefresh.liveDeals.size)
            assertEquals(9.99, afterRefresh.rows.single().priceQuote!!.price, 0.001)
            assertTrue(afterRefresh.rows.single().isOnSale)
        }

    @Test
    fun `one failed detail lookup never blanks another row`() = runTest(dispatcher) {
        val good = WishlistEntry(
            key = "s1:a404",
            titleKey = "agoodgame",
            title = "A Good Game",
            store = StoreId.STEAM,
            appId = 404,
            addedAt = 1_700_000_000_000L,
        )
        val broken = good.copy(
            key = "s1:a405",
            titleKey = "abrokengame",
            title = "A Broken Game",
            appId = 405,
        )
        val steam = object : SteamSource by FakeSteam() {
            override suspend fun fetchAppDetails(
                identity: GameIdentity,
                country: String,
            ): Outcome<com.discounthunter.android.data.steam.SteamAppDetails?> {
                if (identity.id == "405") throw IllegalStateException("one app is unreachable")
                return Outcome.Success(
                    steamDetails(404, "A Good Game", finalPrice = 14.99, initialPrice = 29.99, discountPercent = 50),
                )
            }
        }
        val vm = createWishlistViewModel(
            wishlist = wishlistRepository(listOf(good, broken)),
            deals = dealsRepository(),
            detail = detailRepository(steam),
        )

        val rows = settledState(vm).rows

        assertEquals(2, rows.size)
        assertNotNull(rows.first { it.entry.key == good.key }.priceQuote)
        assertNull("only this row is unavailable", rows.first { it.entry.key == broken.key }.priceQuote)
    }

    @Test
    fun `an upcoming giveaway never reads as a live sale`() = runTest(dispatcher) {
        val upcoming = deal("steam_606", price = 0.0, retail = 19.99, savings = 100.0)
            .copy(scheduleStatus = ScheduleStatus.UPCOMING)
        val entry = WishlistEntry.fromDeal(upcoming, 1_700_000_000_000L)
        val vm = createWishlistViewModel(
            wishlist = wishlistRepository(listOf(entry)),
            deals = dealsRepository(FakeSteam(deals = listOf(upcoming))),
            detail = detailRepository(),
        )

        val row = settledState(vm).rows.single()

        assertNull("an announced giveaway is not a live deal", row.liveDeal)
        assertFalse(row.isOnSale)
    }

    @Test
    fun `a game saved after init gets a real discounted quote without a manual refresh`() =
        runTest(dispatcher) {
            val entry = WishlistEntry(
                key = "s1:a707",
                titleKey = "newlysavedgame",
                title = "Newly Saved Game",
                store = StoreId.STEAM,
                appId = 707,
                addedAt = 1_700_000_000_000L,
            )
            val steam = FakeSteam(
                detailsByAppId = mapOf(
                    "707" to steamDetails(
                        appId = 707,
                        name = "Newly Saved Game",
                        finalPrice = 14.99,
                        initialPrice = 59.99,
                        discountPercent = 75,
                    ),
                ),
            )
            val settings = SettingsRepository(MemoryDataStore())
            val wishlist = WishlistRepository(settings, this)
            val vm = createWishlistViewModel(
                wishlist = wishlist,
                deals = dealsRepository(),
                detail = detailRepository(steam),
            )

            assertTrue("the wishlist starts empty", settledState(vm).rows.isEmpty())

            // The bug: the row used to keep `priceQuote == null` because resolution only ran in
            // refresh() at init, so a game saved later read "Price unavailable".
            wishlist.toggle(entry)

            val row = settledState(vm).rows.single()
            assertNotNull("a game saved later must still resolve a price", row.priceQuote)
            assertEquals(14.99, row.priceQuote!!.price, 0.001)
            assertEquals(59.99, row.priceQuote!!.retailPrice!!, 0.001)
            assertEquals("USD", row.priceQuote!!.currencyCode)
            assertTrue(row.priceQuote!!.isOnSale)
            assertTrue(row.isOnSale)

            wishlist.remove(entry.key, entry.titleKey)
            assertTrue("removing the entry leaves no row", settledState(vm).rows.isEmpty())
        }

    @Test
    fun `an entry missing its id fields is still openable from its url or durable key`() =
        runTest(dispatcher) {
            val steam = WishlistEntry(
                key = "tshadowofthetitan",
                titleKey = "shadowofthetitan",
                title = "Shadow of the Titan",
                store = StoreId.STEAM,
                appId = null,
                url = "https://store.steampowered.com/app/202/?utm=1",
                addedAt = 1L,
            )
            val gog = WishlistEntry(
                key = "tgoldenarena",
                titleKey = "goldenarena",
                title = "Golden Arena",
                store = StoreId.GOG,
                gogSlug = "",
                url = "https://www.gog.com/en/game/golden_arena?utm=1",
                addedAt = 2L,
            )
            val durable = steam.copy(
                key = "s1:a707",
                titleKey = "anotherquotedgame",
                title = "Another Quoted Game",
                appId = null,
                url = "",
            )

            assertEquals(GameIdentity.steam(202), WishlistRow(steam, null).reference?.identity)
            assertEquals(GameIdentity.gog("golden_arena"), WishlistRow(gog, null).reference?.identity)
            assertEquals(GameIdentity.steam(707), WishlistRow(durable, null).reference?.identity)
        }

    @Test
    fun `a cross store quote routes Get deal to the quoted store`() = runTest(dispatcher) {
        val saved = WishlistEntry(
            key = "s1:a808",
            titleKey = "a quoted game",
            title = "A Quoted Game",
            store = StoreId.STEAM,
            appId = 808,
            addedAt = 1L,
        )
        val quote = PriceQuote(
            price = 4.99,
            retailPrice = 19.99,
            currencyCode = "USD",
            store = StoreId.GOG,
            isFree = false,
            isOnSale = true,
        )
        val gogUrl = "https://www.gog.com/en/game/a_quoted_game"

        val quoted = WishlistRow(saved, null, quote, gogUrl).dealToOpen
        assertEquals(StoreId.GOG, quoted?.store)
        assertEquals(gogUrl, quoted?.storeUrl)

        // Feed path is unchanged: the live deal (saved-store first) still wins outright.
        val live = deal("steam_808", price = 9.99, retail = 19.99, savings = 50.0)
        assertEquals(live.id, WishlistRow(saved, live, null, "").dealToOpen?.id)
        // A same-store quote has nothing to reroute: the saved reference remains the target.
        assertNull(
            WishlistRow(saved, null, quote.copy(store = StoreId.STEAM), "").dealToOpen,
        )
    }

    @Test
    fun `a poof removal completes even when the owning scope is cancelled mid write`() =
        runTest(dispatcher) {
            val entry = WishlistEntry(
                key = "s1:a909",
                titleKey = "cancelled removal",
                title = "Cancelled Removal",
                store = StoreId.STEAM,
                appId = 909,
                addedAt = 1L,
            )
            val store = GatedDataStore()
            val settings = SettingsRepository(store)
            settings.setWishlist(listOf(entry))
            val wishlist = WishlistRepository(settings, this)
            wishlist.loadOnce()
            val vm = createWishlistViewModel(wishlist, dealsRepository(), detailRepository())

            val gate = CompletableDeferred<Unit>()
            store.gate = gate
            vm.removeAfterPoof(entry)
            runCurrent()
            // Navigating away cancels the ViewModel's scope. The confirmed write must still land.
            vm.removalScope.cancel()
            gate.complete(Unit)
            advanceUntilIdle()

            assertTrue(wishlist.entries.value.isEmpty())
        }

    private class MemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    /** Wraps the in-memory store with a gate, so a write can be held open while scope is cancelled. */
    private class GatedDataStore : DataStore<Preferences> {
        private val delegate = MemoryDataStore()
        var gate: CompletableDeferred<Unit>? = null
        override val data: Flow<Preferences> = delegate.data
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            gate?.await()
            return delegate.updateData(transform)
        }
    }
}
