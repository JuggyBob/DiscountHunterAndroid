package com.discounthunter.android.data.source

import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.EpicGiveaway
import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.data.epic.EpicService
import com.discounthunter.android.data.gog.GogGameDetails
import com.discounthunter.android.data.gog.GogProduct
import com.discounthunter.android.data.gog.GogService
import com.discounthunter.android.data.net.Outcome
import com.discounthunter.android.data.steam.SteamAppDetails
import com.discounthunter.android.data.steam.SteamPageDetails
import com.discounthunter.android.data.steam.SteamSearchHit
import com.discounthunter.android.data.steam.SteamService

/**
 * What the repositories need from Steam.
 *
 * The repositories depend on these three interfaces rather than on the concrete services, which
 * makes one thing possible that matters a great deal: the media-ownership guarantee can be tested
 * against fakes. A test can hand the detail assembler a Steam search that returns the *wrong* game
 * and assert that no screenshot from it reaches the page — something that would be impossible to
 * verify against the live store, and precisely the defect that had to be fixed.
 *
 * The implementations stay trivial; the interfaces carry no extra behaviour.
 */
interface SteamSource {
    suspend fun fetchDeals(limit: Int, country: String): Outcome<List<Deal>>

    /**
     * Fetches deals together with any non-fatal notes produced while assembling them.
     *
     * `Outcome` deliberately stays unchanged: when Steam's featured categories load but its
     * specials listing fails, the answer is still a `Success` carrying the rows that did load.
     * [warnings] is how that "partial but useful" answer reaches `DealFeed.warnings` instead of
     * looking like a complete feed that merely happens to be sparse.
     *
     * The default keeps sources that only implement [fetchDeals] working: they have nothing
     * partial to report. [currencyCode] is a display-only hint for the device region; it never
     * converts or relabels a price.
     */
    suspend fun fetchDealsDetailed(
        limit: Int,
        country: String,
        currencyCode: String = "",
    ): StoreFetch<List<Deal>> = StoreFetch(fetchDeals(limit, country))

    suspend fun search(term: String, country: String): Outcome<List<SteamSearchHit>>
    suspend fun fetchAppDetails(identity: GameIdentity, country: String): Outcome<SteamAppDetails?>
    suspend fun fetchPageDetails(identity: GameIdentity): SteamPageDetails
    fun storeUrl(identity: GameIdentity): String
}

/**
 * A store's answer plus the problems that did *not* stop it from answering.
 *
 * Kept separate from [Outcome] so callers that only care about "did rows load" need not change,
 * while a refresh can still tell the user that one part of a store's feed was unreachable.
 */
data class StoreFetch<out T>(
    val outcome: Outcome<T>,
    val warnings: List<String> = emptyList(),
)

/**
 * What the repositories need from GOG.
 *
 * GOG is a **global** storefront: none of these calls takes a country, and its cache keys carry no
 * region part. Every product keeps the currency GOG quoted in its own payload, so a stable key is
 * safe — one cached catalogue can never be reused under a different currency label. We pass the
 * quoted currency through unchanged and never relabel a GOG row as the device's currency.
 */
interface GogSource {
    suspend fun fetchDeals(limit: Int): Outcome<List<GogProduct>>
    suspend fun search(term: String, limit: Int = 10): Outcome<List<GogProduct>>
    suspend fun probePageTitle(slug: String): String
    suspend fun fetchGameDetails(identity: GameIdentity): GogGameDetails
    fun pageUrl(identity: GameIdentity): String
    fun toDeal(product: GogProduct): com.discounthunter.android.core.model.Deal
}

/** What the repositories need from Epic. */
interface EpicSource {
    suspend fun fetchFreeGames(country: String = "US"): Outcome<List<EpicGiveaway>>
    fun pageUrl(identity: GameIdentity): String
}

class SteamSourceAdapter(private val service: SteamService) : SteamSource {
    override suspend fun fetchDeals(limit: Int, country: String) = service.fetchDeals(limit, country)

    override suspend fun fetchDealsDetailed(
        limit: Int,
        country: String,
        currencyCode: String,
    ): StoreFetch<List<Deal>> =
        // The currency is a display hint for the region's rows; the service fills Deal.currencyCode
        // with it so the feed shows a symbol instead of a bare number. No price conversion happens.
        // When SteamService starts distinguishing a partial fetch (featured OK, specials down),
        // attach its note to StoreFetch.warnings here — DealRepository already forwards that list
        // into DealFeed.warnings. Until then the service collapses it into a plain Success.
        StoreFetch(service.fetchDeals(limit, country, currencyCode))

    override suspend fun search(term: String, country: String) = service.search(term, country)
    override suspend fun fetchAppDetails(identity: GameIdentity, country: String) =
        service.fetchAppDetails(identity, country)

    override suspend fun fetchPageDetails(identity: GameIdentity) = service.fetchPageDetails(identity)
    override fun storeUrl(identity: GameIdentity) =
        com.discounthunter.android.data.steam.SteamPageParser.storeUrl(identity)
}

/** GOG is global, so no country or device currency is threaded into these calls. */
class GogSourceAdapter(private val service: GogService) : GogSource {
    override suspend fun fetchDeals(limit: Int) = service.fetchDeals(limit)
    override suspend fun search(term: String, limit: Int) = service.search(term, limit)
    override suspend fun probePageTitle(slug: String) = service.probePageTitle(slug)
    override suspend fun fetchGameDetails(identity: GameIdentity) = service.fetchGameDetails(identity)
    override fun pageUrl(identity: GameIdentity) = service.pageUrl(identity)
    override fun toDeal(product: GogProduct) = service.toDeal(product)
}

class EpicSourceAdapter(private val service: EpicService) : EpicSource {
    override suspend fun fetchFreeGames(country: String) = service.fetchFreeGames(country)
    override fun pageUrl(identity: GameIdentity) = service.pageUrl(identity)
}
