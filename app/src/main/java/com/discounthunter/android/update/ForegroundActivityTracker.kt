package com.discounthunter.android.update

import android.app.Activity
import android.app.Application

/**
 * Whether one of this app's activities is resumed right now.
 *
 * The install-status receiver runs in the app process and normally with no activity in front — in
 * particular after a self-update has restarted the process. Android blocks activity starts from
 * such a receiver, so the only safe default is a notification. This tracker is the narrow exception:
 * it makes "the app is foreground" something we can actually demonstrate rather than guess from the
 * receiver's context.
 *
 * Registered from `DiscountHunterApplication.onCreate`.
 */
object ForegroundActivityTracker : Application.ActivityLifecycleCallbacks {

    @Volatile
    var isForeground: Boolean = false
        private set

    private var resumedCount: Int = 0

    @Synchronized
    override fun onActivityResumed(activity: Activity) {
        resumedCount += 1
        isForeground = true
    }

    @Synchronized
    override fun onActivityPaused(activity: Activity) {
        resumedCount = (resumedCount - 1).coerceAtLeast(0)
        isForeground = resumedCount > 0
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
