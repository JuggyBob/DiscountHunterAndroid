package com.discounthunter.android.data.repo

import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.DealFeed
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.data.cache.SnapshotStore
import com.discounthunter.android.data.net.Outcome
import com.discounthunter.android.data.net.valueOrNull
import com.discounthunter.android.data.settings.DeviceRegion
import com.discounthunter.android.data.source.EpicSource
import com.discounthunter.android.data.source.GogSource
import com.discounthunter.android.data.source.SteamSource
import com.discounthunter.android.data.source.StoreFetch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * The front page's data source: one merged feed across Steam, Epic and GOG, plus the giveaway
 * schedule that drives the calendar.
 *
 * Every store is fetched independently and concurrently. A store that fails contributes a warning
 * instead of failing the refresh, so one outage degrades the feed rather than emptying it.
 */
class DealRepository(
    private val steam: SteamSource,
    private val gog: GogSource,
    private val epic: EpicSource,
    private val snapshots: SnapshotStore,
) {

    /**
     * Refreshes the complete merged feed: every page from every requested store.
     *
     * This is the Deals tab's feed. Unlike [refreshFeed] it is never capped by the display
     * preference, so a discounted game at rank 45 or 55 is present in the underlying list and can
     * be shown by a filter or by paging. Store toggles stay a *client-side* concern
     * (`DealFilter.apply`), meaning enabling a store again needs no network round trip.
     *
     * The store services treat a limit above their own page size as "paginate everything"; the
     * dedupe and partial-failure warnings are the same ones [refreshFeed] uses.
     *
     * @param country Steam's region, derived from the device locale (`DeviceRegion`).
     * @param stores the stores to query; defaults to every major storefront.
     */
    suspend fun refreshAllDeals(
        country: String,
        stores: Set<StoreId> = StoreId.MAJOR.toSet(),
    ): DealFeed = refreshFeed(country = country, limit = ALL_DEALS_LIMIT, stores = stores)

    /**
     * Refreshes the merged feed, capped at [limit] items per store.
     *
     * @param country Steam's region, derived from the device locale (`DeviceRegion`).
     * @param stores the stores the user has enabled; disabled stores are not queried at all.
     */
    suspend fun refreshFeed(
        country: String,
        limit: Int,
        stores: Set<StoreId>,
    ): DealFeed = supervisorScope {
        val warnings = mutableListOf<String>()
        val currencyCode = currencyCodeFor(country)

        val epicDeferred = if (StoreId.EPIC in stores) {
            // Epic is region-scoped too; the same feed must not mix countries in one cache entry.
            async { epic.fetchFreeGames(country) }
        } else {
            null
        }
        val steamDeferred = if (StoreId.STEAM in stores) {
            async { steam.fetchDealsDetailed(limit, country, currencyCode) }
        } else {
            null
        }
        val gogDeferred = if (StoreId.GOG in stores) {
            // GOG is global: no country or device currency is scoped into this call.
            async { gog.fetchDeals(limit) }
        } else {
            null
        }

        val giveaways = epicDeferred?.awaitSafely { error: Exception -> networkFailure(error) }
            .reportFailure(warnings, "Epic giveaways")
            ?.valueOrNull()
            .orEmpty()

        val steamFetch = steamDeferred?.awaitSafely { error: Exception ->
            StoreFetch<List<Deal>>(networkFailure(error))
        }
        // A partial failure (featured loaded, specials did not) is still a Success with rows, so
        // reportFailure alone cannot see it. The source's note is the only honest signal that the
        // feed is shorter than it should be.
        warnings += steamFetch?.warnings.orEmpty()
        val steamDeals = steamFetch?.outcome
            .reportFailure(warnings, "Steam deals")
            ?.valueOrNull()
            .orEmpty()

        val gogDeals = gogDeferred?.awaitSafely { error: Exception -> networkFailure(error) }
            .reportFailure(warnings, "GOG deals")
            ?.valueOrNull()
            ?.map { gog.toDeal(it) }
            .orEmpty()

        // Free Epic giveaways lead the list, exactly as on the desktop build.
        val merged = ArrayList<Deal>(giveaways.size + steamDeals.size + gogDeals.size)
        merged += giveaways.mapNotNull { it.toDeal() }
        merged += steamDeals
        merged += gogDeals

        if (merged.isEmpty() && warnings.isEmpty()) {
            warnings += "No deals could be loaded. Check your connection and pull to refresh."
        }

        DealFeed(dedupe(merged), warnings)
    }

    /** Giveaways touching [date] — used by future calendar days. */
    suspend fun giveawaysForDate(
        date: LocalDate,
        country: String = DEFAULT_COUNTRY,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Deal> = dedupe(
            epic.fetchFreeGames(country).valueOrNull().orEmpty()
                .filter { giveaway ->
                    val start = giveaway.startMillis.toLocalDate(zone)
                    val end = giveaway.endMillis.toLocalDate(zone)
                    !date.isBefore(start) && !date.isAfter(end)
                }
                .mapNotNull { it.toDeal() },
        )

    /**
     * The days within [from]..[to] that a giveaway covers, for the calendar markers.
     *
     * Returns the set of days rather than per-day lists so the caller renders the strip without
     * any further bookkeeping.
     */
    suspend fun giveawayDays(
        from: LocalDate,
        to: LocalDate,
        country: String = DEFAULT_COUNTRY,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Set<LocalDate> {
        val days = mutableSetOf<LocalDate>()
        for (giveaway in epic.fetchFreeGames(country).valueOrNull().orEmpty()) {
            val start = giveaway.startMillis.toLocalDate(zone)
            val end = giveaway.endMillis.toLocalDate(zone)

            // Clip to the requested window. Clipping the *start* alone would run the marker past the
            // giveaway's real end, marking days that have nothing free on them.
            var day = if (start.isBefore(from)) from else start
            val lastDay = if (end.isAfter(to)) to else end

            // A giveaway never spans more than a couple of weeks; the guard keeps this bounded even
            // if a feed entry carries a wildly wrong date.
            var guard = 0
            while (!day.isAfter(lastDay) && guard++ < MAX_MARKED_DAYS_PER_GIVEAWAY) {
                days += day
                day = day.plusDays(1)
            }
        }
        return days
    }

    suspend fun loadSnapshot(date: LocalDate, country: String): List<Deal>? =
        snapshots.load(date, country)

    suspend fun saveSnapshot(date: LocalDate, deals: List<Deal>, country: String) {
        snapshots.save(date, deals, country)
        snapshots.prune()
    }

    /**
     * Removes duplicates without merging distinct products.
     *
     * The desktop build keyed on `(store, lowercased title, rounded price)`, which collapsed two
     * different editions that happen to share a title and price. Here a duplicate is the same
     * store-native id — the only reliable notion of "the same deal".
     *
     * Ranking never compares amounts from different currencies: a GOG dollar row is not "cheaper"
     * than a Steam row for the selected region just because its number is smaller. Unknown prices
     * (NaN) always rank last, so a price-less row cannot masquerade as a bargain.
     */
    private fun dedupe(deals: List<Deal>): List<Deal> {
        val seen = HashSet<String>(deals.size)
        val unique = deals.filter { seen.add(it.id) }

        return unique.sortedWith(
            compareBy<Deal> {
                when {
                    !it.hasKnownPrice -> 2
                    it.isFree -> 0
                    else -> 1
                }
            }
                .thenByDescending { it.savingsPercent }
                // Currency is a higher-order key: amounts are only ever compared *within* one
                // currency group, never against a number quoted in another currency.
                .thenBy { it.currencyCode.uppercase(Locale.ROOT) }
                .thenBy { it.salePrice }
                .thenBy { it.id },
        )
    }

    /**
     * Awaits one store's fetch, turning an unexpected throw into a Failure outcome.
     *
     * Cancellation is rethrown: a superseded refresh must unwind rather than be swallowed. This
     * deliberately does **not** append a warning — [reportFailure] is the single reporting point,
     * so a throw and a returned Failure produce exactly one warning each, never two.
     */
    private suspend fun <T> Deferred<T>.awaitSafely(onError: (Exception) -> T): T = try {
        await()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        onError(error)
    }

    /** The canonical shape of a store that failed loudly instead of returning a Failure. */
    private fun networkFailure(error: Exception): Outcome.Failure =
        Outcome.Failure(Outcome.Reason.NETWORK, error.message ?: "unknown error")

    /**
     * Surfaces a store that answered with a failure.
     *
     * A store returning `Failure` rather than throwing still means the user is seeing an incomplete
     * feed, and the desktop build swallowed that silently — the page just looked sparser with no
     * explanation. Recording it here is what lets the UI say "Steam is unreachable".
     */
    private fun <T> Outcome<T>?.reportFailure(
        warnings: MutableList<String>,
        label: String,
    ): Outcome<T>? {
        if (this is Outcome.Failure) {
            warnings += "$label unavailable: $message"
        }
        return this
    }

    /**
     * Display-only currency hint for the region the request is for.
     *
     * Delegates to the app's canonical country mapping so the code cannot drift from the one used
     * everywhere else. It is never used to convert or relabel a price: GOG keeps its own quoted
     * currency, and a blank code stays a bare amount.
     */
    private fun currencyCodeFor(country: String): String = DeviceRegion.from(country).currencyCode

    private fun Long.toLocalDate(zone: ZoneId): LocalDate =
        java.time.Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

    companion object {
        /** Upper bound on days one giveaway may mark, so a bad feed entry cannot run away. */
        const val MAX_MARKED_DAYS_PER_GIVEAWAY = 60
        /** Only used by callers that do not have a region to forward. */
        const val DEFAULT_COUNTRY = "US"
        /**
         * Sentinel "no cap" limit. Store services paginate when they see a limit above their page
         * size; in-memory fakes simply return everything they hold.
         */
        const val ALL_DEALS_LIMIT = 10_000
    }
}
