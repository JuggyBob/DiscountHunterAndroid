package com.discounthunter.android.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.discounthunter.android.R
import com.discounthunter.android.diagnostics.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Receives the outcome of an installation.
 *
 * The result arrives as a broadcast from the system, and the application's own copy of it is
 * published on [InstallResults] (and persisted by [InstallResultsStore], because the app may be
 * killed by the very update being installed).
 */
class InstallStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MIN_VALUE)
        // The message is supplied by the system installer, but this receiver is exported to the
        // system only and a sent-in extra is still untrusted input. Cap it before it reaches a log
        // line or a persisted failure reason so one broadcast cannot grow either without bound.
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            .orEmpty()
            .take(MAX_MESSAGE_LENGTH)
        val sessionId = intent.getIntExtra(EXTRA_SESSION_ID, -1)

        when (classifyStatus(status)) {
            InstallOutcome.SUCCESS -> {
                AppLog.i("Updates: the update was installed (session $sessionId)")
                InstallResultsStore.save(InstallResults.State.Completed)
            }

            InstallOutcome.PENDING_USER_ACTION ->
                onPendingUserAction(context, intent, message, sessionId)

            InstallOutcome.FAILURE -> {
                AppLog.w("Updates: the installation failed: $message")
                InstallResultsStore.save(
                    InstallResults.State.Failed(message.ifBlank { "The installation failed." }),
                )
            }

            InstallOutcome.UNKNOWN -> AppLog.i("Updates: the installation reported status $status")
        }
    }

    /**
     * Hands the system's confirmation intent to the user.
     *
     * Starting an Activity from a BroadcastReceiver is a background activity launch on modern
     * Android, and it is silently blocked unless the app is demonstrably in the foreground. The old
     * code called `startActivity` and reported success whether or not it worked, which is why the
     * install appeared to hang forever. The normal path is therefore a **notification**: tapping a
     * notification is a BAL exemption, so the confirmation really opens.
     */
    private fun onPendingUserAction(context: Context, intent: Intent, message: String, sessionId: Int) {
        val confirmation = IntentCompat.getParcelableExtra(
            intent,
            Intent.EXTRA_INTENT,
            Intent::class.java,
        )
        val notifier = UpdateConfirmationNotifier(context)
        val delivery = chooseConfirmationDelivery(
            isForeground = ForegroundActivityTracker.isForeground,
            hasConfirmationIntent = confirmation != null,
            canPostNotification = notifier.canPost(),
        )

        if (confirmation != null && delivery == ConfirmationDelivery.DIRECT) {
            val started = try {
                context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (error: Exception) {
                AppLog.w("Updates: the installation confirmation could not be shown", error)
                false
            }
            if (started) {
                AppLog.i("Updates: the installation is waiting for an in-app confirmation")
                InstallResultsStore.save(
                    InstallResults.State.RequiresConfirmation(
                        "Confirm the installation to finish the update.",
                    ),
                )
                return
            }
            // A foreground start can still fail (no handler, restriction change). Fall back to the
            // notification rather than declaring the update lost.
        }

        if (confirmation != null &&
            (delivery == ConfirmationDelivery.NOTIFICATION || delivery == ConfirmationDelivery.DIRECT)
        ) {
            postConfirmation(notifier, confirmation, sessionId)
            return
        }

        // No confirmation intent, no foreground start and no usable notification: there is no way
        // left to finish the installation. This is terminal, not "awaiting".
        AppLog.w("Updates: the installation could not be confirmed: $message")
        InstallResultsStore.save(
            InstallResults.State.Failed(
                message.ifBlank { "The installation could not be confirmed." },
            ),
        )
    }

    private fun postConfirmation(
        notifier: UpdateConfirmationNotifier,
        confirmation: Intent,
        sessionId: Int,
    ) {
        if (notifier.show(confirmation, sessionId)) {
            InstallResultsStore.save(
                InstallResults.State.RequiresConfirmation(
                    "Open the notification to confirm the installation.",
                ),
            )
        } else {
            InstallResultsStore.save(
                InstallResults.State.Failed(
                    "Notifications are off, so the installation could not be confirmed. " +
                        "Allow notifications and try the update again.",
                ),
            )
        }
    }

    companion object {
        const val ACTION_STATUS = "com.discounthunter.android.action.INSTALL_STATUS"
        const val EXTRA_SESSION_ID = "session_id"
    }
}

/** Upper bound for a status message copied into a log line or a persisted failure reason. */
private const val MAX_MESSAGE_LENGTH = 300

/** The meaningful groups of package-installer statuses. */
internal enum class InstallOutcome { SUCCESS, PENDING_USER_ACTION, FAILURE, UNKNOWN }

/**
 * Maps a `PackageInstaller` status to a group.
 *
 * Every failure code is greater than or equal to [PackageInstaller.STATUS_FAILURE] — invalid APK,
 * conflict, storage, permissions, blocked, incompatible and any future failure code — so a single
 * comparison covers all of them.
 */
internal fun classifyStatus(status: Int): InstallOutcome = when {
    status == PackageInstaller.STATUS_SUCCESS -> InstallOutcome.SUCCESS
    status == PackageInstaller.STATUS_PENDING_USER_ACTION -> InstallOutcome.PENDING_USER_ACTION
    status >= PackageInstaller.STATUS_FAILURE -> InstallOutcome.FAILURE
    else -> InstallOutcome.UNKNOWN
}

/** How the confirmation screen can be reached, decided without touching Android APIs. */
internal enum class ConfirmationDelivery { DIRECT, NOTIFICATION, NONE }

/**
 * The notification is the default. A direct start is allowed only when the app is demonstrably
 * foreground — that is the one case where a background activity launch is not blocked.
 */
internal fun chooseConfirmationDelivery(
    isForeground: Boolean,
    hasConfirmationIntent: Boolean,
    canPostNotification: Boolean,
): ConfirmationDelivery = when {
    !hasConfirmationIntent -> ConfirmationDelivery.NONE
    isForeground -> ConfirmationDelivery.DIRECT
    canPostNotification -> ConfirmationDelivery.NOTIFICATION
    else -> ConfirmationDelivery.NONE
}

/** Posts the one notification that lets the user finish an update. */
private class UpdateConfirmationNotifier(context: Context) {

    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)

    /** True only when a notification can actually be posted right now. */
    fun canPost(): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED) && manager.areNotificationsEnabled()

    fun show(confirmation: Intent, sessionId: Int): Boolean {
        if (!canPost()) return false
        ensureChannel()

        // Wrapping the system's confirmation intent in an immutable PendingIntent is what makes a
        // notification tap a BAL exemption. A mutable one is unnecessary here and is rejected by
        // newer Android versions for a non-system sender.
        val contentIntent = PendingIntent.getActivity(
            appContext,
            sessionId,
            confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Update ready to install")
            .setContentText("Open this notification to confirm the installation.")
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()

        return try {
            manager.notify(NOTIFICATION_ID, notification)
            true
        } catch (error: SecurityException) {
            AppLog.w("Updates: notification permission was revoked before the update confirmation", error)
            false
        } catch (error: Exception) {
            AppLog.e("Updates: the update confirmation notification could not be posted", error)
            false
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val system = appContext.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Update confirmations",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Opens the confirmation screen for an installed update."
        }
        system.createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "discount_hunter_update_confirmation"
        const val NOTIFICATION_ID = 4300
    }
}

/**
 * The outcome of the last installation attempt.
 *
 * The in-memory flow is kept for the screen that started the update. The durable copy is
 * [InstallResultsStore], because a self-update routinely kills this process before the user sees
 * the result.
 */
object InstallResults {

    /** The states an installation can be in. */
    sealed interface State {
        /**
         * Umbrella retained so existing `is AwaitingConfirmation` checks keep working. Concrete
         * outcomes are [RequiresConfirmation] and nothing else publishes this type directly.
         */
        sealed class AwaitingConfirmation : State

        /**
         * Terminal: the system is waiting on the user, and the app has given them a way to confirm
         * (the notification, or a foreground-started screen). [reason] tells them which.
         */
        data class RequiresConfirmation(val reason: String) : AwaitingConfirmation()

        /** The package was installed. */
        data object Completed : State

        /** The installation failed. */
        data class Failed(val reason: String) : State
    }

    private val _state = MutableStateFlow<State?>(null)

    /** The outcome, or null when no installation has been attempted in this session. */
    val state: StateFlow<State?> = _state.asStateFlow()

    /** Forgets the previous outcome, so a new attempt does not show the old one. */
    fun reset() {
        _state.value = null
    }

    internal fun publish(state: State) {
        _state.value = state
    }

    /** Kept for the existing status-mapping tests and for callers in this module. */
    internal fun failed(reason: String) {
        _state.value = State.Failed(reason)
    }

    /** Restores the outcome recorded by a previous process. */
    internal fun restore(state: State) {
        _state.value = state
    }
}
