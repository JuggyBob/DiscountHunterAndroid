package com.discounthunter.android.data.wishlist

import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.core.text.TextTools
import com.discounthunter.android.data.settings.SettingsRepository
import com.discounthunter.android.data.settings.toEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The user's saved games, mirrored from settings into memory for fast, allocation-free matching.
 *
 * ## Matching rules
 *
 * A card is "on the wishlist" when its exact store id key matches. A normalised **title** key is
 * also stored so a game saved on Steam lights up on the GOG row — but only titles at least
 * [DISTINCTIVE_LENGTH] characters long are indexed, and those must match *exactly*.
 *
 * The title index is **store-aware**: alongside each title key it remembers the stores of the
 * durable saves carrying it (and their displayed spellings). A query with a durable id may only
 * cross the title bridge when none of those saves belongs to its own store — two different games
 * on one store never borrow a match just because a qualifier-stripped title key collides.
 *
 * That strictness is deliberate. The desktop build compared title keys by prefix, so saving
 * *Portal 2* also lit up *Portal* and vice versa — the same class of "wrong game" defect as the
 * screenshot bug, in the wishlist. Short titles are also never title-matched, so *Hades* cannot
 * light up *Hades II*.
 */
class WishlistRepository(
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val mutex = Mutex()
    private val _entries = MutableStateFlow<List<WishlistEntry>>(emptyList())
    private val exactKeys = mutableSetOf<String>()
    /**
     * Distinctive title key -> which stores hold a durable save with that title, plus how those
     * saves were spelled. Both halves come from the *same* rebuild as [exactKeys], so a match can
     * never observe a title without its store/spelling guards.
     */
    private val indexedTitles = mutableMapOf<String, TitleIndex>()

    /** Saved games, newest first. */
    val entries: StateFlow<List<WishlistEntry>> = _entries.asStateFlow()

    val count: Int get() = _entries.value.size

    /**
     * Mirrors persisted changes into memory.
     *
     * Mutations update the local list immediately (so the star fills in on the same frame) and then
     * persist; the collector that observes settings simply converges on the same list.
     */
    fun start() {
        scope.launch {
            settings.settings
                .map { it.wishlist.map { record -> record.toEntry() } }
                .distinctUntilChanged()
                .collect { rebuild(it) }
        }
    }

    /**
     * Seeds the in-memory list from storage, without keeping a collector alive.
     *
     * Used by the background check, which may be the first thing to run in a fresh process, and
     * by the tests.
     *
     * It reads the current value with [first] rather than collecting. Collecting a DataStore flow
     * never returns — the flow stays open for as long as the process lives — so a caller that
     * awaited this would wait forever. The background check did exactly that, and the check
     * silently never completed: the worker started, blocked here, and produced neither a
     * notification nor an error.
     */
    suspend fun loadOnce() {
        val snapshot = settings.settings.map { it.wishlist }.distinctUntilChanged().first()
        rebuild(snapshot.map { it.toEntry() })
    }

    /**
     * True when the game described by [exactKey] / [titleKey] is saved.
     *
     * The exact key always wins. Otherwise a distinctive title can cross stores, but only when the
     * query has no durable id of its own *or* no durable save carrying that title lives on the
     * query's store. [otherTitle] applies the same edition/spelling guard as [representsSame] when
     * the caller has the displayed title; callers that only hold keys get the store guard alone.
     */
    fun matches(exactKey: String, titleKey: String, otherTitle: String = ""): Boolean =
        synchronized(this) {
            if (exactKey.isNotBlank() && exactKey in exactKeys) return true
            if (titleKey.isBlank() || titleKey.length < DISTINCTIVE_LENGTH) return false
            val index = indexedTitles[titleKey] ?: return false
            if (exactKey.isNotBlank() && isDurableIdKey(exactKey)) {
                if (durableStore(exactKey) in index.durableStores) return false
            }
            if (otherTitle.isNotBlank() && exactSpellingTitle(otherTitle) !in index.spellings) {
                return false
            }
            true
        }

    fun matches(entry: WishlistEntry): Boolean = matches(entry.key, entry.titleKey, entry.title)

    fun matches(deal: Deal): Boolean = matches(deal.wishlistKey, deal.titleKey, deal.title)

    /**
     * Flips the saved state for [entry]; returns true when the game is now saved.
     *
     * Removal uses the same rule as [matches], otherwise a row that matched through the title
     * fallback could never be un-starred. The selection of *which* saved entry to drop is by
     * [representsSame] — not by [matches], because `matches(it.key, it.titleKey)` only asks whether
     * the entry's own key is in the index, which is true for every saved entry and therefore always
     * selects the first one to delete.
     */
    suspend fun toggle(entry: WishlistEntry): Boolean = mutex.withLock {
        val (updated, nowSaved) = toggleDecision(_entries.value, entry, clock())
        rebuild(updated)
        settings.setWishlist(updated)
        nowSaved
    }

    suspend fun remove(
        exactKey: String,
        titleKey: String,
        otherTitle: String = "",
    ): Boolean = mutex.withLock {
        val (updated, removed) = removeDecision(_entries.value, exactKey, titleKey, otherTitle)
        if (!removed) return@withLock false
        rebuild(updated)
        settings.setWishlist(updated)
        true
    }

    /** Clears the wishlist; returns how many entries were removed. */
    suspend fun clear(): Int = mutex.withLock {
        val removed = _entries.value.size
        if (removed == 0) return@withLock 0
        rebuild(emptyList())
        settings.setWishlist(emptyList())
        removed
    }

    /** True when at least one saved game currently has a live discount. */
    fun anyOnSale(deals: List<Deal>): Boolean =
        deals.any { matches(it.wishlistKey, it.titleKey, it.title) }

    /**
     * Picks the deal this row should advertise.
     *
     * The candidate filter is *per entry*, not the global [matches] index. The old global filter
     * handed every saved row every deal on the wishlist, so a game that was merely saved borrowed
     * another game's discount — and the row's badge still named its own store. Unknown-price deals
     * are ignored; see [bestLiveDealForEntry].
     */
    fun bestLiveDeal(entry: WishlistEntry, deals: List<Deal>): Deal? =
        bestLiveDealForEntry(entry, deals)

    private fun rebuild(updated: List<WishlistEntry>) {
        // Sorting uses the same normalised instant the labels use, so a legacy seconds-valued
        // timestamp still lands in the right place instead of sorting below every millis entry.
        val now = clock()
        val usable = updated
            .filter { it.key.isNotBlank() || it.titleKey.isNotBlank() }
            .sortedByDescending { normalizeAddedAt(it.addedAt, now) }
        // The index and the published list are updated together, under one lock, so `matches` can
        // never see a half-rebuilt pair. They used to be two separate critical sections: a
        // concurrent DataStore emission could clear the sets, refill them with newer entries and
        // then have an older list published over the top, leaving the star disagreeing with the
        // stored wishlist until the next emission.
        synchronized(this) {
            exactKeys.clear()
            indexedTitles.clear()
            val storesByTitle = mutableMapOf<String, MutableSet<String>>()
            val spellingsByTitle = mutableMapOf<String, MutableSet<String>>()
            for (entry in usable) {
                if (entry.key.isNotBlank()) exactKeys += entry.key
                if (entry.titleKey.length < DISTINCTIVE_LENGTH) continue
                spellingsByTitle.getOrPut(entry.titleKey) { mutableSetOf() } +=
                    exactSpellingTitle(entry.title)
                if (isDurableIdKey(entry.key)) {
                    storesByTitle.getOrPut(entry.titleKey) { mutableSetOf() } +=
                        durableStore(entry.key)
                }
            }
            for ((titleKey, spellings) in spellingsByTitle) {
                indexedTitles[titleKey] = TitleIndex(storesByTitle[titleKey].orEmpty(), spellings)
            }
            _entries.value = usable
        }
    }

    /** Everything the title bridge needs to know about the saves carrying one title key. */
    private data class TitleIndex(
        val durableStores: Set<String>,
        val spellings: Set<String>,
    )

    companion object {
        /**
         * Normalised titles shorter than this are never title-matched. "Hades" is far too short to
         * identify one product across three storefronts that name things differently.
         */
        const val DISTINCTIVE_LENGTH = 12
    }
}

/**
 * True when [key] is a store-native id key (`s1:a1245620`, `s7:gelden_ring`) rather than a
 * title-only (`t…`) or blank key. Two such keys identify a product at the store's own granularity;
 * a normalised title is too weak to override that.
 */
internal fun isDurableIdKey(key: String): Boolean {
    if (key.length < 4 || key[0] != 's') return false
    val separator = key.indexOf(':')
    if (separator < 2 || separator >= key.length - 1) return false
    if (key.substring(1, separator).any { !it.isDigit() }) return false
    val kind = key[separator + 1]
    return kind == 'a' || kind == 'g'
}

/**
 * True when the saved [entry] is the same game as [exactKey] / [titleKey].
 *
 * Used to find the one saved entry for a game rather than merely ask whether that game is saved.
 * `matches` cannot serve that purpose: an entry's own key is already present in the index, so
 * `matches(it.key, it.titleKey)` is true for *every* saved entry and always selects the first.
 *
 * Both durable ids are authoritative: two store-prefixed keys only match when they are *equal*.
 * Falling back to the title unconditionally produced cross-product matches — "Star Wars
 * Battlefront 2" and "Battlefront II" squash to the same long title key even though their store ids
 * differ. The one safe exception is a genuine cross-store match: different stores, *exactly* equal
 * normalised titles and a distinctive length. That is what lets a game saved on Steam light up on
 * GOG, while two ids on the same store (different editions) can still never borrow from each other.
 *
 * Title fallback is otherwise reserved for the case where at least one side has no durable id (a
 * `t…` key or a blank id). In that case too the distinctive-length guard applies — the same rule
 * [WishlistRepository.matches] uses — so a short id-less save and a short id-less query agree
 * whether they are one game or two.
 */
internal fun representsSame(
    entry: WishlistEntry,
    exactKey: String,
    titleKey: String,
    /** The other side's displayed title, when the caller has it. Keeps editions apart. */
    otherTitle: String = "",
): Boolean {
    if (exactKey.isNotBlank() && entry.key == exactKey) return true

    val entryDurable = isDurableIdKey(entry.key)
    val otherDurable = isDurableIdKey(exactKey)
    if (entryDurable && otherDurable) {
        // Two ids from the *same* store are always different products, even with an identical
        // title. Only a different-store pair may cross the title bridge, and only for a title
        // long enough to identify one product unambiguously.
        if (durableStore(entry.key) == durableStore(exactKey)) return false
        if (!distinctTitleMatch(entry.titleKey, titleKey)) return false
        return spellingAgrees(entry.title, otherTitle)
    }

    // At least one side has no durable id. The title is then the only identity there is, so it
    // must be distinctive on *both* sides (exactly as in matches) and spelled the same way when
    // the caller can supply the displayed title.
    if (!distinctTitleMatch(entry.titleKey, titleKey)) return false
    return spellingAgrees(entry.title, otherTitle)
}

/**
 * The identity key deliberately drops qualifiers, so "Baldur's Gate 3 Remastered Deluxe" shares it
 * with the base game. When the caller can supply the other title, require the *spelling* to agree
 * as well — that is what stops different editions borrowing a sale or a removal.
 */
private fun spellingAgrees(savedTitle: String, otherTitle: String): Boolean =
    otherTitle.isBlank() || exactSpellingTitle(savedTitle) == exactSpellingTitle(otherTitle)

/** Exact normalised-title identity, gated on a title distinctive enough to name one product. */
private fun distinctTitleMatch(entryTitleKey: String, titleKey: String): Boolean =
    entryTitleKey.isNotBlank() && titleKey.isNotBlank() &&
        entryTitleKey.length >= WishlistRepository.DISTINCTIVE_LENGTH &&
        titleKey.length >= WishlistRepository.DISTINCTIVE_LENGTH &&
        entryTitleKey == titleKey

/**
 * Case/punctuation-only title spelling. Unlike the identity key it keeps edition words, so it can
 * tell a base game from a deluxe re-release that the identity key intentionally merges.
 */
private fun exactSpellingTitle(title: String): String = TextTools.rawWords(title).joinToString("")

/** The store portion of a durable id key (`s7:slug` -> `7`). Only called for durable keys. */
private fun durableStore(key: String): String = key.substring(1, key.indexOf(':'))

/**
 * Pure decision for [WishlistRepository.toggle]: the new entry list plus whether the game is now
 * saved. Kept pure so "adding a second game drops the first" can be unit-tested without a
 * DataStore-backed [SettingsRepository].
 */
internal fun toggleDecision(
    current: List<WishlistEntry>,
    entry: WishlistEntry,
    now: Long,
): Pair<List<WishlistEntry>, Boolean> {
    // A reference with neither a store id nor a title cannot be identified or shown: persisting it
    // only creates a hidden row that can never be matched or removed from the UI.
    if (entry.key.isBlank() && entry.titleKey.isBlank()) return current to false

    val existing = current.firstOrNull {
        representsSame(it, entry.key, entry.titleKey, otherTitle = entry.title)
    }
    return if (existing != null) {
        current.filterNot { it === existing } to false
    } else {
        listOf(entry.copy(addedAt = now)) + current to true
    }
}

/**
 * Pure decision for [WishlistRepository.remove]: the new entry list plus whether one was dropped.
 */
internal fun removeDecision(
    current: List<WishlistEntry>,
    exactKey: String,
    titleKey: String,
    /** The tapped entry's displayed title; without it a base game can eat its Remastered twin. */
    otherTitle: String = "",
): Pair<List<WishlistEntry>, Boolean> {
    // The exact key names the row the user tapped. Try it first: a title fallback can also match a
    // duplicate of the same game saved under a title-only key on another row, and dropping that row
    // instead leaves the tapped star filled in. Only fall back when there is no exact-key row.
    var index = -1
    if (exactKey.isNotBlank()) {
        index = current.indexOfFirst { it.key == exactKey }
    }
    if (index < 0) {
        index = current.indexOfFirst { representsSame(it, exactKey, titleKey, otherTitle) }
    }
    return if (index < 0) {
        current to false
    } else {
        current.filterIndexed { position, _ -> position != index } to true
    }
}

/**
 * Pure, unit-testable version of the per-row wishlist lookup.
 *
 * Only deals that actually represent [entry] are considered, using the same [representsSame]
 * predicate that decides which saved entry a deal belongs to. This is deliberately narrower than
 * `matches(deal)`: that global check asks "is anything like this saved?" and therefore matches every
 * saved row for every wishlisted deal — the leak that made two saved games advertise one discount.
 */
internal fun bestLiveDealForEntry(entry: WishlistEntry, deals: List<Deal>): Deal? {
    val candidates = deals.filter { deal ->
        // An announced-but-not-claimable Epic giveaway is not a live deal, and a deal whose price
        // the store never published cannot be compared: neither may be advertised on a wishlist row.
        !deal.isUpcoming && deal.hasKnownPrice &&
            representsSame(entry, deal.wishlistKey, deal.titleKey, otherTitle = deal.title)
    }
    return bestLiveDealFor(entry.store, candidates)
}

/**
 * Picks which of [candidates] — deals already known to be the same game — a wishlist row should
 * advertise, when the game was saved from [savedStore].
 *
 * The saved store wins outright, even when another store currently has it cheaper or free. That is
 * what keeps the row self-consistent: the badge shows that store, and the price is that store's
 * price, so the wishlist never disagrees with the Deals tab about what a game costs. Only when the
 * saved store has nothing live do we fall back to the best offer elsewhere — which is the genuinely
 * useful discovery case (saved on GOG, free on Epic).
 *
 * Pure, so the "every row says FREE" regression is testable without a DataStore-backed
 * [SettingsRepository].
 */
internal fun bestLiveDealFor(savedStore: StoreId, candidates: List<Deal>): Deal? {
    val usable = candidates.filter { it.hasKnownPrice }
    if (usable.isEmpty()) return null
    val sameStore = usable.filter { it.store == savedStore }
    return pickCheapest(sameStore) ?: pickCheapest(usable)
}

/** Free first, then deepest discount, then lowest price; the deal id breaks remaining ties. */
private fun pickCheapest(candidates: List<Deal>): Deal? = candidates.minWithOrNull(
    compareBy({ if (it.isFree) 0 else 1 }, { -it.savingsPercent }, { it.salePrice }, { it.id }),
)

/** Epoch-millis values below this instant (2001-09-09) are legacy epoch-seconds values. */
private const val MILLIS_FLOOR = 1_000_000_000_000L

/**
 * Normalises a persisted `addedAt` for display and ordering.
 *
 * Older builds wrote epoch **seconds**, which sort below every millis entry and render as a date in
 * 1970. A hand-edited store or a fast-forwarded clock can also put an entry in the future, which
 * must read as "today", not as a negative day count. Zero and negative values stay zero so callers
 * show a neutral label instead of "Added today" for an unknown date.
 */
internal fun normalizeAddedAt(addedAt: Long, nowMillis: Long): Long {
    if (addedAt <= 0L) return 0L
    val millis = if (addedAt < MILLIS_FLOOR) addedAt * 1_000L else addedAt
    return if (millis > nowMillis) nowMillis else millis
}
