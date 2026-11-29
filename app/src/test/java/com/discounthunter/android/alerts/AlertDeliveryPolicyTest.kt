package com.discounthunter.android.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether a check may record what it saw as announced.
 *
 * If the app detected a sale but could not post the notification, the record must not advance:
 * otherwise the news is consumed silently and granting the permission later brings nothing back.
 */
class AlertDeliveryPolicyTest {

    @Test
    fun `nothing to announce means the state is still recorded`() {
        assertTrue(
            AlertDeliveryPolicy.shouldAdvanceState(
                hasAnythingToAnnounce = false,
                posted = 0,
                previouslyInitialised = true,
            ),
        )
    }

    @Test
    fun `a posted announcement advances the state`() {
        assertTrue(
            AlertDeliveryPolicy.shouldAdvanceState(
                hasAnythingToAnnounce = true,
                posted = 1,
                previouslyInitialised = true,
            ),
        )
    }

    @Test
    fun `an announcement that could not be posted is left pending`() {
        assertFalse(
            AlertDeliveryPolicy.shouldAdvanceState(
                hasAnythingToAnnounce = true,
                posted = 0,
                previouslyInitialised = true,
            ),
        )
    }

    @Test
    fun `the first run establishes a baseline even when nothing was posted`() {
        // The first run has no announcements by definition. Without the baseline, every later run
        // would also look like a first run and announce nothing.
        assertTrue(
            AlertDeliveryPolicy.shouldAdvanceState(
                hasAnythingToAnnounce = false,
                posted = 0,
                previouslyInitialised = false,
            ),
        )
    }

    @Test
    fun `a delivered sale advances while an undelivered one stays pending`() {
        // The permission can be revoked in the middle of the post loop. Advancing every fingerprint
        // because one post succeeded would silently consume the ones the user never saw.
        val previous = WatchState(
            initialised = true,
            announcedSales = mapOf("a" to "old-a", "b" to "old-b"),
        )
        val next = WatchState(
            initialised = true,
            announcedSales = mapOf("a" to "new-a", "b" to "new-b"),
        )

        val result = AlertDeliveryPolicy.retainUndelivered(
            next = next,
            previous = previous,
            saleKeys = setOf("a", "b"),
            freeKeys = emptySet(),
            postedKeys = setOf("a"),
        )

        assertEquals("new-a", result.announcedSales["a"])
        assertEquals("old-b", result.announcedSales["b"])
        assertTrue(result.initialised)
    }

    @Test
    fun `an undelivered first-time sale loses its new fingerprint`() {
        val previous = WatchState(initialised = true, announcedSales = mapOf("other" to "f"))
        val next = WatchState(
            initialised = true,
            announcedSales = mapOf("other" to "f", "new" to "g"),
        )

        val result = AlertDeliveryPolicy.retainUndelivered(
            next = next,
            previous = previous,
            saleKeys = setOf("new"),
            freeKeys = emptySet(),
            postedKeys = emptySet(),
        )

        assertFalse(result.announcedSales.containsKey("new"))
        assertEquals("f", result.announcedSales["other"])
    }

    @Test
    fun `an undelivered free game is no longer marked as seen`() {
        val previous = WatchState(initialised = true, seenFreeGames = setOf("older"))
        val next = WatchState(
            initialised = true,
            seenFreeGames = setOf("older", "posted", "missed"),
        )

        val result = AlertDeliveryPolicy.retainUndelivered(
            next = next,
            previous = previous,
            saleKeys = emptySet(),
            freeKeys = setOf("posted", "missed"),
            postedKeys = setOf("posted"),
        )

        assertEquals(setOf("older", "posted"), result.seenFreeGames)
    }

    @Test
    fun `delivered discoveries leave unrelated state changes alone`() {
        // A sale that ended has its fingerprint cleared and an old free game stays seen. Neither was
        // an announcement in this check, so neither may be rolled back by the filtering.
        val previous = WatchState(initialised = true, announcedSales = mapOf("ended" to "f"))
        val next = WatchState(initialised = true, seenFreeGames = setOf("kept"))

        val result = AlertDeliveryPolicy.retainUndelivered(
            next = next,
            previous = previous,
            saleKeys = setOf("new-sale"),
            freeKeys = setOf("new-free"),
            postedKeys = setOf("new-sale", "new-free"),
        )

        assertTrue(result.announcedSales.isEmpty())
        assertEquals(setOf("kept"), result.seenFreeGames)
    }
}
