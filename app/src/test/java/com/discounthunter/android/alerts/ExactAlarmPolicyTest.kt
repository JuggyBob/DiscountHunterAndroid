package com.discounthunter.android.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When the exact-alarm request is shown, and which AlarmManager mode is used.
 *
 * The defect this guards against: the app *queried* `canScheduleExactAlarms()` but never asked the
 * user, so it silently armed an inexact alarm that Doze deferred until the app was next opened.
 */
class ExactAlarmPolicyTest {

    @Test
    fun `a device that denies the permission is asked once`() {
        assertTrue(
            ExactAlarmPolicy.shouldPrompt(
                apiLevel = 31,
                canScheduleExact = false,
                alertsEnabled = true,
                alreadyPrompted = false,
            ),
        )
    }

    @Test
    fun `a user who has already been asked is not asked again`() {
        assertFalse(
            ExactAlarmPolicy.shouldPrompt(
                apiLevel = 34,
                canScheduleExact = false,
                alertsEnabled = true,
                alreadyPrompted = true,
            ),
        )
    }

    @Test
    fun `nothing is asked when exact alarms already work`() {
        assertFalse(
            ExactAlarmPolicy.shouldPrompt(
                apiLevel = 33,
                canScheduleExact = true,
                alertsEnabled = true,
                alreadyPrompted = false,
            ),
        )
    }

    @Test
    fun `nothing is asked when the feature is off`() {
        assertFalse(
            ExactAlarmPolicy.shouldPrompt(
                apiLevel = 33,
                canScheduleExact = false,
                alertsEnabled = false,
                alreadyPrompted = false,
            ),
        )
    }

    @Test
    fun `nothing is asked below Android 12`() {
        // Exact alarms need no permission before API 31, so there is nothing to request.
        assertFalse(
            ExactAlarmPolicy.shouldPrompt(
                apiLevel = 30,
                canScheduleExact = false,
                alertsEnabled = true,
                alreadyPrompted = false,
            ),
        )
    }

    @Test
    fun `a revoked permission falls back to an inexact alarm on Android 12 plus`() {
        assertEquals(
            ExactAlarmPolicy.AlarmMode.INEXACT,
            ExactAlarmPolicy.alarmMode(apiLevel = 31, canScheduleExact = false),
        )
        assertEquals(
            ExactAlarmPolicy.AlarmMode.INEXACT,
            ExactAlarmPolicy.alarmMode(apiLevel = 35, canScheduleExact = false),
        )
    }

    @Test
    fun `a granted permission and older devices use an exact alarm`() {
        assertEquals(
            ExactAlarmPolicy.AlarmMode.EXACT,
            ExactAlarmPolicy.alarmMode(apiLevel = 34, canScheduleExact = true),
        )
        assertEquals(
            ExactAlarmPolicy.AlarmMode.EXACT,
            ExactAlarmPolicy.alarmMode(apiLevel = 30, canScheduleExact = false),
        )
    }

    @Test
    fun `the request is still made when notifications were already allowed`() {
        // The decision deliberately has no notification-permission input: users who granted
        // notifications earlier never entered the old POST_NOTIFICATIONS granted callback.
        assertTrue(
            ExactAlarmPolicy.shouldPrompt(
                apiLevel = 34,
                canScheduleExact = false,
                alertsEnabled = true,
                alreadyPrompted = false,
            ),
        )
    }

    @Test
    fun `the alarm is re-armed only when the permission changes from denied to allowed`() {
        assertTrue(
            ExactAlarmPolicy.shouldRefreshAfterGrant(
                previouslyAllowed = false,
                allowedNow = true,
            ),
        )
        // No change, or a revoke: re-arming would push the punctual check back by an hour.
        assertFalse(
            ExactAlarmPolicy.shouldRefreshAfterGrant(
                previouslyAllowed = false,
                allowedNow = false,
            ),
        )
        assertFalse(
            ExactAlarmPolicy.shouldRefreshAfterGrant(
                previouslyAllowed = true,
                allowedNow = true,
            ),
        )
        assertFalse(
            ExactAlarmPolicy.shouldRefreshAfterGrant(
                previouslyAllowed = true,
                allowedNow = false,
            ),
        )
    }
}
