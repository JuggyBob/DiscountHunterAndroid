package com.discounthunter.android.data.cache

import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.core.model.StoreId
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.util.Locale

/**
 * Snapshots are scoped by region.
 *
 * ## The bug this pins down
 *
 * Steam prices and availability are per-region, but the snapshot file was named after the day
 * alone. A device moving from a US to a GB locale therefore kept being served the US figures, with
 * no in-app way to make a refresh replace them. The region now comes from the device locale rather
 * than a user setting, but it must still be part of the path rather than the file name.
 *
 * A snapshot is only useful as history if it was recorded in the region the device is in.
 */
class SnapshotRegionTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun store(dir: java.io.File) =
        SnapshotStore(dir, UnconfinedTestDispatcher())

    private fun deal(id: String, price: Double) = Deal(
        id = "steam_$id",
        title = "Game $id",
        thumbUrl = "",
        salePrice = price,
        normalPrice = price * 2,
        savingsPercent = 50.0,
        store = StoreId.STEAM,
        identity = GameIdentity(StoreId.STEAM, id),
        storeUrl = "",
    )

    @Test
    fun `a snapshot saved in one region is not served for another`() = runTest {
        val dir = folder.root
        val date = LocalDate.of(2024, 5, 1)
        store(dir).save(date, listOf(deal("1", 9.99)), "US")

        assertNull(store(dir).load(date, "GB"))
    }

    @Test
    fun `each region keeps its own figures`() = runTest {
        val dir = folder.root
        val date = LocalDate.of(2024, 5, 1)
        store(dir).save(date, listOf(deal("1", 9.99)), "US")
        store(dir).save(date, listOf(deal("1", 7.49)), "GB")

        assertEquals(9.99, store(dir).load(date, "US")!!.single().salePrice, 0.001)
        assertEquals(7.49, store(dir).load(date, "GB")!!.single().salePrice, 0.001)
    }

    @Test
    fun `the region folder is named from the country code`() = runTest {
        val dir = folder.root
        store(dir).save(LocalDate.of(2024, 5, 1), listOf(deal("1", 1.0)), "de")

        assertTrue(java.io.File(dir, "DE").isDirectory)
    }

    @Test
    fun `a blank region falls back to the default rather than writing to an empty folder`() = runTest {
        val dir = folder.root
        val date = LocalDate.of(2024, 5, 1)
        store(dir).save(date, listOf(deal("1", 3.0)), "")

        assertEquals(1, store(dir).load(date, "US")?.size)
    }

    @Test
    fun `region folder names are locale independent`() = runTest {
        // "id" must become "ID" on every device; Turkish default folding would produce "İD".
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale("tr", "TR"))
            store(folder.root).save(LocalDate.of(2024, 5, 1), listOf(deal("1", 1.0)), "id")

            assertTrue(java.io.File(folder.root, "ID").isDirectory)
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `price history is region scoped too`() = runTest {
        val dir = folder.root
        val date = LocalDate.of(2024, 5, 1)
        val identity = GameIdentity(StoreId.STEAM, "1")
        store(dir).save(date, listOf(deal("1", 5.0)), "US")

        assertEquals(1, store(dir).priceHistory(identity, "US").size)
        assertEquals(0, store(dir).priceHistory(identity, "DE").size)
    }

    @Test
    fun `price history never mixes regions when both were recorded`() = runTest {
        val dir = folder.root
        val date = LocalDate.of(2024, 5, 1)
        val identity = GameIdentity(StoreId.STEAM, "1")
        val store = store(dir)
        store.save(date, listOf(deal("1", 9.99)), "US")
        store.save(date, listOf(deal("1", 7.49)), "GB")

        assertEquals(9.99, store.priceHistory(identity, "US").single().price, 0.001)
        assertEquals(7.49, store.priceHistory(identity, "GB").single().price, 0.001)
    }

    @Test
    fun `non finite prices are written as json null and read back as nan`() = runTest {
        val dir = folder.root
        val date = LocalDate.of(2024, 5, 1)
        store(dir).save(date, listOf(deal("1", Double.NaN).copy(currencyCode = "GBP")), "US")

        val file = java.io.File(dir, "US").listFiles()!!.first { it.name.endsWith(".json") }
        val text = file.readText()
        // A bare NaN literal is invalid JSON and makes the entire day's file unreadable.
        assertFalse(text.contains("NaN"))
        assertTrue(text.contains("null"))

        val restored = store(dir).load(date, "US")!!.single()
        assertTrue(restored.salePrice.isNaN())
        assertFalse(restored.hasKnownPrice)
        assertFalse(restored.isFree)
        assertEquals("GBP", restored.currencyCode)
    }

    @Test
    fun `a restored card keeps the currency code it was saved with`() = runTest {
        val dir = folder.root
        val date = LocalDate.of(2024, 5, 1)
        store(dir).save(date, listOf(deal("1", 12.5).copy(currencyCode = "EUR")), "US")

        assertEquals("EUR", store(dir).load(date, "US")!!.single().currencyCode)
    }

    @Test
    fun `price history compares prices only within one currency group`() = runTest {
        val dir = folder.root
        val date = LocalDate.of(2024, 5, 1)
        val identity = GameIdentity(StoreId.STEAM, "1")
        val snapshots = store(dir)
        snapshots.save(
            date,
            listOf(
                deal("1", 7.0).copy(currencyCode = "GBP"),
                deal("1", 5.0).copy(currencyCode = "GBP"),
                // 3 USD is numerically smaller but is not comparable against the GBP rows.
                deal("1", 3.0).copy(currencyCode = "USD"),
            ),
            "US",
        )

        val points = snapshots.priceHistory(identity, "US")

        assertEquals(2, points.size)
        assertEquals(5.0, points.first { it.currencyCode == "GBP" }.price, 0.001)
        assertEquals(3.0, points.first { it.currencyCode == "USD" }.price, 0.001)
    }

    @Test
    fun `clearing removes every region`() = runTest {
        val dir = folder.root
        val date = LocalDate.of(2024, 5, 1)
        val snapshots = store(dir)
        snapshots.save(date, listOf(deal("1", 5.0)), "US")
        snapshots.save(date, listOf(deal("1", 6.0)), "GB")

        snapshots.clear()

        assertNull(snapshots.load(date, "US"))
        assertNull(snapshots.load(date, "GB"))
    }
}