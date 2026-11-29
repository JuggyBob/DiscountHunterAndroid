package com.discounthunter.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prices are shown in the currency the store quoted — no conversion, no relabelling.
 *
 * The device locale selects a region for store requests. It is *not* an instruction to print a
 * different symbol over the same number: that is how a GOG dollar price became "€0.49". These tests
 * pin the region-only rules that replaced the old conversion assertions; the `chosenCode` argument
 * is now the device region's code and is deliberately ignored by [PriceFormat.priceWith].
 */
class PriceCurrencyTest {

    private val dollar = "$"
    private val euro = "\u20AC"
    private val pound = "\u00A3"
    private val fx = FxRates()

    @Test
    fun `a known code uses that region's symbol`() {
        assertEquals("$9.99", PriceFormat.priceWith(9.99, "GBP", "USD", fx))
        assertEquals("\u20AC9.99", PriceFormat.priceWith(9.99, "USD", "EUR", fx))
        assertEquals("\u00A39.99", PriceFormat.priceWith(9.99, "EUR", "GBP", fx))
    }

    @Test
    fun `the chosen code never changes the symbol`() {
        // The old code converted 0.49 USD to ~€0.45. Now the euro user still sees the quoted dollars.
        assertEquals("$0.49", PriceFormat.priceWith(0.49, "EUR", "USD", fx))
        assertEquals("$0.49", PriceFormat.priceWith(0.49, "GBP", "USD", null))
    }

    @Test
    fun `there is no conversion marker`() {
        val shown = PriceFormat.priceWith(0.49, "EUR", "USD", fx)
        assertTrue("no tilde estimate marker", !shown.startsWith("~"))
        assertTrue("no fabricated converted amount", shown.contains("0.49"))
    }

    @Test
    fun `a blank code is neither relabelled nor given a borrowed symbol`() {
        // A positive amount with no code is printed bare; the user's symbol is never borrowed.
        assertEquals("9.99", PriceFormat.priceWith(9.99, "EUR", "", fx))
        assertEquals("9.99", PriceFormat.priceWith(9.99, "USD", "  ", fx))
    }

    @Test
    fun `a missing or unusable amount is unavailable`() {
        assertEquals(PriceFormat.unavailable(), PriceFormat.priceWith(Double.NaN, "EUR", "", fx))
        assertEquals(PriceFormat.unavailable(), PriceFormat.priceWith(-1.0, "EUR", "", fx))
        assertEquals(PriceFormat.unavailable(), PriceFormat.priceWith(Double.NaN, "EUR", "USD", fx))
        assertEquals("Price unavailable", PriceFormat.unavailable())
    }

    @Test
    fun `a free price never grows a currency suffix`() {
        assertEquals("Free", PriceFormat.priceWith(0.0, "EUR", "USD", fx))
        assertEquals("Free", PriceFormat.priceWith(0.0, "USD", "", null))
        assertEquals("Free", PriceFormat.price(0.0001, dollar))
    }

    @Test
    fun `an unknown currency code shows the code rather than a borrowed symbol`() {
        assertEquals("5.00 JPY", PriceFormat.priceWith(5.0, "USD", "JPY", fx))
        assertEquals("5.00 JPY", PriceFormat.priceWith(5.0, "EUR", "jpy", fx))
    }

    @Test
    fun `case and whitespace in the store code are tolerated`() {
        assertEquals("$0.49", PriceFormat.priceWith(0.49, "EUR", " usd ", fx))
    }

    @Test
    fun `symbols resolve for the currencies the app offers`() {
        assertEquals("$", PriceFormat.symbolFor("USD"))
        assertEquals(euro, PriceFormat.symbolFor("EUR"))
        assertEquals(pound, PriceFormat.symbolFor("GBP"))
        assertEquals(null, PriceFormat.symbolFor("CHF"))
    }

    @Test
    fun `grouping and decimals stay locale independent`() {
        assertEquals("$1,234.56", PriceFormat.priceWith(1234.56, "USD", "USD", fx))
        assertEquals("1,234.56", PriceFormat.priceWith(1234.56, "USD", "", fx))
    }

    @Test
    fun `priceOrUnavailable is honest about null and NaN`() {
        assertEquals(PriceFormat.unavailable(), PriceFormat.priceOrUnavailable(null, dollar))
        assertEquals(PriceFormat.unavailable(), PriceFormat.priceOrUnavailable(Double.NaN, dollar))
        assertEquals("$9.99", PriceFormat.priceOrUnavailable(9.99, dollar))
    }
}
