package com.discounthunter.android.alerts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guidance is shown only while alerts are on and the standard API still reports a restriction. A
 * user who has already opted out of battery optimization is not nagged again.
 */
class BatteryOptimizationPolicyTest {

    @Test
    fun `guidance is shown when alerts are enabled and the standard API says restricted`() {
        assertTrue(
            BatteryOptimizationPolicy.shouldShowGuidance(
                alertsEnabled = true,
                standardApiUnrestricted = false,
            ),
        )
    }

    @Test
    fun `guidance is hidden when the standard API reports unrestricted`() {
        assertFalse(
            BatteryOptimizationPolicy.shouldShowGuidance(
                alertsEnabled = true,
                standardApiUnrestricted = true,
            ),
        )
    }

    @Test
    fun `nothing is shown when the feature is off`() {
        assertFalse(
            BatteryOptimizationPolicy.shouldShowGuidance(
                alertsEnabled = false,
                standardApiUnrestricted = false,
            ),
        )
        assertFalse(
            BatteryOptimizationPolicy.shouldShowGuidance(
                alertsEnabled = false,
                standardApiUnrestricted = true,
            ),
        )
    }
}
