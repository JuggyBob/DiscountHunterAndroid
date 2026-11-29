package com.discounthunter.android.data.gog

import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.core.model.Screenshot
import com.discounthunter.android.core.model.Trailer
import com.discounthunter.android.core.model.TrailerKind

/** One product from the GOG catalogue. */
data class GogProduct(
    val identity: GameIdentity,
    val title: String,
    val thumbUrl: String,
    val url: String,
    /** NaN when the catalogue did not publish an amount — never replaced with a fabricated zero. */
    val price: Double,
    /** NaN when the catalogue did not publish a regular price. */
    val basePrice: Double,
    val discountPercent: Double,
    /**
     * The currency GOG actually quoted this in, taken from its own `finalMoney.currency` field.
     *
     * Blank stays blank: the catalogue is not asked to re-quote, and a blank code is never relabelled
     * with the user's chosen symbol. NaN prices and blank codes are both rendered honestly by
     * [com.discounthunter.android.core.model.PriceFormat].
     */
    val currencyCode: String = "",
) {
    val hasDiscount: Boolean get() = price <= 0.0 || discountPercent >= 1.0
}

/** Scraped GOG game-page content. */
data class GogGameDetails(
    val descriptionHtml: String = "",
    val overviewHtml: String = "",
    val requirementsMinimum: String = "",
    val requirementsRecommended: String = "",
    val screenshots: List<Screenshot> = emptyList(),
    val trailers: List<Trailer> = emptyList(),
    val features: List<String> = emptyList(),
) {
    val hasContent: Boolean
        get() = descriptionHtml.isNotBlank() || overviewHtml.isNotBlank() ||
            requirementsMinimum.isNotBlank() || screenshots.isNotEmpty() || trailers.isNotEmpty()
}
