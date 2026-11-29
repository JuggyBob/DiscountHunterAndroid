package com.discounthunter.android.ui.settings

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.discounthunter.android.alerts.BatteryOptimizationPolicy
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.discounthunter.android.R
import com.discounthunter.android.alerts.DealAlertScheduler
import com.discounthunter.android.alerts.ExactAlarmPolicy
import com.discounthunter.android.alerts.NotificationPermissionPolicy
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.data.settings.AppSettings
import kotlin.math.roundToInt

/**
 * What the feed shows and what happens in the background.
 *
 * The alert diagnostics stay in this section: they are the proof that the master switch actually
 * does something, and the smoke conformance looks for them here. The four sections (stores, feed,
 * alerts, accounts) use the shared Settings card/row system; the permission machinery below is
 * deliberately untouched.
 */
@Composable
fun UserPreferencesSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onStoreAppStateChanged: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // The link dialog must survive rotation like the other Settings dialogs. StoreId is not a
    // Bundle-savable type, so keep its stable numeric id as a String and resolve it on read.
    var accountForId by rememberSaveable { mutableStateOf<String?>(null) }
    val accountFor = accountForId?.toIntOrNull()?.let(StoreId::fromId)

    // The notification permission is requested from the screen, because a ViewModel has no
    // activity to attach a permission dialog to. Once it is granted, a check is queued straight
    // away: anything that was detected while the permission was missing is still on record.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.refreshNotificationPermission()
        if (granted) viewModel.checkAlertsNow()
    }

    val requestNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.refreshNotificationPermission()
        }
        Unit
    }

    val context = LocalContext.current
    val appContext = context.applicationContext

    // The ViewModel opens exact-alarm settings with a plain startActivity from the application
    // context, so nothing observed the result and an inexact alarm stayed inexact for another hour.
    // Launch the same screen for a result here, re-read the platform, and upgrade the alarm only on
    // a false→true transition. The ViewModel's ON_RESUME refresh still does the ordinary re-probe.
    var exactAlarmPreviouslyAllowed by remember { mutableStateOf(true) }
    val exactAlarmLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        val allowedNow =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    appContext.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
                }.getOrDefault(false)
            } else {
                true
            }
        if (ExactAlarmPolicy.shouldRefreshAfterGrant(exactAlarmPreviouslyAllowed, allowedNow)) {
            DealAlertScheduler.refreshAlarmAfterPermissionGrant(appContext)
            viewModel.checkAlertsNow()
        }
        exactAlarmPreviouslyAllowed = allowedNow
        // Do this here as well as on ON_RESUME: some devices deliver the activity result before the
        // lifecycle event, and the warning should not linger until the next resume.
        viewModel.refreshExactAlarmPermission()
        viewModel.refreshAlertDiagnostics()
    }

    val openExactAlarmSettings = {
        exactAlarmPreviouslyAllowed = state.exactAlarmsAllowed
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            .setData(Uri.parse("package:${appContext.packageName}"))
        runCatching {
            exactAlarmLauncher.launch(intent)
        }.onFailure {
            // A manufacturer build that hides the request screen still gets the ViewModel's
            // application-details fallback.
            viewModel.openExactAlarmSettings()
        }
        Unit
    }

    // Re-probe installed store apps whenever the section becomes visible.
    LaunchedEffect(Unit) {
        viewModel.refreshStoreApps()
        onStoreAppStateChanged()
    }

    // A permission, an exact-alarm grant or a battery setting can be changed in system settings
    // while the app is in the background. Re-read the dependent state on every resume.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshNotificationPermission()
                viewModel.refreshExactAlarmPermission()
                viewModel.refreshAlertDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SettingsSubScreen(
        title = stringResource(R.string.settings_user_preferences),
        onBack = onBack,
        modifier = modifier,
    ) {
        // 1. Stores ---------------------------------------------------------------------------
        SettingsSectionHeader(title = stringResource(R.string.settings_stores))
        SettingsCard {
            StoreId.MAJOR.forEach { store ->
                SettingsSwitchRow(
                    title = store.displayName,
                    // The switch controls whether this store is queried, so the subtitle reports
                    // *why* a link might behave differently rather than sounding like the label of
                    // a second, hidden setting.
                    subtitle = when (state.storeApps[store]) {
                        true -> stringResource(R.string.settings_store_link_app)
                        false -> stringResource(R.string.settings_store_link_browser)
                        null -> stringResource(R.string.settings_store_in_feed)
                    },
                    checked = store in state.settings.enabledStores,
                    onCheckedChange = { viewModel.setStoreEnabled(store, it) },
                )
            }
        }

        // 2. Deal feed ------------------------------------------------------------------------
        SettingsSectionHeader(title = stringResource(R.string.settings_deals))
        SettingsCard {
            Text(
                text = stringResource(R.string.settings_page_size),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.settings_deal_limit_value, state.settings.dealLimit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = state.settings.dealLimit.toFloat(),
                onValueChange = { viewModel.setDealLimit(it.roundToInt()) },
                valueRange = AppSettings.MIN_DEAL_LIMIT.toFloat()..AppSettings.MAX_DEAL_LIMIT.toFloat(),
                steps = (AppSettings.MAX_DEAL_LIMIT - AppSettings.MIN_DEAL_LIMIT - 1),
            )

            Spacer(Modifier.height(8.dp))
            SettingsSwitchRow(
                title = stringResource(R.string.settings_autoplay_trailers),
                subtitle = stringResource(R.string.settings_autoplay_trailers_note),
                checked = state.settings.autoplayTrailers,
                onCheckedChange = viewModel::setAutoplayTrailers,
            )
            SettingsSwitchRow(
                title = stringResource(R.string.settings_prefer_store_apps),
                subtitle = stringResource(R.string.settings_prefer_store_apps_note),
                checked = state.settings.preferStoreApps,
                onCheckedChange = viewModel::setPreferStoreApps,
            )
        }

        // 3. Alerts ---------------------------------------------------------------------------
        // Its own section, because this is the only feature in the app that does something *when
        // the app is not running*. Permissions, status and device settings are grouped inside.
        SettingsSectionHeader(title = stringResource(R.string.settings_alerts_title))
        SettingsCard {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_alerts_title),
                subtitle = stringResource(R.string.settings_alerts_summary),
                checked = state.settings.saleAlertsEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) requestNotifications()
                    viewModel.setSaleAlertsEnabled(enabled)
                },
            )
            SettingsInfoText(text = stringResource(R.string.settings_alerts_note))

            // Permissions ---------------------------------------------------------------------
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.settings_alerts_group_permissions),
                style = MaterialTheme.typography.titleSmall,
            )
            if (NotificationPermissionPolicy.shouldWarn(
                    alertsEnabled = state.settings.saleAlertsEnabled,
                    canPost = state.notificationsAllowed,
                )
            ) {
                Spacer(Modifier.height(8.dp))
                SettingsWarningPanel(
                    text = stringResource(R.string.settings_alerts_permission_needed),
                ) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (NotificationPermissionPolicy.canRequestFromApp(
                                apiLevel = Build.VERSION.SDK_INT,
                                canPost = state.notificationsAllowed,
                            )
                        ) {
                            OutlinedButton(onClick = requestNotifications) {
                                Text(stringResource(R.string.settings_alerts_allow))
                            }
                        }
                        OutlinedButton(onClick = viewModel::openNotificationSettings) {
                            Text(stringResource(R.string.settings_alerts_open_settings))
                        }
                    }
                }
            }
            if (state.settings.saleAlertsEnabled && !state.exactAlarmsAllowed) {
                Spacer(Modifier.height(12.dp))
                ExactAlarmWarning(
                    enabled = state.settings.saleAlertsEnabled,
                    exactAlarmsAllowed = state.exactAlarmsAllowed,
                    onAllow = openExactAlarmSettings,
                )
            }

            // Status --------------------------------------------------------------------------
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.settings_alerts_group_status),
                style = MaterialTheme.typography.titleSmall,
            )
            AlertLastCheckText(state.alertStatus)
            state.nextCheckAt?.let { next ->
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.settings_alerts_next_check,
                        formatAlertTime(next),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            SettingsButtonRow(
                text = stringResource(R.string.settings_alerts_check_now),
                onClick = viewModel::checkAlertsNow,
            )

            // Device settings -----------------------------------------------------------------
            if (state.settings.saleAlertsEnabled) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_alerts_group_device),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(8.dp))
                if (BatteryOptimizationPolicy.shouldShowGuidance(
                        state.settings.saleAlertsEnabled,
                        state.batteryUnrestricted,
                    )
                ) {
                    SettingsWarningPanel(
                        text = stringResource(R.string.settings_alerts_battery_warning),
                    ) {
                        TextButton(onClick = viewModel::openBatterySettings) {
                            Text(stringResource(R.string.settings_alerts_battery_settings))
                        }
                    }
                } else {
                    SettingsInfoText(text = stringResource(R.string.settings_alerts_battery_ok))
                }
            }
        }

        // 4. Accounts -------------------------------------------------------------------------
        SettingsSectionHeader(title = stringResource(R.string.settings_section_accounts))
        SettingsCard {
            SettingsInfoText(text = stringResource(R.string.settings_accounts_note))
            Spacer(Modifier.height(10.dp))
            StoreId.MAJOR.forEach { store ->
                val linked = state.settings.accountFor(store)
                SettingsRow(
                    title = store.displayName,
                    subtitle = linked?.let { stringResource(R.string.settings_account_linked, it) }
                        ?: stringResource(R.string.settings_account_not_linked),
                    trailing = {
                        TextButton(onClick = { accountForId = store.id.toString() }) {
                            Text(
                                if (linked == null) {
                                    stringResource(R.string.settings_account_link)
                                } else {
                                    stringResource(R.string.settings_account_change)
                                },
                            )
                        }
                    },
                )
            }
        }
    }

    accountFor?.let { store ->
        LinkAccountDialog(
            store = store,
            current = state.settings.accountFor(store),
            onDismiss = { accountForId = null },
            onSave = { name ->
                viewModel.linkAccount(store, name)
                accountForId = null
            },
        )
    }
}
