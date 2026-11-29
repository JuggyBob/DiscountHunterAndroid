package com.discounthunter.android.ui.wishlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.FxRates
import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.core.model.GameReference
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.StoreOffer
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.core.text.TitleKey
import com.discounthunter.android.data.repo.DealRepository
import com.discounthunter.android.data.repo.GameDetailRepository
import com.discounthunter.android.data.settings.DeviceRegion
import com.discounthunter.android.data.wishlist.WishlistRepository
import com.discounthunter.android.data.wishlist.isDurableIdKey
import com.discounthunter.android.data.wishlist.normalizeAddedAt
import com.discounthunter.android.diagnostics.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Per-store request size for the wishlist's own feed.
 *
 * Deliberately larger than the front page's first page: a wishlisted game at a shallow discount can
 * sit below the Deals tab's cut-off, and the wishlist must still notice it. This is a fetch size,
 * not UI paging — the whole feed is published to the rows.
 */
internal const val WISHLIST_FEED_LIMIT = 60

/**
 * A real, store-quoted price for a saved game.
 *
 * Pure display data: no conversion, no borrowed currency symbol. [price] and [retailPrice] are the
 * amounts the store itself published; [retailPrice] is null when the store quoted no original.
 * [isOnSale] is derived from an actual discount — it is never "a quote happened to exist".
 */
data class PriceQuote(
    val price: Double,
    val retailPrice: Double?,
    val currencyCode: String,
    val store: StoreId,
    val isFree: Boolean,
    val isOnSale: Boolean,
)

/** Builds a quote from a live deal. A deal with no published amount is not a quote. */
internal fun priceQuoteFromDeal(deal: Deal): PriceQuote? {
    if (!deal.hasKnownPrice) return null
    val retail = deal.normalPrice.takeIf { it.isFinite() && it > 0 }
    return PriceQuote(
        price = deal.salePrice,
        retailPrice = retail,
        currencyCode = deal.currencyCode,
        store = deal.store,
        isFree = deal.isFree,
        isOnSale = quoteIsOnSale(deal.salePrice, retail, deal.savingsPercent, deal.isFree),
    )
}

/** Builds a quote from a detail-page offer, used when the game is absent from the deal feed. */
internal fun priceQuoteFromOffer(offer: StoreOffer): PriceQuote? {
    if (!offer.hasKnownPrice) return null
    val retail = offer.retailPrice.takeIf { it.isFinite() && it > 0 }
    return PriceQuote(
        price = offer.price,
        retailPrice = retail,
        currencyCode = offer.currencyCode,
        store = offer.store,
        isFree = offer.isFree,
        isOnSale = quoteIsOnSale(offer.price, retail, offer.savingsPercent, offer.isFree),
    )
}

/** A quote is a sale only when a real discount, a lower price or a free giveaway backs it up. */
private fun quoteIsOnSale(
    price: Double,
    retail: Double?,
    savingsPercent: Double,
    isFree: Boolean,
): Boolean = isFree ||
    (savingsPercent.isFinite() && savingsPercent > 0) ||
    (retail != null && price < retail - Deal.PRICE_EPSILON)

/** One saved game, enriched with a real price and whether it is discounted right now. */
data class WishlistRow(
    val entry: WishlistEntry,
    /** The best live deal for this game, kept for the "Get deal" hand-off. */
    val liveDeal: Deal?,
    /** The resolved store price, from the feed or from a detail lookup. Null means unavailable. */
    val priceQuote: PriceQuote? = null,
    /**
     * The store page behind [priceQuote]. When the quote came from a different store than the save,
     * "Get deal" must follow this URL rather than reopening the saved-store reference.
     */
    val quoteUrl: String = "",
) {
    /** A price alone is not a sale; the quote must carry an actual discount. */
    val isOnSale: Boolean get() = priceQuote?.isOnSale == true

    /**
     * The store this row is actually talking about.
     *
     * Normally the store the game was saved from, but when the only price/deal is on another store
     * the badges must follow it — otherwise a row could show a GOG tag next to Epic's price.
     */
    val shownStore: StoreId get() = priceQuote?.store ?: liveDeal?.store ?: entry.store

    /**
     * The offer "Get deal" should open.
     *
     * The feed path wins unchanged: [liveDeal] is already selected saved-store first. When there is
     * no live deal but the detail lookup found the game cheaper on another store, hand the quote's
     * own store/URL to the host instead of silently reopening the saved-store page.
     */
    val dealToOpen: Deal?
        get() = liveDeal ?: quoteDeal()

    private fun quoteDeal(): Deal? {
        val quote = priceQuote ?: return null
        if (quote.store == entry.store || quoteUrl.isBlank()) return null
        val retail = quote.retailPrice?.takeIf { it > quote.price + Deal.PRICE_EPSILON }
        val savings = if (retail != null && retail > 0) {
            ((retail - quote.price) / retail * 100).coerceIn(0.0, 100.0)
        } else if (quote.isFree) {
            100.0
        } else {
            0.0
        }
        return Deal(
            id = "quote_${entry.key.ifBlank { entry.titleKey }}_${quote.store.id}",
            title = entry.title,
            thumbUrl = entry.thumbUrl,
            salePrice = quote.price,
            normalPrice = retail ?: quote.price,
            savingsPercent = savings,
            store = quote.store,
            identity = null,
            storeUrl = quoteUrl,
            currencyCode = quote.currencyCode,
        )
    }

    /** "Added today" / "Added 3 days ago" / a date. */
    val addedLabel: String get() = addedLabelFor(entry.addedAt, System.currentTimeMillis())

    /** The reference used to open this game's detail page. */
    val reference: GameReference?
        get() = runCatching {
            GameIdentityFactory.from(entry)
        }.getOrNull()

}

/** One day, for the relative "Added …" label. */
private const val DAY_MILLIS = 24L * 60 * 60 * 1000

/**
 * Formats the added-date label against an injected clock.
 *
 * Keeping the clock as a parameter makes the timestamp edge cases testable on the JVM and keeps
 * future-clamped dates from producing a negative day count. The row property uses wall-clock time;
 * recomposition refreshes the label whenever the screen is redrawn.
 */
internal fun addedLabelFor(addedAt: Long, nowMillis: Long): String {
    val normalized = normalizeAddedAt(addedAt, nowMillis)
    if (normalized <= 0L) return ""
    val days = ((nowMillis - normalized) / DAY_MILLIS).toInt().coerceAtLeast(0)
    return when {
        days == 0 -> "Added today"
        days == 1 -> "Added yesterday"
        days < 30 -> "Added $days days ago"
        else -> "Added ${days / 30} month${if (days / 30 == 1) "" else "s"} ago"
    }
}

data class WishlistUiState(
    val rows: List<WishlistRow> = emptyList(),
    /**
     * This screen's own all-stores feed. It is neither filtered by the Deals tab's store toggles nor
     * shortened to the Deals tab's visible page, so a row can still show a discount from a store the
     * user hid over there.
     */
    val liveDeals: List<Deal> = emptyList(),
    /** Symbol for the device region. A display hint; store prices are never converted. */
    val currencySymbol: String = "$",
    /** The device region's currency code. Display only. */
    val currencyCode: String = "USD",
    /** Today's rates; null until loaded. */
    val fxRates: FxRates? = null,
    /** True once the first fetch has settled, even when it returned nothing. */
    val hasLoadedFeed: Boolean = false,
) {
    val isEmpty: Boolean get() = rows.isEmpty()

    val onSaleCount: Int get() = rows.count { it.isOnSale }

    val summary: String
        get() = when {
            rows.isEmpty() -> "Nothing saved yet"
            onSaleCount == 0 -> "${rows.size} saved · none on sale right now"
            onSaleCount == 1 -> "${rows.size} saved · 1 is on sale"
            else -> "${rows.size} saved · $onSaleCount are on sale"
        }
}

/**
 * The wishlist: everything the user saved, cross-referenced against its own live deal feed.
 *
 * ## Why this screen fetches for itself
 *
 * It used to be handed the Deals tab's visible list by the host. That list is filtered by the store
 * toggles, shortened to a page, and can be showing any date from the calendar strip — so a saved
 * game was quietly marked "not on sale" whenever its store was hidden or its row fell off the page.
 * Wishlist now asks [DealRepository] directly for the live (today-only) feed across every major
 * store with a generous per-store limit. Disabling a store on Deals can no longer affect it.
 *
 * The region is the process-wide value derived from the device locale, never a settings choice.
 */
class WishlistViewModel(
    private val wishlistRepository: WishlistRepository,
    private val dealsRepository: DealRepository,
    private val region: DeviceRegion,
    /** The detail repository's lightweight price-only lookup, for saved games missing from the feed. */
    private val detailRepository: GameDetailRepository,
    /** Shared app-wide so the wishlist converts one price identically to the feed. */
    private val fxRates: FxRates? = null,
) : ViewModel() {

    private companion object {
        const val STATE_TIMEOUT_MILLIS = 5_000L
        /** At most this many cross-store price lookups run at once, so one refresh stays bounded. */
        const val MAX_CONCURRENT_QUOTE_LOOKUPS = 4
    }

    private val liveDeals = MutableStateFlow<List<Deal>>(emptyList())
    private val feedLoaded = MutableStateFlow(false)
    /** Detail lookups for rows the feed did not cover, keyed by [quoteKey]. */
    private val liveQuotes = MutableStateFlow<Map<String, StoreOffer?>>(emptyMap())
    /** Serialises the feed-triggered and the entry-triggered resolution paths. */
    private val quoteMutex = Mutex()
    private var loadJob: Job? = null

    val uiState: StateFlow<WishlistUiState> = combine(
        wishlistRepository.entries,
        liveDeals,
        feedLoaded,
        liveQuotes,
    ) { entries, deals, loaded, quotes ->
        WishlistUiState(
            rows = entries.map { entry ->
                val deal = wishlistRepository.bestLiveDeal(entry, deals)
                val offer = quotes[quoteKey(entry)]
                WishlistRow(
                    entry = entry,
                    liveDeal = deal,
                    priceQuote = deal?.let(::priceQuoteFromDeal) ?: offer?.let(::priceQuoteFromOffer),
                    quoteUrl = deal?.storeUrl ?: offer?.url.orEmpty(),
                )
            },
            liveDeals = deals,
            currencySymbol = region.symbol,
            currencyCode = region.currencyCode,
            fxRates = fxRates,
            hasLoadedFeed = loaded,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STATE_TIMEOUT_MILLIS),
        initialValue = WishlistUiState(),
    )

    init {
        refresh()

        // A game can be saved long after the first refresh. Re-resolve prices whenever the set of
        // saved entries changes, so a newly saved row never stays stuck on "Price unavailable".
        // One sequential collector: `collect` suspends until each resolution finishes, so repeated
        // emissions cannot pile up unbounded parallel lookups. The key set filters out emissions
        // that rebuild the same wishlist without changing it.
        viewModelScope.launch {
            wishlistRepository.entries
                .map { saved -> saved.map(::quoteKey).toSet() }
                .distinctUntilChanged()
                .collect { resolvePriceQuotes() }
        }
    }

    /**
     * Fetches this screen's feed and then resolves a real price for every saved game the feed did
     * not cover. One load at a time, so a superseded refresh cannot race an older response into the
     * rows. Safe to call from pull-to-refresh — a failed lookup is retried on the next call.
     */
    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val feed = dealsRepository.refreshFeed(
                    country = region.country,
                    limit = WISHLIST_FEED_LIMIT,
                    stores = StoreId.MAJOR.toSet(),
                )
                liveDeals.value = feed.deals
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                AppLog.e("Wishlist feed load failed in region ${region.country}", error)
                // Keep the last good list: a transient outage must not make a sale look absent.
            } finally {
                feedLoaded.value = true
            }
            resolvePriceQuotes()
        }
    }

    /**
     * Looks up a price for each saved game that has no live deal. Lookups run in small batches, and
     * each failure is isolated to its own row — one unreachable store never blanks the others.
     *
     * Both the refresh path and the entries collector call this. The mutex keeps one resolution at
     * a time, so a slower lookup started before an entry changed cannot write its stale map over a
     * newer one. Rebuilding the map from only the *current* unmatched entries also drops quotes for
     * entries the user removed.
     */
    private suspend fun resolvePriceQuotes() = quoteMutex.withLock {
        val entries = wishlistRepository.entries.value
        val deals = liveDeals.value
        val unmatched = entries.filter { wishlistRepository.bestLiveDeal(it, deals) == null }
        if (unmatched.isEmpty()) {
            // No saved game needs a detail lookup (all covered by the feed, or none saved):
            // discard every quote, including ones belonging to rows that were just removed.
            liveQuotes.value = emptyMap()
            return@withLock
        }

        val resolved = linkedMapOf<String, StoreOffer?>()
        for (batch in unmatched.chunked(MAX_CONCURRENT_QUOTE_LOOKUPS)) {
            val lookups = coroutineScope {
                batch.map { entry ->
                    async {
                        val reference = GameIdentityFactory.from(entry)
                        val offer = if (reference == null) {
                            null
                        } else {
                            try {
                                detailRepository.livePriceFor(reference, region.country)
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (error: Exception) {
                                AppLog.e(
                                    "Live price lookup failed for ${entry.title} in region ${region.country}",
                                    error,
                                )
                                null
                            }
                        }
                        quoteKey(entry) to offer
                    }
                }
            }
            lookups.awaitAll().forEach { (key, offer) -> resolved[key] = offer }
        }
        liveQuotes.value = resolved
    }

    /** Stable key for a row's detail lookup, matching the screen's own row key. */
    private fun quoteKey(entry: WishlistEntry): String =
        entry.key.ifBlank { entry.titleKey }.ifBlank { entry.title }

    /**
     * Legacy bridge from the old host wiring; now a deliberate no-op.
     *
     * The wishlist no longer consumes the Deals screen's filtered, paginated list. Kept so the old
     * `MainActivity` call can be removed independently of this change. Use [refresh] to reload.
     */
    @Suppress("UNUSED_PARAMETER")
    fun updateLiveDeals(deals: List<Deal>) = Unit

    /**
     * Removals own a scope deliberately. A composable's `rememberCoroutineScope` is cancelled as
     * soon as the screen leaves composition — e.g. the user taps the star and navigates away while
     * the "poof" is playing — which used to cancel the repository write halfway through and bring
     * the star back on the next visit. The scope is not cancelled in `onCleared`: the jobs are
     * short, and finishing a write the user already confirmed matters more than reclaiming it.
     */
    /** Internal so a JVM test can simulate the scope being cancelled mid-write. */
    internal val removalScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun remove(entry: WishlistEntry) = removeInScope(entry)

    /**
     * Starts the removal once the row's "poof" animation has finished playing.
     *
     * The screen drives the animation and then calls this. If the repository were told first, the
     * row would leave the lazy layout immediately and the next row would jump up underneath the
     * finger before anything had visibly happened. The write itself is non-cancellable so that a
     * navigate-away during the animation cannot lose it.
     */
    fun removeAfterPoof(entry: WishlistEntry) = removeInScope(entry)

    private fun removeInScope(entry: WishlistEntry) {
        removalScope.launch(start = CoroutineStart.UNDISPATCHED) {
            // NonCancellable keeps the DataStore write running even if the scope/job is cancelled.
            withContext(NonCancellable) {
                wishlistRepository.remove(entry.key, entry.titleKey, entry.title)
            }
        }
    }

    fun clearAll() {
        viewModelScope.launch { wishlistRepository.clear() }
    }
}

/** Builds a stable identity for a saved entry, so the wishlist can reopen its detail page. */
private object GameIdentityFactory {
    fun from(entry: WishlistEntry): GameReference? {
        val id = when (entry.store) {
            StoreId.STEAM -> entry.appId?.toString()
                ?: fromUrl(entry, StoreId.STEAM)
                ?: idFromDurableKey(entry, StoreId.STEAM)
            StoreId.GOG -> entry.gogSlug.takeIf { it.isNotBlank() }
                ?: fromUrl(entry, StoreId.GOG)
                ?: TitleKey.slugFromUrl(entry.url).takeIf { it.isNotBlank() }
                ?: idFromDurableKey(entry, StoreId.GOG)
            // Taking the last path segment directly broke on a trailing slash or a query string:
            // the "id" became "" or "?utm=…". The store-aware parsers strip both before returning
            // the page slug; the generic slug helper covers links from other Epic hosts.
            StoreId.EPIC -> fromUrl(entry, StoreId.EPIC)
                ?: TitleKey.slugFromUrl(entry.url).takeIf { it.isNotBlank() }
                ?: idFromDurableKey(entry, StoreId.EPIC)
        }
        if (id.isNullOrBlank()) return null
        return GameReference(
            identity = GameIdentity(entry.store, id),
            title = entry.title,
            thumbUrl = entry.thumbUrl,
            originUrl = entry.url,
        )
    }

    /** A URL's id is accepted only when the URL actually belongs to the saved entry's store. */
    private fun fromUrl(entry: WishlistEntry, store: StoreId): String? =
        GameIdentity.fromUrl(entry.url)?.takeIf { it.store == store }?.id

    /**
     * Older/partial records can be missing `appId`/`gogSlug`, and a title-only key carries no id at
     * all. The durable `s<store>:a<id>` / `s<store>:g<slug>` key still has it, so parse that last —
     * only after the structured fields and the URL, and only for this entry's own store.
     */
    private fun idFromDurableKey(entry: WishlistEntry, store: StoreId): String? {
        val key = entry.key
        val prefix = "s${store.id}:"
        if (!isDurableIdKey(key) || !key.startsWith(prefix)) return null
        val raw = key.substring(prefix.length)
        return when (raw[0]) {
            'a' -> raw.substring(1).takeIf { it.toIntOrNull()?.let { id -> id > 0 } == true }
            'g' -> raw.substring(1).takeIf { it.isNotBlank() }
            else -> null
        }
    }
}
