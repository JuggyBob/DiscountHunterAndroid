package com.discounthunter.android.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/**
 * The region is a property of the device, not a user preference.
 *
 * These tests pin the mapping used by every screen and by the background worker. In particular a
 * eurozone country keeps its *real* country (so Steam still gets `DE`, not a generic `EUR`) while
 * the display symbol is the euro; no price is ever converted as a result.
 */
class DeviceRegionTest {

    private val dollar = "$"
    private val euro = "\u20AC"
    private val pound = "\u00A3"

    @Test
    fun `the united states map to dollars`() {
        assertEquals(DeviceRegion("US", "USD", dollar), DeviceRegion.from("US"))
    }

    @Test
    fun `great britain keeps its country and uses pounds`() {
        val region = DeviceRegion.from("GB")

        assertEquals("GB", region.country)
        assertEquals("GBP", region.currencyCode)
        assertEquals(pound, region.symbol)
    }

    @Test
    fun `every eurozone country keeps its real country but uses euros`() {
        val eurozone = listOf(
            "DE", "AT", "BE", "ES", "FI", "FR", "IE", "IT", "NL", "PT",
            "HR", "CY", "EE", "GR", "LV", "LT", "LU", "MT", "SK", "SI",
        )

        eurozone.forEach { country ->
            val region = DeviceRegion.from(country)
            assertEquals("country must survive the currency mapping", country, region.country)
            assertEquals("EUR", region.currencyCode)
            assertEquals(euro, region.symbol)
        }
    }

    @Test
    fun `blank null and the unknown region code fall back to the united states`() {
        val fallback = DeviceRegion("US", "USD", dollar)

        assertEquals(fallback, DeviceRegion.from(null))
        assertEquals(fallback, DeviceRegion.from(""))
        assertEquals(fallback, DeviceRegion.from("   "))
        assertEquals(fallback, DeviceRegion.from("zz"))
        assertEquals(fallback, DeviceRegion.from("ZZ"))
    }

    @Test
    fun `case folding uses the root locale`() {
        val original = Locale.getDefault()
        try {
            // A Turkish locale upper-cases 'g' to 'İ'; the ISO code must not be corrupted by it.
            Locale.setDefault(Locale("tr", "TR"))
            assertEquals(DeviceRegion("GB", "GBP", pound), DeviceRegion.from("gb"))
            assertEquals(DeviceRegion("DE", "EUR", euro), DeviceRegion.from(" de "))
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `an arbitrary country keeps its code but borrows no symbol`() {
        val region = DeviceRegion.from("JP")

        assertEquals("JP", region.country)
        assertEquals("", region.currencyCode)
        assertEquals("", region.symbol)
    }

    @Test
    fun `a locale with no country falls back to the united states`() {
        assertEquals(DeviceRegion("US", "USD", dollar), DeviceRegion.fromLocale(Locale("en")))
    }

    @Test
    fun `a locale supplies its country to the same mapping`() {
        assertEquals(DeviceRegion("GB", "GBP", pound), DeviceRegion.fromLocale(Locale.UK))
        assertEquals(DeviceRegion("DE", "EUR", euro), DeviceRegion.fromLocale(Locale.GERMANY))
        assertEquals(DeviceRegion("US", "USD", dollar), DeviceRegion.fromLocale(Locale.US))
    }
}
