package com.discounthunter.android.core.model

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Retained for source compatibility after the app stopped converting currencies.
 *
 * The currency setting now selects the **region** used for store requests. Every price is shown in
 * the currency the store itself quoted, so there is nothing to convert and no rate to fetch. The
 * class and its methods stay because view models, components and notifications still pass an
 * `FxRates?` through their signatures; all of them are intentionally inert:
 *
 *  * [ensure] performs no network request and returns an empty table;
 *  * [convert] returns the amount unchanged;
 *  * [canConvert] is false and [isLoaded] is true.
 *
 * Callers must never use this class to relabel an amount with a different symbol — that was the bug
 * that produced prices a user could not buy. See [PriceFormat] for the rendering rule.
 */
@Suppress("UNUSED_PARAMETER")
class FxRates(
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val fetch: suspend (String) -> Result<String> = { Result.success("") },
) {

    /** Kept null: no rate is ever fetched, so no rate date can be reported. */
    @Volatile
    var rateDate: java.time.LocalDate? = null
        private set

    /** No-op: no rates are needed or fetched. Returns an empty table for compatibility. */
    suspend fun ensure(maxAgeDays: Long = 1): Map<String, Double> = emptyMap()

    /** Returns [amount] unchanged — the app never converts a price. */
    fun convert(amount: Double, from: String, to: String): Double = amount

    /** False: no cross-currency conversion is available. */
    fun canConvert(from: String, to: String): Boolean = false

    /** True: nothing needs loading, so callers must not gate prices on this flag. */
    val isLoaded: Boolean get() = true
}
