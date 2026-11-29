package com.discounthunter.android.alerts

import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The delivery rules that decide whether a discovery is consumed.
 *
 * All of these are pure decisions, so the cases that used to lose notifications can be tested
 * without an Activity, a NotificationManager or a clock.
 */
class AlertDeliveryRulesTest {

    @Test
    fun `a silenced channel is blocked but an unknown one is not`() {
        assertTrue(channelBlocked(NotificationManager.IMPORTANCE_NONE))
        assertFalse(channelBlocked(NotificationManager.IMPORTANCE_HIGH))
        assertFalse(channelBlocked(null))
    }

    @Test
    fun `granting notification permission asks for one catch-up check`() {
        assertTrue(NotificationPermissionPolicy.shouldCheckAfterGrant(false, true))
        assertFalse(NotificationPermissionPolicy.shouldCheckAfterGrant(true, true))
        assertFalse(NotificationPermissionPolicy.shouldCheckAfterGrant(false, false))
    }

    @Test
    fun `no usable record makes a start-up check stale`() {
        assertTrue(AlertStaleness.isStale(null, 10_000L, 3_000L))
    }

    @Test
    fun `a recent ordinary check is fresh`() {
        val status = AlertRunStatus(checkedAt = 9_000L, outcome = AlertCheckOutcome.CHECKED)
        assertFalse(AlertStaleness.isStale(status, 10_000L, 3_000L))
    }

    @Test
    fun `an empty feed or a failure is never treated as a fresh check`() {
        val now = 10_000L
        val interval = 60_000L
        listOf(AlertCheckOutcome.FEED_EMPTY, AlertCheckOutcome.FAILED).forEach { outcome ->
            val status = AlertRunStatus(checkedAt = now, outcome = outcome)
            assertTrue(
                "$outcome must not suppress the start-up check",
                AlertStaleness.isStale(status, now, interval),
            )
        }
    }

    @Test
    fun `blocked and monitoring-off results still count as a recent check`() {
        val now = 10_000L
        listOf(AlertCheckOutcome.NOTIFICATIONS_BLOCKED, AlertCheckOutcome.MONITORING_OFF).forEach { outcome ->
            val status = AlertRunStatus(checkedAt = now, outcome = outcome)
            assertFalse(
                "$outcome already decided nothing needed posting",
                AlertStaleness.isStale(status, now, 60_000L),
            )
        }
    }

    @Test
    fun `an old check is stale`() {
        val status = AlertRunStatus(checkedAt = 1_000L, outcome = AlertCheckOutcome.ANNOUNCED)
        assertTrue(AlertStaleness.isStale(status, 10_000L, 3_000L))
    }

    @Test
    fun `notification request codes are unique and stable per key`() {
        val a = AlertNotifier.requestCodeFor("steam:123")
        val b = AlertNotifier.requestCodeFor("steam:456")
        assertTrue("distinct keys must not share a request code", a != b)
        assertEquals(a, AlertNotifier.requestCodeFor("steam:123"))
    }
}
