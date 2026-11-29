package com.discounthunter.android.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restores the alert schedule after this application is replaced by a new version.
 *
 * Deliberately **not exported**: only the system delivers `MY_PACKAGE_REPLACED`, so there is no
 * reason for an external app to be able to start this receiver. The boot path needs an exported
 * receiver and lives in [BootReceiver]; both share [AlertScheduleRestorer].
 */
class PackageReplacedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        AlertScheduleRestorer.restore(this, context)
    }
}
