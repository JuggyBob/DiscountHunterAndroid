package com.discounthunter.android.alerts

/**
 * Whether the battery-optimization guidance should be shown.
 *
 * The standard `PowerManager.isIgnoringBatteryOptimizations()` flag is not trusted on its own: some
 * manufacturer builds still defer alarms and periodic work even while it reports unrestricted. The
 * flag is therefore used only to avoid nagging a user who has already opted out — guidance is shown
 * when alerts are on *and* the standard API still reports a restriction. Pure so the rule can be
 * tested without a `PowerManager`.
 */
object BatteryOptimizationPolicy {

    /**
     * @param alertsEnabled whether deal alerts are switched on.
     * @param standardApiUnrestricted what `isIgnoringBatteryOptimizations()` reported.
     */
    fun shouldShowGuidance(alertsEnabled: Boolean, standardApiUnrestricted: Boolean): Boolean =
        alertsEnabled && !standardApiUnrestricted
}
