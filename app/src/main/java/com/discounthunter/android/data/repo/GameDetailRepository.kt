package com.discounthunter.android.data.repo

import com.discounthunter.android.core.model.EpicGiveaway
import com.discounthunter.android.core.model.GameDetail
import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.core.model.GameReference
import com.discounthunter.android.core.model.PriceOverview
import com.discounthunter.android.core.model.ScheduleStatus
import com.discounthunter.android.core.model.Screenshot
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.StoreOffer
import com.discounthunter.android.core.model.Trailer
import com.discounthunter.android.core.text.TextTools
import com.discounthunter.android.core.text.TitleMatcher
import com.discounthunter.android.data.epic.EpicService
import com.discounthunter.android.data.gog.GogGameDetails
import com.discounthunter.android.data.gog.GogProduct
import com.discounthunter.android.data.net.valueOrNull
import com.discounthunter.android.data.source.EpicSource
import com.discounthunter.android.data.source.GogSource
import com.discounthunter.android.data.source.SteamSource
import com.discounthunter.android.data.steam.SteamAppDetails
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import java.util.Locale

/**
 * Assembles one game's detail page from every store that can be reached.
 *
 * ## The media-correctness contract
 *
 * This class is the only place screenshots and trailers enter the app, and it maintains one
 * invariant:
 *
 * > Every media item in the returned [GameDetail] is owned by an identity in
 * > [GameDetail.acceptedIdentities].
 *
 * An identity enters that set in exactly two ways:
 *
 *  1. **Natively** — the user opened the game *on that store*, so the store's own id is
 *     authoritative and no title comparison is involved at all.
 *  2. **By proof** — the store was searched by title and a result was accepted only when
 *     [TitleMatcher.isSameGame] confirms it is the same product.
 *
 * Sources that fail to be proven are simply not consulted, and any media they did supply is
 * filtered out. That makes "game A displays game B's screenshots" structurally impossible rather
 * than merely unlikely, and it is exactly the guarantee the desktop build lacked: it accepted a
 * 0.5 edit-distance match, under which `Elden Ring` matched `Metal Eden` (score 0.5556).
 *
 * Every screenshot and trailer is additionally stamped by its *source* with that source's
 * identity, so the final filter is a simple set membership test.
 */
class GameDetailRepository(
    private val steam: SteamSource,
    private val gog: GogSource,
    private val epic: EpicSource,
) {

    private companion object {
        const val MAX_SCREENSHOTS = 16
        const val MAX_TRAILERS = 10
        const val MAX_ABOUT_CHARS = 14_000
        const val PAGE_SCREENSHOT_HINT = 6

        /**
         * Known prices first (free before paid), then currency band, then cheapest inside that band,
         * then store for stability.
         *
         * An offer whose price was never published carries NaN. It must never win a "best offer"
         * comparison or a per-store dedupe; it is kept only so the store still appears in the table.
         * Raw amounts are only comparable inside one currency, so the code is the higher-order key —
         * exactly the banding the deal list uses. Nothing is converted.
         */
        val OFFER_ORDER: Comparator<StoreOffer> = compareBy<StoreOffer>(
            { if (it.hasKnownPrice) 0 else 1 },
            { if (it.isFree) 0 else 1 },
            { it.currencyCode.trim().uppercase(Locale.US) },
            { if (it.hasKnownPrice) it.price else Double.MAX_VALUE },
            { it.store.ordinal },
        )
    }

    /**
     * The cheapest live offer with a real quoted price, or null when no store published one.
     *
     * This is the price-only counterpart of [load]: it reuses exactly the same native and
     * cross-store price branches (and therefore the same proof rules), but skips the expensive
     * media fetches. A wishlist row that did not appear in the deal feed uses this to show a real
     * price instead of "unavailable". Per-game failures are the caller's responsibility; a null
     * answer simply means "no price could be established".
     */
    suspend fun livePriceFor(reference: GameReference, country: String): StoreOffer? =
        load(reference, country, includeMedia = false)
            .bestOffer()
            ?.takeIf { it.hasKnownPrice }

    /**
     * Loads everything known about the game behind [reference].
     *
     * Never throws for a partial answer: a title with no Steam app, no screenshots and no trailer
     * still returns a usable page, and unreachable stores simply do not appear in
     * [GameDetail.sources].
     *
     * @param includeMedia false keeps only the price branches — used by [livePriceFor], where a
     * store-page scrape would cost a large download for information the row never displays.
     */
    suspend fun load(
        reference: GameReference,
        country: String,
        includeMedia: Boolean = true,
    ): GameDetail = supervisorScope {
        val accepted = LinkedHashSet<GameIdentity>()
        if (reference.identity.isUsable) accepted += reference.identity

        // Which stores actually *answered* for this game, as opposed to which identity the user
        // happened to open. These are different questions, and conflating them is what left the
        // detail page empty: `accepted` is pre-seeded with the opened identity, so the fallback
        // that re-queries a store by title was skipped for every game opened from that store —
        // including the ones whose id no longer resolves, which is exactly when it is needed.
        val verified = mutableSetOf<StoreId>()

        val sources = mutableListOf<String>()
        val storeUrls = LinkedHashMap<StoreId, String>()
        if (reference.fallbackUrl.isNotBlank()) storeUrls[reference.store] = reference.fallbackUrl

        val offers = mutableListOf<StoreOffer>()

        // The region-scoped Epic feed can be consulted from two places within one load — the native
        // Epic branch and the cross-store Epic fallback. Fetch it at most once and share the exact
        // same snapshot with both, so a single load forwards the country to the feed exactly once.
        var epicFeedCache: List<EpicGiveaway>? = null
        suspend fun epicGiveaways(): List<EpicGiveaway> {
            val cached = epicFeedCache
            if (cached != null) return cached
            val loaded = epic.fetchFreeGames(country).valueOrNull().orEmpty()
            epicFeedCache = loaded
            return loaded
        }

        // ---- native store: no title matching involved, the id is authoritative ----
        var resolvedTitle = reference.title
        var heroUrl = reference.thumbUrl
        var shortDescription = ""
        var aboutText = ""
        var developers = emptyList<String>()
        var publishers = emptyList<String>()
        var releaseDate = ""
        var genres = emptyList<String>()
        var categories = emptyList<String>()
        var features = emptyList<String>()
        var minimumRequirements = ""
        var recommendedRequirements = ""
        var steamPrice: PriceOverview? = null
        var isFreeToPlay = false
        var gogSlug = ""
        var epicSlug = ""
        var epicUpcoming = false

        val nativeScreenshots = mutableListOf<Screenshot>()
        val nativeTrailers = mutableListOf<Trailer>()

        when (reference.store) {
            StoreId.STEAM -> {
                val details = steam.fetchAppDetails(reference.identity, country).valueOrNull()
                if (details != null && details.hasContent) {
                    accepted += details.identity
                    resolvedTitle = details.name
                    heroUrl = details.headerImage.ifBlank { heroUrl }
                    shortDescription = details.shortDescription
                    aboutText = details.detailedDescription
                    developers = details.developers
                    publishers = details.publishers
                    releaseDate = details.releaseDate
                    genres = details.genres
                    categories = details.categories
                    steamPrice = details.price
                    isFreeToPlay = details.isFree
                    minimumRequirements = TextTools.cleanRequirements(details.requirementsMinimum)
                    recommendedRequirements = TextTools.cleanRequirements(details.requirementsRecommended)
                    nativeScreenshots += details.screenshots
                    nativeTrailers += details.trailers
                    storeUrls[StoreId.STEAM] = details.storeUrl
                    sources += "Steam"
                    verified += StoreId.STEAM
                    offers += steamOffer(details)

                    // Steam's JSON API publishes no playable trailer for newer titles, and sometimes
                    // no screenshots at all, so the store page fills those gaps. A price-only load
                    // skips this large scrape: the row never renders media.
                    if (includeMedia && needsStorePage(details)) {
                        val page = steam.fetchPageDetails(reference.identity)
                        if (page.hasContent) {
                            sources += "Steam store page"
                            nativeScreenshots += page.screenshots
                            nativeTrailers += page.trailers
                            if (shortDescription.isBlank()) shortDescription = page.shortDescription
                            if (minimumRequirements.isBlank()) {
                                minimumRequirements = TextTools.cleanRequirements(page.requirementsMinimum)
                            }
                            if (recommendedRequirements.isBlank()) {
                                recommendedRequirements =
                                    TextTools.cleanRequirements(page.requirementsRecommended)
                            }
                        }
                    }
                }
            }

            StoreId.GOG -> {
                // The slug came from a GOG row, so it is authoritative — but the page's own title is
                // still checked, because a slug can have been retired and re-used. A price-only load
                // skips that page download entirely: its offer comes from the catalogue below.
                val pageTitle = if (includeMedia) gog.probePageTitle(reference.identity.id) else ""
                if (pageTitle.isNotBlank() &&
                    (TitleMatcher.isSameGame(reference.title, pageTitle) ||
                        TitleMatcher.isSameGame(resolvedTitle, pageTitle))
                ) {
                    val details = if (includeMedia) gog.fetchGameDetails(reference.identity) else GogGameDetails()
                    if (details.hasContent) {
                        accepted += reference.identity
                        resolvedTitle = pageTitle
                        sources += "GOG"
                        verified += StoreId.GOG
                        nativeScreenshots += details.screenshots
                        nativeTrailers += details.trailers
                        features = details.features
                        minimumRequirements = TextTools.cleanRequirements(details.requirementsMinimum)
                        recommendedRequirements =
                            TextTools.cleanRequirements(details.requirementsRecommended)
                        aboutText = details.descriptionHtml.ifBlank { details.overviewHtml }
                        storeUrls[StoreId.GOG] = gog.pageUrl(reference.identity)
                        gogSlug = reference.identity.id
                    }
                }
                // A GOG product price is needed for the offers table.
                gog.search(resolvedTitle, 6).valueOrNull().orEmpty()
                    .filter { it.identity.id == reference.identity.id }
                    .let { bestGogProduct(it) }
                    ?.let { product ->
                        offers += gogOffer(product)
                        if (heroUrl.isBlank()) heroUrl = product.thumbUrl
                    }
            }

            StoreId.EPIC -> {
                val giveaway = epicGiveaways()
                    .firstOrNull { it.slug == reference.identity.id }
                if (giveaway != null) {
                    accepted += reference.identity
                    resolvedTitle = giveaway.title
                    if (heroUrl.isBlank()) heroUrl = giveaway.thumbUrl
                    shortDescription = giveaway.description
                    aboutText = giveaway.description
                    epicSlug = giveaway.slug
                    epicUpcoming = giveaway.status == ScheduleStatus.UPCOMING
                    storeUrls[StoreId.EPIC] = giveaway.url
                    sources += "Epic feed"
                    verified += StoreId.EPIC
                    offers += StoreOffer(
                        store = StoreId.EPIC,
                        price = 0.0,
                        retailPrice = giveaway.normalPrice,
                        savingsPercent = 100.0,
                        url = giveaway.url,
                        slug = giveaway.slug,
                    )
                }
            }
        }

        // The identity the page is about: prefer the one the user opened.
        val primaryIdentity = reference.identity.takeIf { it.isUsable && it in accepted }
            ?: accepted.firstOrNull()

        // ---- cross-store enrichment, only where the game is not already native ----
        val searchTerm = resolvedTitle.ifBlank { reference.title }
        val crossScreenshots = mutableListOf<Screenshot>()
        val crossTrailers = mutableListOf<Trailer>()

        if (verified.none { it == StoreId.STEAM } && searchTerm.isNotBlank()) {
            val match = steam.search(searchTerm, country).valueOrNull().orEmpty()
                .filter { TitleMatcher.isSameGame(searchTerm, it.name) }
                .maxByOrNull { TitleMatcher.similarity(searchTerm, it.name) }

            if (match != null) {
                // Only now is this app id allowed to contribute media.
                accepted += match.identity
                sources += "Steam"
                storeUrls[StoreId.STEAM] = steam.storeUrl(match.identity)

                val detailsDeferred = async { steam.fetchAppDetails(match.identity, country).valueOrNull() }
                val pageDeferred = if (includeMedia) async { steam.fetchPageDetails(match.identity) } else null
                val gogMatchDeferred = async { findGogProduct(searchTerm) }

                val details = detailsDeferred.await()
                val page = pageDeferred?.await()
                val gogProduct = gogMatchDeferred.await()

                if (details != null && details.hasContent) {
                    crossScreenshots += details.screenshots
                    crossTrailers += details.trailers
                    if (developers.isEmpty()) developers = details.developers
                    if (publishers.isEmpty()) publishers = details.publishers
                    if (releaseDate.isBlank()) releaseDate = details.releaseDate
                    if (genres.isEmpty()) genres = details.genres
                    if (steamPrice == null) steamPrice = details.price
                    if (minimumRequirements.isBlank()) {
                        minimumRequirements = TextTools.cleanRequirements(details.requirementsMinimum)
                    }
                    if (recommendedRequirements.isBlank()) {
                        recommendedRequirements =
                            TextTools.cleanRequirements(details.requirementsRecommended)
                    }
                    offers += steamOffer(details)
                }
                if (page != null && page.hasContent) {
                    crossScreenshots += page.screenshots
                    crossTrailers += page.trailers
                    if (minimumRequirements.isBlank()) {
                        minimumRequirements = TextTools.cleanRequirements(page.requirementsMinimum)
                    }
                    if (recommendedRequirements.isBlank()) {
                        recommendedRequirements =
                            TextTools.cleanRequirements(page.requirementsRecommended)
                    }
                }
                if (gogProduct != null) {
                    offers += gogOffer(gogProduct)
                    storeUrls[StoreId.GOG] = gog.pageUrl(gogProduct.identity)
                    gogSlug = gogProduct.identity.id
                }
            }
        }

        if (verified.none { it == StoreId.GOG } && searchTerm.isNotBlank()) {
            val product = findGogProduct(searchTerm)
            if (product != null) {
                accepted += product.identity
                gogSlug = product.identity.id
                sources += "GOG"
                storeUrls[StoreId.GOG] = gog.pageUrl(product.identity)
                offers += gogOffer(product)

                val details = if (includeMedia) gog.fetchGameDetails(product.identity) else GogGameDetails()
                if (details.hasContent) {
                    crossScreenshots += details.screenshots
                    crossTrailers += details.trailers
                    if (features.isEmpty()) features = details.features
                    if (aboutText.isBlank()) {
                        aboutText = details.descriptionHtml.ifBlank { details.overviewHtml }
                    }
                    if (minimumRequirements.isBlank()) {
                        minimumRequirements = TextTools.cleanRequirements(details.requirementsMinimum)
                    }
                    if (recommendedRequirements.isBlank()) {
                        recommendedRequirements =
                            TextTools.cleanRequirements(details.requirementsRecommended)
                    }
                }
            }
        }

        if (verified.none { it == StoreId.EPIC } && searchTerm.isNotBlank()) {
            val giveaway = epicGiveaways()
                .firstOrNull { TitleMatcher.isSameGame(searchTerm, it.title) }
            val giveawayIdentity = giveaway?.identity
            if (giveaway != null && giveawayIdentity != null) {
                giveaway.identity?.let { accepted += it }
                epicSlug = giveaway.slug
                storeUrls[StoreId.EPIC] = giveaway.url
                sources += "Epic feed"
                offers += StoreOffer(
                    store = StoreId.EPIC,
                    price = 0.0,
                    retailPrice = giveaway.normalPrice,
                    savingsPercent = 100.0,
                    url = giveaway.url,
                    slug = giveaway.slug,
                )
            }
        }

        // ---- media merge, filtered by ownership ----
        val screenshots = (nativeScreenshots + crossScreenshots)
            .filter { it.owner in accepted }
            .distinctBy { it.fullUrl }
            .take(MAX_SCREENSHOTS)

        val trailers = (nativeTrailers + crossTrailers)
            .filter { it.owner in accepted && it.isUsable }
            .distinctBy { it.name to it.kind }
            .take(MAX_TRAILERS)

        // No synthetic zero-price row is added when a store answered without a price. A row that
        // claims "Free" when nobody quoted a price is the exact lie this region-only model removes;
        // an empty offers table is an honest "no price available" answer.

        // One row per store, cheapest known price wins.
        //
        // The same store can legitimately be added twice — the native branch adds an offer even
        // when its title probe failed, and cross-store enrichment adds another when the title
        // matches — which rendered two identical "Where to buy" boxes for a single shop.
        val dedupedOffers = offers
            .groupBy { it.store }
            .mapNotNull { (_, rows) ->
                val known = rows.filter { it.hasKnownPrice }
                (if (known.isNotEmpty()) known else rows).minWithOrNull(OFFER_ORDER)
            }
            .sortedWith(OFFER_ORDER)

        val finalTitle = resolvedTitle.ifBlank { reference.title.ifBlank { "Game details" } }
        if (heroUrl.isBlank()) {
            heroUrl = screenshots.firstOrNull()?.fullUrl.orEmpty()
        }

        GameDetail(
            identity = primaryIdentity,
            acceptedIdentities = accepted.toSet(),
            title = finalTitle,
            heroUrl = heroUrl,
            shortDescription = shortDescription,
            aboutText = TextTools.ellipsize(TextTools.htmlToPlainText(aboutText), MAX_ABOUT_CHARS),
            minimumRequirements = minimumRequirements,
            recommendedRequirements = recommendedRequirements,
            developers = developers,
            publishers = publishers,
            releaseDate = releaseDate,
            genres = genres,
            categories = categories,
            features = features,
            price = steamPrice,
            isFreeToPlay = isFreeToPlay,
            screenshots = screenshots,
            trailers = trailers,
            offers = dedupedOffers,
            sources = sources.distinct(),
            storeUrls = storeUrls,
            steamAppId = accepted.firstOrNull { it.store == StoreId.STEAM }?.id?.toIntOrNull(),
            gogSlug = gogSlug,
            epicSlug = epicSlug,
            epicUpcoming = epicUpcoming,
        )
    }

    // ------------------------------------------------------------------ helpers

    /** The store page is only worth downloading when the API left a real gap. */
    private fun needsStorePage(details: SteamAppDetails): Boolean {
        val hasPlayableTrailer = details.trailers.any { it.canPlayInApp }
        return details.screenshots.size < PAGE_SCREENSHOT_HINT ||
            details.requirementsMinimum.isBlank() ||
            !hasPlayableTrailer
    }

    /** The GOG product for [title], accepted only when the matcher proves it is the same game. */
    private suspend fun findGogProduct(title: String): GogProduct? =
        if (title.isBlank()) {
            null
        } else {
            gog.search(title, 6).valueOrNull().orEmpty()
                .filter { TitleMatcher.isSameGame(title, it.title) }
                .let { bestGogProduct(it) }
        }

    private fun steamOffer(details: SteamAppDetails): StoreOffer {
        val price = details.price
        return StoreOffer(
            store = StoreId.STEAM,
            // NaN when Steam published no price: never a fabricated free row.
            price = if (details.isFree) 0.0 else price?.finalPrice ?: Double.NaN,
            retailPrice = price?.initialPrice ?: Double.NaN,
            savingsPercent = price?.discountPercent?.toDouble()
                ?: if (details.isFree) 100.0 else 0.0,
            url = details.storeUrl,
            // appdetails reports its own code; blank stays blank rather than assuming USD.
            currencyCode = price?.currency.orEmpty(),
        )
    }

    /**
     * The GOG product whose offer should represent this store. A known price beats an unknown one,
     * a free listing beats a paid one, then the cheapest wins; equal offers keep catalogue order so
     * the choice is stable. Reusing [OFFER_ORDER] keeps selection consistent with the final
     * per-store dedupe instead of letting a stale first hit crowd out a cheaper re-listing.
     */
    private fun bestGogProduct(products: List<GogProduct>): GogProduct? =
        products.minWithOrNull(
            Comparator<GogProduct> { a, b -> OFFER_ORDER.compare(gogOffer(a), gogOffer(b)) },
        )

    private fun gogOffer(product: GogProduct): StoreOffer = StoreOffer(
        store = StoreId.GOG,
        price = product.price,
        retailPrice = if (product.basePrice > 0) product.basePrice else product.price,
        savingsPercent = product.discountPercent,
        url = product.url,
        // Honour what the catalogue reported. A blank code is never forced to USD.
        currencyCode = product.currencyCode,
    )
}
