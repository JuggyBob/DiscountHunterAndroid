package com.discounthunter.android.alerts

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import com.discounthunter.android.MainActivity
import com.discounthunter.android.R
import com.discounthunter.android.core.model.FxRates
import com.discounthunter.android.core.model.GameIdentity
import com.discounthunter.android.core.model.PriceFormat
import com.discounthunter.android.diagnostics.AppLog
import com.discounthunter.android.ui.navigation.Destinations

/**
 * Posts the notifications.
 *
 * ## Two channels, deliberately
 *
 * A sale on something the user saved and a free game are different kinds of news, and a user who
 * wants one often does not want the other. Separate channels let them silence one and keep the
 * other, which is not possible when everything arrives on one channel.
 *
 * ## The content
 *
 * A notification that says "a deal is on" is useless. Every one of these carries the **name**, the
 * **new price** and the **discount**, because that is what the user has to act on — and it says
 * what the price is in, rather than leaving the reader to work it out.
 *
 * Prices are formatted by [PriceFormat] from the store's currency and the current rates, so a
 * converted price is labelled as an estimate there rather than in a hard-coded symbol here.
 *
 * A channel the user has silenced counts as **undelivered**, not delivered: its identity key is
 * left out of [lastPostedKeys] so the discovery is still pending when the channel is re-enabled.
 */
class AlertNotifier(
    private val context: Context,
    /** Rates for prices a store quoted in another currency. Null until they load. */
    private val fx: FxRates? = null,
) {

    private val manager = NotificationManagerCompat.from(context)

    /**
     * The identity keys whose notifications the last [announce] call actually posted.
     *
     * A count is not enough: if three sales were detected and only the first post succeeded (the
     * permission was revoked mid-loop), the caller must still remember the other two so they can be
     * announced later. The worker uses this set to keep undelivered fingerprints out of the saved
     * watch state, while [announce] keeps returning the count for the diagnostics line.
     *
     * Reset on every [announce], so a caller can never mistake keys from an earlier check for keys
     * posted by this one.
     */
    private val postedKeys = mutableSetOf<String>()
    val lastPostedKeys: Set<String> get() = postedKeys.toSet()

    /** Creates the channels. Safe to call repeatedly; the system ignores a duplicate. */
    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val system = context.getSystemService(NotificationManager::class.java) ?: return

        val sales = NotificationChannel(
            CHANNEL_SALES,
            context.getString(R.string.alert_channel_sales),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.alert_channel_sales_description)
            enableVibration(true)
            setShowBadge(true)
        }

        val free = NotificationChannel(
            CHANNEL_FREE,
            context.getString(R.string.alert_channel_free),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.alert_channel_free_description)
            enableVibration(true)
            setShowBadge(true)
        }

        system.createNotificationChannel(sales)
        system.createNotificationChannel(free)
    }

    /** True when the user has allowed notifications at all. */
    fun canPost(): Boolean = hasPermission() && manager.areNotificationsEnabled()

    /** True when notifications are allowed and this particular channel has not been silenced. */
    private fun canPostOn(channel: String): Boolean = canPost() && !isChannelBlocked(channel)

    /**
     * A channel the user set to `IMPORTANCE_NONE` is effectively a delivery failure. Checking it
     * here is what keeps a silenced "Sales" channel from consuming a discovery: the caller only
     * advances watch state for keys in [lastPostedKeys].
     */
    internal fun isChannelBlocked(channel: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val system = context.getSystemService(NotificationManager::class.java) ?: return false
        return channelBlocked(runCatching { system.getNotificationChannel(channel)?.importance }.getOrNull())
    }

    /**
     * The runtime permission check.
     *
     * `areNotificationsEnabled()` alone is not enough on Android 13 and above: the permission has
     * to have been granted, and the system will refuse the post with a `SecurityException` if it
     * has not. Checking it explicitly is also what stops lint — correctly — from assuming the
     * call is safe.
     */
    private fun hasPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    /**
     * Announces everything in [detection].
     *
     * Returns how many notifications were posted, which the log records so a user reporting
     * "I got no notification" can be checked against what the app thought it did.
     */
    fun announce(detection: Detection, currencyCode: String): Int {
        postedKeys.clear()
        ensureChannels()
        if (!canPost()) {
            AppLog.w("Alerts: notifications are disabled, so nothing was announced")
            return 0
        }

        for (sale in detection.sales) {
            if (post(saleNotification(sale, currencyCode), sale.identityKey, CHANNEL_SALES)) {
                postedKeys += sale.identityKey
            }
        }
        for (free in detection.freeGames) {
            if (post(freeNotification(free), free.identityKey, CHANNEL_FREE)) {
                postedKeys += free.identityKey
            }
        }
        val posted = postedKeys.size
        if (posted > 0) {
            postSummary(detection, posted)
            AppLog.i("Alerts: announced $posted notification(s)")
        } else if (detection.hasAnythingToAnnounce) {
            // This used to be reported as a successful announcement even when every post was
            // skipped, which consumed the discovery and made the news unreachable later.
            AppLog.w("Alerts: there was news, but no notification could be posted")
        }
        return posted
    }

    /** True only when the system accepted the notification. */
    private fun post(notification: Notification, tag: String, channel: String): Boolean {
        // Checked here rather than only once at the top of [announce]. The permission can be
        // revoked between the two, and a background job that posts without checking crashes the
        // app rather than skipping a notification. The channel check is per notification: the user
        // can silence "Sales" while leaving "Free games" on, and a silenced channel must not count
        // as a delivered discovery.
        if (!canPostOn(channel)) {
            AppLog.w("Alerts: a notification for $tag was skipped because its channel is blocked")
            return false
        }
        // The explicit catch is not defensive padding. The permission can be revoked between the
        // check above and the call below - the user can do it from system settings while the
        // background job is running - and the system answers that with a SecurityException. In a
        // background job that would be an unhandled exception and a crash report for what is
        // really a revoked permission.
        return try {
            manager.notify(tag, NOTIFICATION_ID, notification)
            true
        } catch (error: SecurityException) {
            AppLog.w("Alerts: the notification permission was revoked: ${error.message}")
            false
        } catch (error: Exception) {
            AppLog.e("Alerts: could not post a notification for $tag", error)
            false
        }
    }

    /**
     * Posts the single group header. Android needs a summary for a group to be collapsible; with
     * only children carrying [GROUP_KEY] the shade shows a pile of unrelated notifications.
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun postSummary(detection: Detection, posted: Int) {
        if (!canPost()) return
        // Put the summary on a channel that actually posted, or the summary itself is silenced.
        val salesPosted = detection.sales.count { it.identityKey in postedKeys }
        val channel = if (salesPosted > 0) CHANNEL_SALES else CHANNEL_FREE
        if (isChannelBlocked(channel)) return
        val summary = builder(channel, context.getString(R.string.app_name))
            .setGroupSummary(true)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.settings_alerts_outcome_announced, posted))
            .setOnlyAlertOnce(true)
            .build()
        runCatching { manager.notify(GROUP_SUMMARY_ID, summary) }
            .onFailure { AppLog.w("Alerts: the group summary could not be posted: ${it.message}") }
    }

    private fun saleNotification(
        sale: SaleAlert,
        currencyCode: String,
    ): Notification {
        val percent = sale.discountPercent.toInt().coerceIn(0, 100)
        val price = PriceFormat.priceWith(sale.price, currencyCode, sale.currencyCode, fx)
        val original = PriceFormat.priceWith(sale.originalPrice, currencyCode, sale.currencyCode, fx)

        val text = if (sale.hasOriginalPrice) {
            context.getString(
                R.string.alert_sale_body,
                price,
                original,
                sale.store.displayName,
            )
        } else {
            context.getString(R.string.alert_sale_body_no_original, price, sale.store.displayName)
        }

        return builder(CHANNEL_SALES, sale.title)
            .setContentTitle(context.getString(R.string.alert_sale_title, sale.title, percent))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openIntent(sale.identity, sale.title))
            .build()
    }

    private fun freeNotification(free: FreeGameAlert): Notification {
        val text = context.getString(R.string.alert_free_body, free.store.displayName)
        return builder(CHANNEL_FREE, free.title)
            .setContentTitle(context.getString(R.string.alert_free_title, free.title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openIntent(free.identity, free.title))
            .build()
    }

    private fun builder(channel: String, title: String): NotificationCompat.Builder =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setGroup(GROUP_KEY)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

    /**
     * Opens the game the notification is about.
     *
     * The game's identity travels in **intent extras**, not in a URI. A URI in a notification's
     * intent was measured arriving with `data == null` — the intent that reached the activity was
     * not the one that had been built — and the notification therefore opened the app without
     * going anywhere. Extras are copied verbatim, so they cannot be dropped like that.
     *
     * The **title** comes along too, and it is not decoration: without it the detail page has to
     * look the game up by name, and for GOG that means a catalogue search, which returns
     * unrelated products for anything but a distinctive title — so the page would show the wrong
     * offer, or none. The title is a hint, never an identity: the id still decides which game this
     * is.
     *
     * A game with no usable identity falls back to opening the app itself, which is better than a
     * notification that does nothing when tapped.
     */
    private fun openIntent(identity: GameIdentity?, title: String): PendingIntent {
        val intent = if (identity != null && identity.id.isNotBlank()) {
            Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(Destinations.EXTRA_STORE, identity.store.name)
                putExtra(Destinations.EXTRA_ID, identity.id)
                if (title.isNotBlank()) putExtra(Destinations.EXTRA_TITLE, title)
            }
        } else {
            Intent(context, MainActivity::class.java)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            requestCodeFor(identity?.key ?: title),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_SALES = "discount_hunter_sales"
        const val CHANNEL_FREE = "discount_hunter_free"

        /** Child notifications share one id and are distinguished by their tag (the identity key). */
        private const val NOTIFICATION_ID = 4200

        /** The group header. A different id from the children, so it is not replaced by them. */
        private const val GROUP_SUMMARY_ID = 4201

        private const val GROUP_KEY = "discount_hunter_alerts"

        /**
         * Stable, collision-free request codes for the content intents.
         *
         * `title.hashCode()` collides easily — two games with similar names can produce the same
         * code, in which case the second PendingIntent silently replaces the first. A process-wide
         * map gives each key one code for the life of the process; codes are reallocated after a
         * process restart, which is harmless because PendingIntents are rebuilt then too.
         */
        private val requestCodes = java.util.concurrent.ConcurrentHashMap<String, Int>()
        private val nextRequestCode = java.util.concurrent.atomic.AtomicInteger(9_000)

        internal fun requestCodeFor(key: String): Int =
            requestCodes.computeIfAbsent(key) { nextRequestCode.getAndIncrement() }
    }
}

/**
 * Pure decision behind the per-channel importance check, so it can be tested without a device.
 *
 * `null` means the channel is unknown (pre-O, or not created yet) and is not treated as blocked.
 */
internal fun channelBlocked(importance: Int?): Boolean =
    importance == NotificationManager.IMPORTANCE_NONE


