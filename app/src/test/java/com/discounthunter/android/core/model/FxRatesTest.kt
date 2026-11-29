package com.discounthunter.android.core.model

import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Currency conversion has been removed: the setting now selects a region, and every price is shown
 * in the currency the store actually quoted. These tests pin the *inert* contract that lets old
 * call sites keep compiling without any chance of a silently converted price.
 */
class FxRatesTest {

    private fun rates(
        response: Result<String> = Result.success("""{"base":"USD","rates":{"EUR":0.92}}"""),
        onFetch: () -> Unit = {},
    ) = FxRates(
        io = UnconfinedTestDispatcher(),
        fetch = { onFetch(); response },
    )

    @Test
    fun `ensure never touches the network`() = runTest {
        var fetches = 0
        val fx = rates(onFetch = { fetches++ })

        fx.ensure()
        fx.ensure()
        fx.ensure()

        assertEquals(0, fetches)
        assertTrue(fx.ensure().isEmpty())
    }

    @Test
    fun `convert always returns the amount unchanged`() = runTest {
        val fx = rates()
        fx.ensure()

        assertEquals(10.0, fx.convert(10.0, "USD", "EUR"), 0.0)
        assertEquals(4.99, fx.convert(4.99, "GBP", "USD"), 0.0)
        assertEquals(5.0, fx.convert(5.0, "JPY", "GBP"), 0.0)
        assertTrue(fx.convert(Double.NaN, "USD", "EUR").isNaN())
    }

    @Test
    fun `canConvert is false and isLoaded is always true`() = runTest {
        val fx = rates(response = Result.failure(java.io.IOException("offline")))
        fx.ensure()

        assertFalse(fx.canConvert("USD", "EUR"))
        assertFalse(fx.canConvert("USD", "USD"))
        assertTrue(fx.isLoaded)
    }

    @Test
    fun `no rate date is ever invented`() = runTest {
        val fx = rates()
        fx.ensure()

        assertNull(fx.rateDate)
    }

    @Test
    fun `a malformed rate body has no effect whatsoever`() = runTest {
        val fx = rates(response = Result.success("<html>not json</html>"))
        fx.ensure()

        assertTrue(fx.isLoaded)
        assertNull(fx.rateDate)
        assertEquals(9.99, fx.convert(9.99, "USD", "GBP"), 0.0)
    }
}
