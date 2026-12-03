package com.discounthunter.android.domain.logic

import com.discounthunter.android.domain.model.PriceInfo
import com.discounthunter.android.domain.model.StoreOffer
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

data class BestOfferComparisonResult(
  val bestOffer: StoreOffer?,
  val hasCurrencyMismatch: Boolean,
)

/**
 * Compares prices across stores fairly while accounting for currency differences and confirmed freebies.
 */
object PriceComparator {

  // Approximate reference rates vs USD used ONLY for relative ranking when two stores return
  // different currencies (e.g. fallback regional currency). Displayed prices always retain original currency.
  private val approxUsdPerUnit =
    mapOf(
      "USD" to 1.0,
      "EUR" to 1.08,
      "GBP" to 1.27,
      "CAD" to 0.72,
      "AUD" to 0.65,
      "PLN" to 0.25,
      "BRL" to 0.18,
      "JPY" to 0.0066,
    )

  fun pickBestOffer(offers: List<StoreOffer>): BestOfferComparisonResult {
    val pricedOffers = offers.filter { it.price != null }
    if (pricedOffers.isEmpty()) {
      return BestOfferComparisonResult(
        bestOffer = offers.firstOrNull(),
        hasCurrencyMismatch = false,
      )
    }

    val freeOffer = pricedOffers.firstOrNull { it.price?.isConfirmedFree == true }
    if (freeOffer != null) {
      return BestOfferComparisonResult(bestOffer = freeOffer, hasCurrencyMismatch = false)
    }

    val currencies = pricedOffers.mapNotNull { it.price?.currencyCode }.distinct()
    val hasMismatch = currencies.size > 1

    val best =
      pricedOffers.minWithOrNull(
        compareBy<StoreOffer> { offer ->
          val price = offer.price!!
          if (!hasMismatch) {
            price.amountMinorUnits.toDouble()
          } else {
            toApproxUsdMinor(price)
          }
        }.thenByDescending { it.price?.discountPercent ?: 0 }
      )

    return BestOfferComparisonResult(bestOffer = best, hasCurrencyMismatch = hasMismatch)
  }

  private fun toApproxUsdMinor(price: PriceInfo): Double {
    val major =
      if (price.currencyCode.equals("JPY", ignoreCase = true)) {
        price.amountMinorUnits.toDouble()
      } else {
        price.amountMinorUnits / 100.0
      }
    val rate = approxUsdPerUnit[price.currencyCode.uppercase(Locale.US)] ?: 1.0
    return major * rate * 100.0
  }

  @JvmOverloads
  fun formatCurrency(
    amountMinorUnits: Long,
    currencyCode: String,
    decimals: Int? = null,
  ): String {
    if (amountMinorUnits <= 0L) return "Free"
    val upperCurrency = currencyCode.uppercase(Locale.US)
    val resolvedDecimals = (decimals ?: if (upperCurrency == "JPY") 0 else 2).coerceIn(0, 4)
    val majorValue =
      if (resolvedDecimals == 0) {
        BigDecimal(amountMinorUnits)
      } else {
        BigDecimal(amountMinorUnits).divide(
          BigDecimal.TEN.pow(resolvedDecimals),
          resolvedDecimals,
          RoundingMode.HALF_UP,
        )
      }

    return try {
      val format = NumberFormat.getCurrencyInstance(Locale.US)
      format.currency = Currency.getInstance(upperCurrency)
      format.maximumFractionDigits = resolvedDecimals
      format.minimumFractionDigits = resolvedDecimals
      format.format(majorValue)
    } catch (_: Exception) {
      "$majorValue $upperCurrency"
    }
  }
}
