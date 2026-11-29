package com.discounthunter.android.ui.deals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.DealFilter
import com.discounthunter.android.core.model.DiscountFilter
import com.discounthunter.android.core.model.FxRates
import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.core.model.GameReference
import com.discounthunter.android.core.model.SortOrder
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.diagnostics.AppLog
import com.discounthunter.android.data.repo.DealRepository
import com.discounthunter.android.data.settings.AppSettings
import com.discounthunter.android.data.settings.DeviceRegion
import com.discounthunter.android.data.settings.SettingsRepository
import com.discounthunter.android.data.wishlist.WishlistRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** One cell in the day strip. */
data class DayChip(
    val date: LocalDate,
    val isToday: Boolean,
    /** True when a giveaway starts or ends on this day. */
    val hasGiveaway: Boolean,
    val isSelected: Boolean,
)

/** Everything the deals screen renders. */
data class DealsUiState(
    val days: List<DayChip> = emptyList(),
    /** The single "now" snapshot used for both the strip and [isToday] (no midnight split). */
    val today: LocalDate = LocalDate.now(),
    val selectedDate: LocalDate = LocalDate.now(),
    val deals: List<Deal> = emptyList(),
    val totalMatching: Int = 0,
    /** Deals loaded for the selected day, before any filter is applied. */
    val totalFetched: Int = 0,
    val isLoading: Boolean = false,
    /** True when the visible list came from disk rather than the network. */
    val isFromSnapshot: Boolean = false,
    val notice: String? = null,
    val error: String? = null,
    val enabledStores: Set<StoreId> = StoreId.MAJOR.toSet(),
    val discountFilter: DiscountFilter = DiscountFilter.ALL,
    val sortOrder: SortOrder = SortOrder.BIGGEST_DISCOUNT,
    val titleQuery: String = "",
    val shownCount: Int = 0,
    val currencySymbol: String = "$",
    /** The device region's currency code. A display hint; store prices are never converted. */
    val currencyCode: String = "USD",
    /** Today's rates; null until loaded. Shared app-wide via the container. */
    val fxRates: FxRates? = null,
    val wishlistCount: Int = 0,
    /** True only when a *discounted or free* game in the loaded feed is on the wishlist. */
    val savedOnSale: Boolean = false,
) {
    val canLoadMore: Boolean get() = shownCount < totalMatching

    val isFiltered: Boolean
        get() = titleQuery.isNotBlank() ||
            discountFilter != DiscountFilter.ALL ||
            enabledStores != StoreId.MAJOR.toSet()

    val isToday: Boolean get() = selectedDate == today

    /** The line under the app bar: how many deals matched, and where they came from. */
    val summary: String
        get() = when {
            isLoading && totalMatching == 0 -> "Loading deals…"
            totalMatching == 0 -> ""
            isFiltered -> "$totalMatching of $totalFetched deals match" +
                if (shownCount < totalMatching) " · showing $shownCount" else ""
            isFromSnapshot -> "$totalMatching deals · saved snapshot"
            totalMatching == 1 -> "1 deal · free games on top"
            else -> "$totalMatching deals · free games on top"
        }
}

/**
 * The front page: the day strip, filters, and the merged deal feed.
 *
 * ## How the list is built
 *
 * The full feed for the selected day lives in [rawDeals]; what the screen shows is
 * `DealFilter.apply(...)` over that list, re-derived whenever the feed, the wishlist or any filter
 * changes. Filtering and sorting therefore always operate on the underlying data rather than
 * re-ordering whatever happens to be visible, and because the input is already in memory, changing
 * a filter never triggers a network request.
 *
 * ## Load lifecycle
 *
 * Selecting a date or pressing refresh cancels the previous load and starts a new one. The
 * repository work is cancellable at every suspend point, so a slow response for yesterday can never
 * land on top of today's results.
 */
class DealsViewModel(
    private val repository: DealRepository,
    private val settingsRepository: SettingsRepository,
    private val wishlistRepository: WishlistRepository,
    /** Shared app-wide so the feed and the detail page convert one price identically. */
    private val fxRates: FxRates? = null,
    /** The process-wide region derived from the device locale; never a user setting. */
    private val region: DeviceRegion = DeviceRegion.from("US"),
    /**
     * Injectable "today" so tests can pin one date for the VM and their assertions. Production uses
     * the wall clock; everything date-related in this ViewModel goes through it.
     */
    private val clock: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    private companion object {
        const val PAST_DAYS = 14L
        const val FUTURE_DAYS = 15L
        const val PAGE_SIZE = 25
        const val STATE_TIMEOUT_MILLIS = 5_000L
    }

    private val selectedDate = MutableStateFlow(clock())
    private val filters = MutableStateFlow(Filters())
    private val rawDeals = MutableStateFlow<List<Deal>>(emptyList())
    private val loadState = MutableStateFlow(LoadState())
    private val shownCount = MutableStateFlow(PAGE_SIZE)
    private val giveawayDays = MutableStateFlow<Set<LocalDate>>(emptySet())

    private var loadJob: Job? = null
    /** Date whose feed (if any) is currently in [rawDeals]; used to drop stale rows on a date switch. */
    private var lastLoadedDate: LocalDate? = null

    private data class Filters(
        val enabledStores: Set<StoreId> = StoreId.MAJOR.toSet(),
        val discount: DiscountFilter = DiscountFilter.ALL,
        val sort: SortOrder = SortOrder.BIGGEST_DISCOUNT,
        val titleQuery: String = "",
    )

    private data class LoadState(
        val inProgress: Boolean = false,
        val isFromSnapshot: Boolean = false,
        val notice: String? = null,
        val error: String? = null,
    )

    private val content = combine(
        rawDeals,
        filters,
        shownCount,
        wishlistRepository.entries,
        settingsRepository.settings,
    ) { deals, activeFilters, shown, wishlist, currentSettings ->
        Content(
            filtered = DealFilter.apply(
                deals = deals,
                enabledStores = activeFilters.enabledStores,
                discount = activeFilters.discount,
                titleQuery = activeFilters.titleQuery,
                sort = activeFilters.sort,
                isWishlisted = { wishlistRepository.matches(it.wishlistKey, it.titleKey) },
            ),
            rawCount = deals.size,
            shown = shown,
            wishlistSize = wishlist.size,
            // "On sale" excludes a full-price row: saving a game at its normal price is not a sale.
            savedOnSale = deals.any { deal ->
                (deal.isFree || deal.savingsPercent > 0.0) &&
                    wishlistRepository.matches(deal.wishlistKey, deal.titleKey)
            },
            settings = currentSettings,
        )
    }

    private data class Content(
        val filtered: List<Deal>,
        val rawCount: Int,
        val shown: Int,
        val wishlistSize: Int,
        val savedOnSale: Boolean,
        val settings: AppSettings,
    )

    private val chrome = combine(
        loadState,
        selectedDate,
        filters,
        giveawayDays,
    ) { state, date, activeFilters, marked ->
        Chrome(state, date, activeFilters, marked)
    }

    private data class Chrome(
        val state: LoadState,
        val date: LocalDate,
        val filters: Filters,
        val markedDays: Set<LocalDate>,
    )

    val uiState: StateFlow<DealsUiState> = combine(content, chrome) { body, chromeState ->
        // One snapshot per emission: the strip and `isToday` must never disagree at midnight.
        val today = clock()
        DealsUiState(
            today = today,
            days = buildDayStrip(chromeState.date, chromeState.markedDays, today),
            selectedDate = chromeState.date,
            deals = body.filtered.take(body.shown),
            totalMatching = body.filtered.size,
            totalFetched = body.rawCount,
            isLoading = chromeState.state.inProgress,
            isFromSnapshot = chromeState.state.isFromSnapshot,
            notice = chromeState.state.notice,
            error = chromeState.state.error,
            enabledStores = chromeState.filters.enabledStores,
            discountFilter = chromeState.filters.discount,
            sortOrder = chromeState.filters.sort,
            titleQuery = chromeState.filters.titleQuery,
            shownCount = body.shown.coerceAtMost(body.filtered.size),
            currencySymbol = region.symbol,
            currencyCode = region.currencyCode,
            fxRates = fxRates,
            wishlistCount = body.wishlistSize,
            savedOnSale = body.savedOnSale,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STATE_TIMEOUT_MILLIS),
        initialValue = DealsUiState(
            today = selectedDate.value,
            selectedDate = selectedDate.value,
        ),
    )

    /** The last store selection this ViewModel wrote (or adopted); settings echoes are ignored. */
    private var lastWrittenStores: Set<StoreId> = StoreId.MAJOR.toSet()

    init {
        settingsRepository.settings
            .onEach { current ->
                // Converged-value check: ignore only the echo of the value we last wrote ourselves,
                // and adopt a genuine change made on the Settings screen. A permanent "override
                // active" flag used to freeze Deals at the first toggle forever.
                val incoming = current.enabledStores
                if (incoming == lastWrittenStores) return@onEach
                lastWrittenStores = incoming
                filters.value = filters.value.copy(enabledStores = incoming)
            }
            .launchIn(viewModelScope)

        load()
    }

    // ------------------------------------------------------------------ actions

    /** Refreshes the feed for the selected day. */
    fun refresh() {
        load()
    }

    fun selectDate(date: LocalDate) {
        if (selectedDate.value == date) return
        selectedDate.value = date
        load()
    }

    fun goToToday() = selectDate(clock())

    fun shiftDays(days: Long) {
        val target = selectedDate.value.plusDays(days)
        if (target in stripRange()) selectDate(target)
    }

    fun toggleStore(store: StoreId) {
        val current = filters.value.enabledStores
        // Keep one store selected, matching the Settings screen (which also refuses to persist an
        // empty selection). Otherwise memory would say "no stores" while disk says MAJOR.
        val next = when {
            store !in current -> current + store
            current.size == 1 -> return
            else -> current - store
        }
        lastWrittenStores = next
        filters.value = filters.value.copy(enabledStores = next)
        resetPaging()
        viewModelScope.launch { settingsRepository.setEnabledStores(next) }
    }

    fun setDiscountFilter(filter: DiscountFilter) {
        if (filters.value.discount == filter) return
        filters.value = filters.value.copy(discount = filter)
        resetPaging()
    }

    fun setSortOrder(order: SortOrder) {
        if (filters.value.sort == order) return
        filters.value = filters.value.copy(sort = order)
        resetPaging()
    }

    fun setTitleQuery(query: String) {
        val clean = query.trim()
        if (filters.value.titleQuery == clean) return
        filters.value = filters.value.copy(titleQuery = clean)
        resetPaging()
    }

    /** Clears the discount, sort and title filters, keeping the store selection. */
    fun resetFilters() {
        filters.value = Filters(enabledStores = filters.value.enabledStores)
        resetPaging()
    }

    fun loadMore() {
        shownCount.value = (shownCount.value + PAGE_SIZE).coerceAtMost(uiState.value.totalMatching)
    }

    fun toggleWishlist(entry: WishlistEntry) {
        viewModelScope.launch { wishlistRepository.toggle(entry) }
    }

    /**
     * The reference used to open a deal's detail page.
     *
     * Built from the store-native id, not the display title, so the detail screen always knows
     * *which* game it is about. A few feeds publish no id: those still get a usable reference from
     * the store URL, then the stable deal id, so a tap is never a no-op.
     */
    fun referenceFor(deal: Deal): GameReference? {
        val identity = deal.identity?.takeIf { it.isUsable }
            ?: GameIdentity.fromUrl(deal.storeUrl)
            ?: GameIdentity(deal.store, deal.id.ifBlank { deal.titleKey })
        return GameReference(
            identity = identity,
            title = deal.title,
            thumbUrl = deal.thumbUrl,
            originUrl = deal.storeUrl,
        )
    }

    fun entryFor(deal: Deal): WishlistEntry = WishlistEntry.fromDeal(deal, System.currentTimeMillis())

    // ------------------------------------------------------------------ loading

    private fun load() {
        // One load at a time: a superseded load is cancelled, never raced against the new one.
        loadJob?.cancel()
        val date = selectedDate.value
        if (date != lastLoadedDate) {
            // Never show yesterday's cards under today's date: drop the old feed before loading.
            rawDeals.value = emptyList()
            lastLoadedDate = date
        }
        // Update the chrome synchronously too: no frame should show the old date's notice/snapshot
        // badge alongside the newly cleared feed.
        loadState.value = LoadState(inProgress = true)
        shownCount.value = PAGE_SIZE

        loadJob = viewModelScope.launch {
            val today = clock()

            try {
                when {
                    // A future day: only Epic schedules ahead, and only giveaways.
                    date.isAfter(today) -> loadFuture(date)

                    // A past day: prefer the stored snapshot so history stays browsable.
                    date.isBefore(today) -> {
                        val snapshot = repository.loadSnapshot(date, region.country)
                        if (snapshot != null) {
                            rawDeals.value = snapshot
                            loadState.value = LoadState(
                                isFromSnapshot = true,
                                notice = "Showing the snapshot saved for $date. Live deals refresh daily.",
                            )
                        } else {
                            loadLive(date, today, missingSnapshotFor = date)
                        }
                    }

                    else -> loadLive(date, today, missingSnapshotFor = null)
                }
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                AppLog.e("Deals load failed for $date in region ${region.country}", error)
                rawDeals.value = emptyList()
                loadState.value = LoadState(
                    error = "Could not load deals (${error.message ?: "unknown error"}). " +
                        "Check your connection and try again.",
                )
            }
        }
    }

    private suspend fun loadFuture(date: LocalDate) {
        val deals = repository.giveawaysForDate(date, region.country)
        rawDeals.value = deals
        loadState.value = LoadState(
            notice = if (deals.isEmpty()) {
                "No giveaways are known to start or end on $date. Check Today for everything live."
            } else {
                "${deals.size} scheduled giveaway${if (deals.size == 1) "" else "s"} around $date. " +
                    "Store-wide sales refresh daily."
            },
        )
    }

    private suspend fun loadLive(
        date: LocalDate,
        today: LocalDate,
        missingSnapshotFor: LocalDate?,
    ) {
        // The full feed is deliberately independent of the store toggles and of the display-only
        // dealLimit preference. Filtering happens client-side in `content`, so toggling a store
        // back on is instant and a deep-ranked wishlisted deal is never truncated away.
        val feed = repository.refreshAllDeals(
            country = region.country,
            stores = StoreId.MAJOR.toSet(),
        )

        rawDeals.value = feed.deals
        loadState.value = LoadState(
            error = if (feed.isEmpty) feed.warnings.firstOrNull() else null,
            notice = when {
                feed.isEmpty -> null
                missingSnapshotFor != null ->
                    "No snapshot was saved for $missingSnapshotFor, so today's live deals are shown. " +
                        feed.warnings.joinToString(" ").ifBlank { "" }
                feed.warnings.isNotEmpty() -> feed.warnings.joinToString(" ")
                else -> null
            },
        )

        if (date == today && feed.deals.isNotEmpty()) {
            repository.saveSnapshot(date, feed.deals, region.country)
        }
        if (date == today) refreshGiveawayDays(today)
    }

    /**
     * Calendar markers come from Epic's schedule, not from the deals feed: an empty feed (all stores
     * down) still has giveaway days worth showing. Cancellation is rethrown so a superseded load
     * unwinds; only genuine marker failures are swallowed.
     */
    private suspend fun refreshGiveawayDays(today: LocalDate) {
        try {
            giveawayDays.value = repository.giveawayDays(
                from = today.minusDays(PAST_DAYS),
                to = today.plusDays(FUTURE_DAYS),
                country = region.country,
                zone = ZoneId.systemDefault(),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Calendar markers are cosmetic; a failure here must never disturb the feed.
        }
    }

    // ------------------------------------------------------------------ strip

    private fun stripRange(): ClosedRange<LocalDate> {
        val today = clock()
        return today.minusDays(PAST_DAYS)..today.plusDays(FUTURE_DAYS)
    }

    private fun buildDayStrip(
        selected: LocalDate,
        marked: Set<LocalDate>,
        today: LocalDate,
    ): List<DayChip> {
        val start = today.minusDays(PAST_DAYS)
        val total = (PAST_DAYS + FUTURE_DAYS + 1).toInt()
        return (0 until total).map { offset ->
            val date = start.plusDays(offset.toLong())
            DayChip(
                date = date,
                isToday = date == today,
                hasGiveaway = date in marked,
                isSelected = date == selected,
            )
        }
    }

    private fun resetPaging() {
        shownCount.value = PAGE_SIZE
    }
}
