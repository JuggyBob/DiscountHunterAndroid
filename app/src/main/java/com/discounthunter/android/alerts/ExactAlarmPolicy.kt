package com.discounthunter.android.alerts

import android.os.Build

/**
 * The decisions around Android 12's exact-alarm permission.
 *
 * ## Why this is a separate, pure decision
 *
 * `setExactAndAllowWhileIdle` is the punctual half of the alert schedule: WorkManager's periodic
 * worker is deferrable and Doze pushes it out, so without an exact alarm the check happens only when
 * the system gets around to it — which a user experiences as "notifications arrive when I open the
 * app". On API 31+ the exact alarm needs permission the user must grant in system settings, and the
 * app used to only *query* that permission, never ask for it.
 *
 * Both the one-time request and the choice of exact versus inexact alarm are decided here so they
 * can be tested on the JVM without an `AlarmManager`.
 */
object ExactAlarmPolicy {

    /** The first API level where exact alarms need an explicit permission. */
    const val EXACT_ALARM_API = Build.VERSION_CODES.S

    /** Which AlarmManager call the scheduler should make. */
    enum class AlarmMode {
        EXACT,
        INEXACT,
    }

    /**
     * True when the app should take the user to system settings to allow exact alarms.
     *
     * Asked only once: a user who declined should not be sent there on every launch. The Settings
     * screen keeps a manual action for changing their mind later.
     *
     * @param apiLevel the device's API level (`Build.VERSION.SDK_INT`).
     * @param canScheduleExact whether `AlarmManager.canScheduleExactAlarms()` currently allows it.
     * @param alertsEnabled whether deal alerts are switched on.
     * @param alreadyPrompted whether this request has been shown before.
     */
    fun shouldPrompt(
        apiLevel: Int,
        canScheduleExact: Boolean,
        alertsEnabled: Boolean,
        alreadyPrompted: Boolean,
    ): Boolean =
        apiLevel >= EXACT_ALARM_API &&
            alertsEnabled &&
            !canScheduleExact &&
            !alreadyPrompted

    /**
     * The alarm mode to use for the current device and permission state.
     *
     * Below API 31 exact alarms need no permission, so a device that reports `canScheduleExact ==
     * false` there still arms an exact alarm. On API 31+ a revoked permission falls back to
     * `setAndAllowWhileIdle`: less punctual, but delivered inside a Doze window and requiring no
     * permission. A late notification is better than none.
     */
    fun alarmMode(apiLevel: Int, canScheduleExact: Boolean): AlarmMode =
        if (apiLevel >= EXACT_ALARM_API && !canScheduleExact) AlarmMode.INEXACT else AlarmMode.EXACT

    /**
     * True when returning from the system exact-alarm screen means the alarm must be re-armed.
     *
     * The alarm is only re-armed on the moment the permission actually changes from denied to
     * allowed. An already-allowed flag means the user made no change (or opened the screen for some
     * other reason), and a still-denied flag means the inexact alarm already armed must keep waiting
     * for its next firing. Re-arming on either of those would push the punctual check back by a full
     * interval.
     *
     * @param previouslyAllowed what the platform reported before the settings screen was opened.
     * @param allowedNow what the platform reports after returning from it.
     */
    fun shouldRefreshAfterGrant(previouslyAllowed: Boolean, allowedNow: Boolean): Boolean =
        allowedNow && !previouslyAllowed
}
