package com.discounthunter.android.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.discounthunter.android.R
import com.discounthunter.android.alerts.AlertNotifier
import com.discounthunter.android.alerts.DealAlertScheduler
import com.discounthunter.android.alerts.NotificationPermissionPolicy
import com.discounthunter.android.di.AppContainer
import kotlinx.coroutines.launch

/**
 * Explains why the app needs to notify, then asks for the permission once.
 *
 * ## Why this exists
 *
 * Deal alerts are on by default, and on Android 13 and above the notification permission is denied
 * until it is asked for. The app used to ask only when the user turned the switch **on** — but it
 * already was on, so a fresh install never asked, and its background checks could never show
 * anything. The feature looked enabled and did nothing.
 *
 * The prompt is deliberately shown after the intro, in the app itself, rather than as a raw system
 * dialog on first launch: the system dialog has no room to say *what* the permission is for. It is
 * shown once, and "Not now" is remembered. The Settings screen keeps a manual "Allow notifications"
 * action, so declining here is not permanent.
 *
 * The second permission the punctual path needs — exact alarms on Android 12+ — is deliberately not
 * requested here. Opening system settings on app launch would steal the foreground, so the request
 * is left to the explicit `ExactAlarmWarning` action in User preferences, where the user chooses it.
 * This composable only refreshes the notification state on resume.
 *
 * @param onCheckNow triggers the single immediate deal check after a permission is granted.
 *   Defaults to enqueueing one directly; a caller with a `SettingsViewModel` can pass
 *   `viewModel::checkAlertsNow` so the check also appears in Settings' status line.
 */
@Composable
fun NotificationPermissionPrompt(
    container: AppContainer,
    onCheckNow: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)

    var canPost by remember { mutableStateOf(AlertNotifier(appContext).canPost()) }

    // Notification permission can be changed in system settings while the app is in the background.
    // Re-read it on resume so the in-app dialog and the Settings warning reflect reality rather than
    // the state they happened to see when they were composed.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canPost = AlertNotifier(appContext).canPost()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        canPost = AlertNotifier(appContext).canPost()
        if (granted) {
            // The channels may not exist yet if the first check has never run.
            AlertNotifier(appContext).ensureChannels()
            // Check soon rather than waiting for the next alarm: if a sale was detected while the
            // permission was missing, the record deliberately still holds it, and this is the
            // moment it can finally be announced. One check only — prefer the ViewModel callback so
            // the result also appears in Settings' status line.
            if (onCheckNow != null) onCheckNow() else DealAlertScheduler.enqueueNow(appContext)
        }
    }

    val markPrompted: () -> Unit = {
        // A composable scope is cancelled on rotation, which could drop the write after the user
        // has already answered. The application scope outlives every screen, so the answer is
        // persisted even if the dialog is torn down immediately afterwards.
        container.applicationScope.launch {
            container.settings.setNotificationPermissionPromptShown()
        }
        Unit
    }

    val current = settings ?: return
    val shouldShow = NotificationPermissionPolicy.shouldPrompt(
        apiLevel = Build.VERSION.SDK_INT,
        alertsEnabled = current.saleAlertsEnabled,
        canPost = canPost,
        alreadyPrompted = current.hasPromptedNotificationPermission,
    )
    if (!shouldShow) return

    AlertDialog(
        onDismissRequest = { markPrompted() },
        title = { Text(stringResource(R.string.alert_permission_title)) },
        text = {
            Text(
                text = stringResource(R.string.alert_permission_rationale),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    // Recorded before the system dialog opens, so a configuration change cannot
                    // show this explanation a second time.
                    markPrompted()
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
            ) {
                Text(stringResource(R.string.alert_permission_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = { markPrompted() }) {
                Text(stringResource(R.string.alert_permission_not_now))
            }
        },
    )
}
