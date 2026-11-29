package com.discounthunter.android.ui.deals

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.EpicGiveaway
import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.data.cache.SnapshotStore
import com.discounthunter.android.data.net.Outcome
import com.discounthunter.android.data.repo.DealRepository
import com.discounthunter.android.data.settings.DeviceRegion
import com.discounthunter.android.data.settings.SettingsRepository
import com.discounthunter.android.data.source.EpicSource
import com.discounthunter.android.data.source.FakeEpic
import com.discounthunter.android.data.source.FakeGog
import com.discounthunter.android.data.source.FakeSteam
import com.discounthunter.android.data.source.SteamSource
import com.discounthunter.android.data.source.StoreFetch
import com.discounthunter.android.data.source.epicGiveaway
import com.discounthunter.android.data.source.gogProduct
import com.discounthunter.android.data.wishlist.WishlistRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Deals page shows the whole live feed, and store toggles are only a client-side filter.
 *
 * The reported defect was a discounted wishlisted game at rank 45/55 never appearing: the tab asked
 * each store for its display limit, so the row was gone before any filter could have found it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DealsViewModelTest {

    /** One virtual-time scope per test; its dispatcher is also installed as `Dispatchers.Main`. */
    private lateinit var testScope: TestScope
    private lateinit var directory: java.io.File

    private val dispatcher: CoroutineDispatcher get() = testScope.coroutineContext[CoroutineDispatcher]!!

    @Before
    fun setUp() {
        testScope = TestScope()
        Dispatchers.setMain(dispatcher)
        directory = Files.createTempDirectory("deals-vm-test").toFile()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        directory.deleteRecursively()
    }

    private fun steamDeal(index: Int) = Deal(
        id = "steam_$index",
        title = "Steam Game $index",
        thumbUrl = "",
        salePrice = 49.99 - index / 10.0,
        normalPrice = 99.99,
        // Descending order puts rank 45 well below the 25-row first page.
        savingsPercent = 80.0 - index * 0.5,
        store = StoreId.STEAM,
        identity = GameIdentity.steam(index),
        storeUrl = "https://store.steampowered.com/app/$index/",
    )

    /** 60 Steam rows plus one GOG row and one Epic giveaway, unless the test overrides a source. */
    private fun repository(
        steam: SteamSource = FakeSteam(deals = (1..60).map(::steamDeal)),
        gog: com.discounthunter.android.data.source.GogSource =
            FakeGog(deals = listOf(gogProduct("gog_one", "Gog Game"))),
        epic: EpicSource = FakeEpic(listOf(epicGiveaway("free_game", "Free Game"))),
    ) = DealRepository(
        steam = steam,
        gog = gog,
        epic = epic,
        snapshots = SnapshotStore(directory, dispatcher),
    )

    private suspend fun TestScope.createDealsViewModel(
        saved: List<WishlistEntry> = emptyList(),
        steam: SteamSource = FakeSteam(deals = (1..60).map(::steamDeal)),
        gog: com.discounthunter.android.data.source.GogSource =
            FakeGog(deals = listOf(gogProduct("gog_one", "Gog Game"))),
        epic: EpicSource = FakeEpic(listOf(epicGiveaway("free_game", "Free Game"))),
        settings: SettingsRepository = SettingsRepository(MemoryDataStore()),
        /** One captured date for the VM *and* the assertions, so midnight cannot split them. */
        today: LocalDate = LocalDate.now(),
    ): DealsViewModel {
        val wishlist = WishlistRepository(settings, this)
        settings.setWishlist(saved)
        wishlist.loadOnce()
        return DealsViewModel(
            repository = repository(steam = steam, gog = gog, epic = epic),
            settingsRepository = settings,
            wishlistRepository = wishlist,
            region = DeviceRegion.from("US"),
            clock = { today },
        )
    }

    /** Blocks Steam's feed until released, so a date switch can be observed mid-load. */
    private class GatedSteam(private val delegate: SteamSource) : SteamSource by delegate {
        var gate: CompletableDeferred<Unit> = CompletableDeferred<Unit>().also { it.complete(Unit) }

        override suspend fun fetchDeals(limit: Int, country: String): Outcome<List<Deal>> {
            gate.await()
            return delegate.fetchDeals(limit, country)
        }

        // DealRepository calls fetchDealsDetailed. Interface delegation would otherwise forward
        // that call straight to the delegate and bypass the gate completely.
        override suspend fun fetchDealsDetailed(
            limit: Int,
            country: String,
            currencyCode: String,
        ): StoreFetch<List<Deal>> {
            gate.await()
            return delegate.fetchDealsDetailed(limit, country, currencyCode)
        }
    }

    private suspend fun TestScope.settledState(vm: DealsViewModel): DealsUiState {
        var latest = DealsUiState()
        val job = launch { vm.uiState.collect { latest = it } }
        runCurrent()
        advanceUntilIdle()
        job.cancel()
        return latest
    }

    @Test
    fun `a wishlisted deal below the first page is still in the full feed`() = runTest(dispatcher) {
        val deep = steamDeal(45)
        val vm = createDealsViewModel(listOf(WishlistEntry.fromDeal(deep, 1_700_000_000_000L)))

        val state = settledState(vm)

        assertEquals("the whole feed was fetched, not the display limit", 62, state.totalFetched)
        assertEquals(25, state.deals.size)
        assertTrue(
            "a rank-45 deal can only be promoted into view if the full feed actually loaded it",
            state.deals.any { it.id == deep.id },
        )
        assertTrue(
            "the saved-on-sale flag is derived from the complete feed, not the visible page",
            state.savedOnSale,
        )
    }

    @Test
    fun `the snapshot is written from the complete feed`() = runTest(dispatcher) {
        val today = LocalDate.now()
        val vm = createDealsViewModel(today = today)

        settledState(vm)

        assertEquals(
            62,
            repository().loadSnapshot(today, "US")?.size
                ?: error("today's snapshot was not written"),
        )
    }

    @Test
    fun `toggling a store off and back on needs no refresh`() = runTest(dispatcher) {
        val vm = createDealsViewModel()
        val initial = settledState(vm)
        assertEquals(62, initial.totalMatching)
        assertFalse(initial.isFiltered)

        vm.toggleStore(StoreId.STEAM)
        val withoutSteam = settledState(vm)
        assertFalse("the store's rows are hidden immediately", withoutSteam.deals.any { it.store == StoreId.STEAM })
        assertTrue(withoutSteam.isFiltered)

        // No refresh() call between the two states: the same in-memory feed is re-filtered.
        vm.toggleStore(StoreId.STEAM)
        val restored = settledState(vm)

        assertEquals(62, restored.totalMatching)
        assertTrue(restored.deals.any { it.store == StoreId.STEAM })
        assertFalse(restored.isFiltered)
    }

    @Test
    fun `a settings store change is adopted after a Deals toggle`() = runTest(dispatcher) {
        val today = LocalDate.now()
        val settings = SettingsRepository(MemoryDataStore())
        val vm = createDealsViewModel(settings = settings, today = today)

        assertEquals(StoreId.MAJOR.toSet(), settledState(vm).enabledStores)

        vm.toggleStore(StoreId.STEAM)
        val afterToggle = settledState(vm)
        assertEquals(setOf(StoreId.EPIC, StoreId.GOG), afterToggle.enabledStores)

        // The echo of our own write must be ignored, not treated as an external change.
        assertEquals(setOf(StoreId.EPIC, StoreId.GOG), settings.settings.first().enabledStores)

        // A genuine change made on the Settings screen must reach Deals even after the toggle.
        settings.setEnabledStores(setOf(StoreId.GOG))
        val afterSettings = settledState(vm)

        assertEquals(setOf(StoreId.GOG), afterSettings.enabledStores)
        assertTrue(afterSettings.deals.isNotEmpty())
        assertTrue(afterSettings.deals.all { it.store == StoreId.GOG })
    }

    @Test
    fun `the last enabled store cannot be deselected`() = runTest(dispatcher) {
        val settings = SettingsRepository(MemoryDataStore())
        val vm = createDealsViewModel(settings = settings)

        vm.toggleStore(StoreId.STEAM)
        vm.toggleStore(StoreId.EPIC)
        val before = settledState(vm)
        assertEquals(setOf(StoreId.GOG), before.enabledStores)

        vm.toggleStore(StoreId.GOG)
        val after = settledState(vm)

        assertEquals("one store must remain selectable", setOf(StoreId.GOG), after.enabledStores)
        assertEquals(
            "memory and persisted settings must agree",
            setOf(StoreId.GOG),
            settings.settings.first().enabledStores,
        )
    }

    @Test
    fun `changing the date drops the previous day's deals while the new day loads`() = runTest(dispatcher) {
        val today = LocalDate.now()
        val steam = GatedSteam(FakeSteam(deals = (1..3).map(::steamDeal)))
        val vm = createDealsViewModel(steam = steam, today = today)

        var latest = DealsUiState()
        val job = launch { vm.uiState.collect { latest = it } }
        runCurrent()
        advanceUntilIdle()
        assertEquals(5, latest.totalFetched) // 3 Steam + 1 GOG + 1 Epic
        assertEquals(today, latest.selectedDate)

        val gate = CompletableDeferred<Unit>()
        steam.gate = gate
        vm.selectDate(today.minusDays(1))
        runCurrent()

        assertTrue(latest.isLoading)
        assertEquals(today.minusDays(1), latest.selectedDate)
        assertTrue("the old day's cards must not linger under the new date", latest.deals.isEmpty())
        assertEquals(0, latest.totalFetched)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(5, latest.totalFetched)
        assertTrue(latest.deals.isNotEmpty())
        job.cancel()
    }

    @Test
    fun `giveaway markers are computed even when the live feed is empty`() = runTest(dispatcher) {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val giveaway = epicGiveaway("today_free", "Today Free").copy(
            startMillis = today.atStartOfDay(zone).toInstant().toEpochMilli(),
            endMillis = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
        var calls = 0
        val epic = object : EpicSource {
            override suspend fun fetchFreeGames(country: String): Outcome<List<EpicGiveaway>> {
                // First call fills the feed (empty); the second fills the calendar markers.
                calls++
                return Outcome.Success(if (calls == 1) emptyList() else listOf(giveaway))
            }

            override fun pageUrl(identity: GameIdentity) =
                "https://store.epicgames.com/en-US/p/${identity.id}"
        }
        val vm = createDealsViewModel(
            steam = FakeSteam(deals = emptyList()),
            gog = FakeGog(deals = emptyList()),
            epic = epic,
            today = today,
        )

        val state = settledState(vm)

        assertEquals("the feed really was empty", 0, state.totalFetched)
        assertTrue(
            "calendar markers come from the schedule, not from a non-empty feed",
            state.days.any { it.date == today && it.hasGiveaway },
        )
    }

    @Test
    fun `a deal without an identity still opens a reference`() = runTest(dispatcher) {
        val vm = createDealsViewModel()
        val fromUrl = Deal(
            id = "raw_1",
            title = "Mystery Game",
            thumbUrl = "",
            salePrice = 5.0,
            normalPrice = 10.0,
            savingsPercent = 50.0,
            store = StoreId.STEAM,
            identity = null,
            storeUrl = "https://store.steampowered.com/app/4242/",
        )

        val reference = requireNotNull(vm.referenceFor(fromUrl))
        assertEquals(StoreId.STEAM, reference.identity.store)
        assertEquals("4242", reference.identity.id)
        assertEquals(fromUrl.storeUrl, reference.originUrl)

        val unparseable = fromUrl.copy(id = "raw_2", storeUrl = "https://example.invalid/deal")
        assertEquals("raw_2", vm.referenceFor(unparseable)?.identity?.id)
    }

    @Test
    fun `a full-price wishlisted deal is not marked on sale`() = runTest(dispatcher) {
        val fullPrice = Deal(
            id = "steam_full",
            title = "Full Price Game",
            thumbUrl = "",
            salePrice = 19.99,
            normalPrice = 19.99,
            savingsPercent = 0.0,
            store = StoreId.STEAM,
            identity = GameIdentity.steam(999),
            storeUrl = "https://store.steampowered.com/app/999/",
        )
        val vm = createDealsViewModel(
            saved = listOf(WishlistEntry.fromDeal(fullPrice, 1_700_000_000_000L)),
            steam = FakeSteam(deals = listOf(fullPrice, steamDeal(1), steamDeal(2))),
        )

        val state = settledState(vm)

        assertEquals(1, state.wishlistCount)
        assertTrue(state.deals.any { it.id == fullPrice.id })
        assertFalse("saving a game at full price is not a saved-on-sale deal", state.savedOnSale)
    }

    @Test
    fun `the strip and isToday use the same snapshot of today`() = runTest(dispatcher) {
        val today = LocalDate.of(2026, 11, 29)
        val vm = createDealsViewModel(today = today)

        val state = settledState(vm)
        assertEquals(today, state.today)
        assertTrue(state.isToday)
        assertEquals(1, state.days.count { it.isToday })
        assertEquals(today, state.days.first { it.isToday }.date)

        vm.selectDate(today.minusDays(1))
        val other = settledState(vm)
        assertFalse(other.isToday)
        assertEquals(today, other.today)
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
}
