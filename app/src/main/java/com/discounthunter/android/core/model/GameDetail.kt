package com.discounthunter.android.core.model

import com.discounthunter.android.core.text.TitleKey
import java.util.Locale

data class PriceOverview(
    val finalPrice: Double,
    val initialPrice: Double,
    val discountPercent: Int,
    val currency: String,
) {
    val hasDiscount: Boolean get() = discountPercent > 0 && initialPrice > finalPrice
}

/** One row of the "best price across stores" table. */
data class StoreOffer(
    val store: StoreId,
    val price: Double,
    val retailPrice: Double,
    val savingsPercent: Double,
    val url: String,
    /** Present for Epic rows so the store deep link can be built. */
    val slug: String = "",
    /**
     * The currency this offer is actually quoted in, when the store said (e.g. `"GBP"`).
     *
     * Blank means the store did not report one — never "use the user's symbol". The UI prints such
     * a number without a borrowed symbol. NaN in [price] means no price was published at all.
     */
    val currencyCode: String = "",
) {
    /** False for NaN/negative amounts; unknown-price offers never win [GameDetail.bestOffer]. */
    val hasKnownPrice: Boolean get() = PriceFormat.isKnownPrice(price)

    /** NaN/negative with a 100% badge still means "Price unavailable", not free. */
    val isFree: Boolean get() = hasKnownPrice && price <= Deal.FREE_EPSILON

    val showsRetailPrice: Boolean get() = retailPrice > price + Deal.PRICE_EPSILON

    val savingsLabel: String
        get() = if (isFree) "-100%" else "-${savingsPercent.toInt().coerceIn(0, 100)}%"
}

/**
 * Everything a game's detail page needs, merged from the stores that actually answered.
 *
 * [identity] is the identity the page is *about*. Every entry in [screenshots] and [trailers] is
 * guaranteed to be owned by [acceptedIdentities], which is the set the assembler positively
 * verified — either the game is natively on that store, or the store's own search returned a
 * result that [com.discounthunter.android.core.text.TitleMatcher] proved is the same product.
 */
data class GameDetail(
    val identity: GameIdentity?,
    /** Every identity positively matched to this game, across all stores. */
    val acceptedIdentities: Set<GameIdentity>,
    val title: String,
    val heroUrl: String,
    val shortDescription: String,
    val aboutText: String,
    val minimumRequirements: String,
    val recommendedRequirements: String,
    val developers: List<String>,
    val publishers: List<String>,
    val releaseDate: String,
    val genres: List<String>,
    val categories: List<String>,
    val features: List<String>,
    val price: PriceOverview?,
    val isFreeToPlay: Boolean,
    val screenshots: List<Screenshot>,
    val trailers: List<Trailer>,
    val offers: List<StoreOffer>,
    /** Human-readable names of the sources that contributed, shown on the detail page. */
    val sources: List<String>,
    val storeUrls: Map<StoreId, String>,
    val steamAppId: Int?,
    val gogSlug: String,
    val epicSlug: String,
    val epicUpcoming: Boolean,
) {
    /**
     * The cheapest offer inside the same currency band, with no conversion.
     *
     * There is no conversion any more: [target] and [fx] are accepted only so existing callers keep
     * compiling. Raw amounts are only meaningful against other amounts quoted in the same currency,
     * so offers are grouped by [StoreOffer.currencyCode] before prices are compared; different codes
     * are ordered by the code itself rather than by incomparable numbers. Offers whose price is
     * unknown (NaN or negative) never win, and a genuinely free offer leads the rest. Ties break on
     * the store so the result is stable.
     */
    @Suppress("UNUSED_PARAMETER")
    fun bestOffer(target: String = "USD", fx: FxRates? = null): StoreOffer? =
        offers.filter { it.hasKnownPrice }.minWithOrNull(
            compareBy<StoreOffer>(
                { if (it.isFree) 0 else 1 },
                { it.currencyCode.trim().uppercase(Locale.US) },
                { it.price },
                { it.store.ordinal },
            ),
        )

    /**
     * True when at least one store actually told us something about this game.
     *
     * A detail page must never render as a bare title with nothing under it. When every store
     * either has no record of the game or failed to answer, this is false and the page says so
     * explicitly rather than implying the game simply has no screenshots.
     */
    val hasAnyContent: Boolean
        get() = shortDescription.isNotBlank() || aboutText.isNotBlank() ||
            screenshots.isNotEmpty() || trailers.isNotEmpty() ||
            developers.isNotEmpty() || publishers.isNotEmpty() ||
            releaseDate.isNotBlank() || genres.isNotEmpty() || categories.isNotEmpty() ||
            features.isNotEmpty() || price != null || offers.isNotEmpty()
    /** The store a star pressed on this page is attributed to. */
    val primaryStore: StoreId
        get() = when {
            steamAppId != null && steamAppId > 0 -> StoreId.STEAM
            gogSlug.isNotBlank() -> StoreId.GOG
            epicSlug.isNotBlank() -> StoreId.EPIC
            else -> StoreId.STEAM
        }

    val webUrl: String
        get() = StoreId.MAJOR.firstNotNullOfOrNull { storeUrls[it] }.orEmpty()

    val wishlistKey: String
        get() = identity?.let { TitleKey.exact(it.store, null, it.id, title) }
            ?: TitleKey.exact(primaryStore, steamAppId, gogSlug.ifBlank { epicSlug }, title)

    val titleKey: String get() = TitleKey.normalize(title)

    /** Best-effort reference used to open this game again from the wishlist. */
    fun toReference(): GameReference = GameReference(
        identity = identity ?: GameIdentity(primaryStore, steamAppId?.toString() ?: gogSlug.ifBlank { epicSlug }),
        title = title,
        thumbUrl = heroUrl,
    )
}

/**
 * A stable pointer to a game, handed to the detail screen when the user taps a row.
 *
 * Navigation carries this rather than the display title, so the detail page always knows *which*
 * game it is about even while it is still loading, and so a stale title can never be mistaken for
 * the game's identity.
 */
data class GameReference(
    val identity: GameIdentity,
    val title: String,
    val thumbUrl: String = "",
    /** The store URL the user tapped, when the row had one. */
    val originUrl: String = "",
) {
    val store: StoreId get() = identity.store

    /** Best URL we can offer before (or without) loading the full detail. */
    val fallbackUrl: String get() = originUrl.ifBlank {
        when (identity.store) {
            StoreId.STEAM -> "https://store.steampowered.com/app/${identity.id}/"
            StoreId.GOG -> "https://www.gog.com/en/game/${identity.id}"
            StoreId.EPIC -> "https://store.epicgames.com/en-US/p/${identity.id}"
        }
    }
}
