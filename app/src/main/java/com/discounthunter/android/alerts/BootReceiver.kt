package com.discounthunter.android.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restores the alert schedule after a boot.
 *
 * This is the only receiver that is exported, and it accepts only `BOOT_COMPLETED`. Package
 * replacement is handled by [PackageReplacedReceiver], which is not exported: `MY_PACKAGE_REPLACED`
 * arrives as a protected broadcast and does not need an exported receiver, while an exported one
 * would also accept a spoofed action from another app. Both delegate to the same logic in
 * [AlertScheduleRestorer].
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        AlertScheduleRestorer.restore(this, context)
    }
}
