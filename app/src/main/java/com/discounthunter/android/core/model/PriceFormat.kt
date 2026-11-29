package com.discounthunter.android.core.model

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Formats store prices without converting them.
 *
 * The currency setting selects a *region*, not a currency to convert into. A price is therefore
 * always rendered in the currency the store actually quoted:
 *
 *  * a known code uses that region's own symbol (`USD` -> `$`, `EUR` -> `€`, `GBP` -> `£`);
 *  * a known code the app has no symbol for is shown as a number followed by its code;
 *  * a blank/unknown code is never given the user's chosen symbol — a positive amount is printed as
 *    a bare number and a missing amount reads "Price unavailable".
 *
 * Free is still free: every store publishes it as `0.00`, and "Free" is a better answer than a
 * formatted zero. Digits use `Locale.US` so a European device does not print `$9,99`.
 *
 * [priceWith] keeps its four-argument signature because components and notifications call it that
 * way. [chosenCode] and [fx] are deliberately ignored: no conversion and no relabelling happens.
 */
@Suppress("UNUSED_PARAMETER")
object PriceFormat {

    /** Plain-text equivalent of `R.string.price_unavailable`, for pure (context-free) formatters. */
    const val UNAVAILABLE_LABEL = "Price unavailable"
    const val BEST_UNAVAILABLE_LABEL = "Best: Price unavailable"

    private const val FREE_LABEL = "Free"
    private const val FREE_EPSILON = 0.001

    /**
     * `DecimalFormat` keeps mutable state between calls, so a single shared instance is not safe on
     * a phone where several coroutines format prices at once. Each thread gets its own instance.
     */
    private val decimals = object : ThreadLocal<DecimalFormat>() {
        override fun initialValue(): DecimalFormat =
            DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    }

    /** Formats [value] with [symbol], "Free" when it is effectively zero. */
    fun price(value: Double, symbol: String): String =
        if (!isKnownPrice(value)) unavailable()
        else if (value <= FREE_EPSILON) FREE_LABEL
        else symbol + decimals.get()!!.format(value)

    /** The honest answer when a store did not quote a usable price. */
    fun unavailable(): String = UNAVAILABLE_LABEL

    /** True for a quoted amount: finite and not negative. NaN is the parsers' "unknown" marker. */
    fun isKnownPrice(value: Double): Boolean =
        !value.isNaN() && !value.isInfinite() && value >= 0.0

    /**
     * Formats a store price for a viewer who chose [chosenCode].
     *
     * No conversion is attempted and the chosen code is never substituted for the store's own:
     * [actualCode] decides the symbol. A blank actual code means the store did not say — the number
     * is shown without a borrowed symbol, or as unavailable when there is no number either.
     */
    fun priceWith(
        value: Double,
        chosenCode: String,
        actualCode: String,
        fx: FxRates?,
    ): String {
        if (!isKnownPrice(value)) return unavailable()
        if (value <= FREE_EPSILON) return FREE_LABEL

        val source = actualCode.trim().uppercase(Locale.US)
        if (source.isEmpty()) {
            // Unknown currency: print the number without inventing a symbol or a code.
            return decimals.get()!!.format(value)
        }
        return symbolFor(source)?.let { it + decimals.get()!!.format(value) }
            ?: (decimals.get()!!.format(value) + " " + source)
    }

    /** Formats a nullable price, returning [unavailable] when it is null or unusable. */
    fun priceOrUnavailable(value: Double?, symbol: String): String =
        if (value == null || !isKnownPrice(value)) unavailable() else price(value, symbol)

    /** The symbol for an ISO code, or null when it is one we do not render specially. */
    fun symbolFor(code: String): String? = when (code.trim().uppercase(Locale.US)) {
        "USD" -> "$"
        "EUR" -> "\u20AC"
        "GBP" -> "\u00A3"
        else -> null
    }

    /** Formats [value] as a bare amount with no currency symbol. */
    fun amount(value: Double): String = decimals.get()!!.format(value)

    /** True when [value] should be presented as free. */
    fun isFree(value: Double): Boolean = isKnownPrice(value) && value <= FREE_EPSILON
}
