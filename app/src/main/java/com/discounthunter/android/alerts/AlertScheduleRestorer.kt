package com.discounthunter.android.alerts

import android.content.BroadcastReceiver
import android.content.Context
import com.discounthunter.android.DiscountHunterApplication
import com.discounthunter.android.diagnostics.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Restores the alarm heartbeat after a reboot or an app update.
 *
 * Both manifest receivers delegate here so the logic stays in one place. They deliberately differ
 * in exposure: `BOOT_COMPLETED` needs an exported receiver, while `MY_PACKAGE_REPLACED` is handled
 * by a non-exported one so no other app can send it. [restore] does not care which one called it.
 */
internal object AlertScheduleRestorer {

    /**
     * @param receiver the calling receiver, used only for `goAsync()`.
     * @param context the receiver's context; the application context is used for all long-lived work.
     */
    fun restore(receiver: BroadcastReceiver, context: Context) {
        AppLog.i("Alerts: the device started, restoring the check schedule")
        val app = context.applicationContext as? DiscountHunterApplication
        val container = app?.container
        if (app == null || container == null) {
            // The container is created in Application.onCreate, which runs before a manifest
            // receiver. This is therefore an unexpected state, not a normal one; the periodic
            // worker is persisted and will still run.
            AppLog.w("Alerts: the container is not ready, so the schedule was not restored")
            return
        }

        // The work is queued rather than done inline: on a boot broadcast the device may still be
        // finishing its own start-up, and a network call then would be competing with everything
        // else the system is doing. `goAsync` gives the DataStore read the same window the
        // broadcast itself has.
        //
        // The pending result is finished explicitly in `finally`. `goAsync()` returns null when the
        // receiver was started outside a broadcast (only possible in a test), hence the safe call.
        val pending = runCatching { receiver.goAsync() }.getOrNull()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val enabled = runCatching {
                    // The broadcast has about ten seconds. A DataStore read is normally
                    // instantaneous, but this is a boot-time broadcast competing with the rest of
                    // the system's start-up, so it gets a bound rather than the whole window.
                    withTimeoutOrNull(8_000) { container.settings.settings.first() }
                }.getOrNull()?.saleAlertsEnabled
                when (enabled) {
                    true -> {
                        AlertNotifier(app, container.fxRates).ensureChannels()
                        // Forced: the system cleared every alarm when it rebooted or replaced the
                        // package, so there is nothing here to push back.
                        DealAlertScheduler.start(app, forceAlarm = true)
                        // Check soon rather than waiting a full interval: the device may have been
                        // off for days, and a sale could have started and be about to end.
                        DealAlertScheduler.enqueueNow(app)
                        AppLog.i("Alerts: schedule restored after a restart")
                    }

                    false -> {
                        DealAlertScheduler.stop(app)
                        AppLog.i("Alerts: monitoring is off, so nothing was restored")
                    }

                    null -> {
                        // DataStore was too slow inside the broadcast window. The worker re-checks
                        // `saleAlertsEnabled` before doing anything, so arming and queueing are safe
                        // even if the user had turned monitoring off. Leaving the schedule alone
                        // here would cost a full interval of missed alerts on a slow boot.
                        AppLog.w("Alerts: the setting could not be read, restoring by default")
                        AlertNotifier(app, container.fxRates).ensureChannels()
                        DealAlertScheduler.start(app, forceAlarm = true)
                        // Catch-up matters most on exactly this path: the setting is unknown, so the
                        // device may have been off for days. Queue one check; the worker re-reads the
                        // setting before it fetches anything and records MONITORING_OFF if it is off.
                        DealAlertScheduler.enqueueNow(app)
                        AppLog.i("Alerts: the alarm was restored by default after a restart")
                    }
                }
            } catch (error: Throwable) {
                // Nothing can report an exception thrown from a detached coroutine; without this it
                // reaches the thread's default handler and can take the process down on boot.
                AppLog.e("Alerts: could not restore the check schedule after a restart", error)
            } finally {
                pending?.finish()
            }
        }
    }
}
