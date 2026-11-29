package com.discounthunter.android.data.settings

import java.util.Locale

/**
 * The store region derived from the device, not chosen by the user.
 *
 * Steam and Epic price their catalogues per country, so the app still needs a country to send to
 * those stores. It no longer asks for one: the locale the device is set to is the answer. This keeps
 * every screen — deals, search, detail, wishlist and background alerts — in the same region without
 * a settings write having to ripple through the app.
 *
 * The [currencyCode] / [symbol] pair is a **display hint only**. Store prices are never converted
 * or relabelled (see `PriceFormat`): a GOG row quoted in dollars stays dollars even when the device
 * is in Germany. An arbitrary country we have no symbol for therefore keeps that country and simply
 * carries an empty code and symbol, rather than borrowing one from another region.
 */
data class DeviceRegion(
    /** ISO country code sent to the region-aware stores. Always upper-case. */
    val country: String,
    /** ISO currency code for this region, or empty when we have no mapping. Display only. */
    val currencyCode: String,
    /** Display symbol for [currencyCode], or empty when there is no mapping. */
    val symbol: String,
) {
    companion object {
        const val DEFAULT_COUNTRY = "US"

        private const val UNKNOWN_COUNTRY = "ZZ"
        private const val USD = "USD"
        private const val EUR = "EUR"
        private const val GBP = "GBP"
        private const val DOLLAR = "$"
        private const val EURO = "\u20AC"
        private const val POUND = "\u00A3"

        /** Every eurozone member, so a German device is DE/EUR rather than DE/USD. */
        private val EUROZONE = setOf(
            "AT", "BE", "HR", "CY", "EE", "FI", "FR", "DE", "GR", "IE",
            "IT", "LV", "LT", "LU", "MT", "NL", "PT", "SK", "SI", "ES",
        )

        /**
         * Maps a country code to a region.
         *
         * Blank input and the ISO "unknown region" code `ZZ` fall back to the US. Case is folded
         * with [Locale.ROOT] so a Turkish device does not turn `gb` into `ĠB`.
         */
        fun from(country: String?): DeviceRegion {
            val code = country?.trim()?.uppercase(Locale.ROOT).orEmpty()
            if (code.isEmpty() || code == UNKNOWN_COUNTRY) return default()
            return when (code) {
                DEFAULT_COUNTRY -> DeviceRegion(DEFAULT_COUNTRY, USD, DOLLAR)
                "GB" -> DeviceRegion("GB", GBP, POUND)
                in EUROZONE -> DeviceRegion(code, EUR, EURO)
                else -> DeviceRegion(code, "", "")
            }
        }

        /** Derives the region from a device locale; locales with no country get the US fallback. */
        fun fromLocale(locale: Locale): DeviceRegion = from(locale.country)

        private fun default(): DeviceRegion = DeviceRegion(DEFAULT_COUNTRY, USD, DOLLAR)
    }
}
