package com.discounthunter.android.ui.settings

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.discounthunter.android.alerts.AlertNotifier
import com.discounthunter.android.alerts.AlertRunStatus
import com.discounthunter.android.alerts.AlertStatusStore
import com.discounthunter.android.alerts.DealAlertScheduler
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.data.settings.AppSettings
import com.discounthunter.android.data.settings.SettingsRepository
import com.discounthunter.android.data.settings.ThemeMode
import com.discounthunter.android.di.AppContainer
import com.discounthunter.android.diagnostics.AppLog
import com.discounthunter.android.update.ApkDownloader
import com.discounthunter.android.update.ApkInstaller
import com.discounthunter.android.update.GitHubReleaseService
import com.discounthunter.android.update.ReleaseInfo
import com.discounthunter.android.update.UpdateController
import com.discounthunter.android.update.InstallResults
import com.discounthunter.android.update.UpdateState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What happened when the user asked to install a downloaded update. */
sealed interface InstallOutcome {
    /** The platform installer was started with the downloaded package. */
    data object Started : InstallOutcome

    /**
     * The app is not allowed to request package installation yet.
     *
     * The user has been sent to the system screen where the permission is granted. The
     * installation is not started, because Android will not allow it until they do.
     */
    data object PermissionNeeded : InstallOutcome

    /** There was nothing downloaded to install. */
    data object NothingToInstall : InstallOutcome

    /** The installer could not be started, and the screen says so. */
    data class Failed(val message: String) : InstallOutcome
}
data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    /** `-1` until the first measurement completes. */
    val cacheSizeBytes: Long = -1L,
    val isClearingCache: Boolean = false,
    /** True while the delete-everything pass is running, so the button can disable itself. */
    val isDeletingData: Boolean = false,
    /** Whether a store app that handles its deep links is installed. */
    val storeApps: Map<StoreId, Boolean> = emptyMap(),
    /**
     * Whether the app is allowed to post notifications.
     *
     * False on Android 12 and below only if the user blocked them in system settings; on Android 13
     * and above it is false until the permission is granted. The deal-alerts switch can be on
     * while this is false, which is exactly the state that makes the feature look broken.
     */
    val notificationsAllowed: Boolean = true,
    /** The result of the last background deal check, or null when none has run. */
    val alertStatus: AlertRunStatus? = null,
    /** When the next punctual check is due, or null when no alarm is armed. */
    val nextCheckAt: Long? = null,
    /**
     * True when Android is not restricting the app's background work.
     *
     * On several manufacturers' builds the periodic worker and even the alarm are deferred until
     * the app is opened when battery optimisation is on. This is a property of the device, not of
     * the app, but the user can only fix it if they are told.
     */
    val batteryUnrestricted: Boolean = true,
    /**
     * True when the app may schedule exact alarms (API 31+).
     *
     * Without this, hourly checks can be deferred by several hours on modern Android, so alerts
     * arrive late or not at all. Below API 31 exact alarms are always allowed.
     */
    val exactAlarmsAllowed: Boolean = true,
)

/**
 * Settings, plus the two things that need a little extra machinery: the cache size (measured off
 * the main thread) and which store apps are installed.
 *
 * Writes go straight to [SettingsRepository], whose flow feeds every screen — so enabling a store
 * here immediately re-queries it on the front page, with no manual refresh needed.
 */
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val container: AppContainer,
    private val detectStoreApp: (StoreId) -> Boolean,
) : ViewModel() {

    private val cacheSize = MutableStateFlow(-1L)
    private var measureJob: Job? = null
    private val clearing = MutableStateFlow(false)
    private val deleting = MutableStateFlow(false)
    private val detectedApps = MutableStateFlow(StoreId.MAJOR.associateWith { false })
    private val notificationsAllowed = MutableStateFlow(true)
    private val alertStatus = MutableStateFlow<AlertRunStatus?>(null)
    private val nextCheckAt = MutableStateFlow<Long?>(null)
    private val batteryUnrestricted = MutableStateFlow(true)
    private val exactAlarmsAllowed = MutableStateFlow(true)

    /**
     * The updater.
     *
     * It lives here rather than in its own view model because the About dialog and the update
     * entry are the same feature, and two view models would mean two release-metadata fetches and
     * two answers to "is there an update".
     */
    private val updateController = UpdateController(
        context = container.appContext,
        service = GitHubReleaseService(container.network, container.payloadCacheForUpdates),
        downloader = ApkDownloader(container.httpClient),
        scope = viewModelScope,
    )

    private val installer = ApkInstaller(container.appContext)

    /** The update state and the latest release, for the about dialog. */
    val updateState: StateFlow<UpdateState> = updateController.state
    val latestRelease: StateFlow<ReleaseInfo?> = updateController.release
    val installResult: StateFlow<InstallResults.State?> = InstallResults.state

    /**
     * The state this screen owns itself, as opposed to state that comes from the repository.
     *
     * Grouped into one flow because `combine` has typed overloads for up to five flows, and this
     * screen has more state than that once the notification permission is added.
     */
    private data class LocalFlags(
        val cacheSize: Long,
        val clearing: Boolean,
        val deleting: Boolean,
        val notificationsAllowed: Boolean,
        val alertStatus: AlertRunStatus?,
    )

    private val localFlags = combine(
        cacheSize,
        clearing,
        deleting,
        notificationsAllowed,
        alertStatus,
    ) { size, isClearing, isDeleting, allowed, status ->
        LocalFlags(size, isClearing, isDeleting, allowed, status)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        detectedApps,
        localFlags,
        // `combine` has typed overloads up to five flows, so the two device flags travel together.
        combine(batteryUnrestricted, exactAlarmsAllowed) { battery, exact -> battery to exact },
        nextCheckAt,
    ) { settings, apps, flags, deviceFlags, nextCheck ->
        SettingsUiState(
            settings = settings,
            cacheSizeBytes = flags.cacheSize,
            isClearingCache = flags.clearing,
            isDeletingData = flags.deleting,
            storeApps = apps,
            notificationsAllowed = flags.notificationsAllowed,
            alertStatus = flags.alertStatus,
            nextCheckAt = nextCheck,
            batteryUnrestricted = deviceFlags.first,
            exactAlarmsAllowed = deviceFlags.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STATE_TIMEOUT_MILLIS),
        initialValue = SettingsUiState(storeApps = StoreId.MAJOR.associateWith { false }),
    )

    init {
        // Cache size does not depend on any preference. Measuring on every settings emission walked
        // both directories over and over (and overlapped the walks on a busy feed), so measure once
        // here and again only after an action that actually changes the cache.
        measureCache()
        refreshStoreApps()
        refreshNotificationPermission()
        refreshExactAlarmPermission()
        refreshAlertDiagnostics()
        // The worker can finish while this screen is open. The process-wide flow means the status
        // line updates then, without the user having to leave and come back.
        viewModelScope.launch {
            AlertStatusStore.latest.collect { status -> alertStatus.value = status }
        }
        // Opt-in launch-time update check. The controller's automatic entry point fetches metadata
        // only and records an AUTOMATIC trigger; it never downloads or installs anything.
        viewModelScope.launch {
            if (settingsRepository.settings.first().autoCheckUpdates) {
                updateController.checkForUpdates()
            }
        }
    }

    // ------------------------------------------------------------------ actions

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepository.setThemeMode(mode) }

    /** Opts in or out of the launch-time update check. A check never downloads on its own. */
    fun setAutoCheckUpdates(enabled: Boolean) =
        viewModelScope.launch { settingsRepository.setAutoCheckUpdates(enabled) }

    /**
     * Remembers that this release's prompt was declined, so it is not shown again for the same tag.
     * A blank tag clears the marker.
     */
    fun setDismissedUpdateVersion(tag: String?) =
        viewModelScope.launch { settingsRepository.setDismissedUpdateVersion(tag) }

    fun setAccentColor(argb: Int?) =
        viewModelScope.launch { settingsRepository.setAccentColor(argb) }

    fun resetAccentColor() =
        viewModelScope.launch { settingsRepository.setAccentColor(null) }

    fun setFontFamily(id: String) =
        viewModelScope.launch { settingsRepository.setFontFamily(id) }

    fun setStoreEnabled(store: StoreId, enabled: Boolean) = viewModelScope.launch {
        // The read-modify-write must happen atomically in the repository. Reading uiState here used
        // a snapshot that could be up to five seconds stale, so a quick toggle or a return to the
        // screen could write back an old selection and silently undo the change.
        settingsRepository.setStoreEnabled(store, enabled)
    }

    fun setDealLimit(limit: Int) = viewModelScope.launch { settingsRepository.setDealLimit(limit) }

    fun setAutoplayTrailers(enabled: Boolean) =
        viewModelScope.launch { settingsRepository.setAutoplayTrailers(enabled) }

    fun setPreferStoreApps(enabled: Boolean) =
        viewModelScope.launch { settingsRepository.setPreferStoreApps(enabled) }

    /**
     * Turns the background announcements on or off.
     *
     * The change is applied to the schedule as well as to the setting. The schedule lives outside
     * the app's process, so writing the setting alone would leave the checks running and the
     * notifications arriving after the user had switched the feature off.
     *
     * The notification permission is requested by the screen, not here: a ViewModel has no
     * activity to ask, and reaching for one is how a permission dialog ends up attached to
     * nothing.
     */
    fun setSaleAlertsEnabled(enabled: Boolean) = viewModelScope.launch {
        container.setSaleAlertsEnabled(enabled)
        refreshNotificationPermission()
        refreshAlertDiagnostics()
    }

    /**
     * Opens the system notification settings for this app.
     *
     * Once the permission has been refused, Android does not show the dialog again — the only way
     * back is the settings screen, so that is where the button leads.
     */
    fun openNotificationSettings() {
        val context = container.appContext
        val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.fromParts("package", context.packageName, null))
        }
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Re-reads whether notifications are allowed, so the screen stops warning once they are. */
    fun refreshNotificationPermission() {
        notificationsAllowed.value = AlertNotifier(container.appContext).canPost()
    }

    /**
     * Re-reads whether exact alarms are allowed (API 31+).
     *
     * Below API 31 exact alarms are always permitted, so the flag stays true. Reading the platform
     * is best-effort: a device that throws here must not take the Settings screen down with it.
     */
    fun refreshExactAlarmPermission() {
        exactAlarmsAllowed.value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val alarmManager = container.appContext.getSystemService(AlarmManager::class.java)
                alarmManager?.canScheduleExactAlarms() ?: true
            }.getOrDefault(true)
        } else {
            true
        }
    }

    /**
     * Re-reads the last background check, the next alarm and the device's battery policy.
     *
     * Called when the screen appears, on resume (the user may have changed a system setting while
     * they were away), and after the switch is toggled. These are deliberately not a single
     * persisted setting: two come from the scheduler and the platform, and one from a file the
     * worker wrote.
     */
    fun refreshAlertDiagnostics() {
        nextCheckAt.value = DealAlertScheduler.nextAlarmAt(container.appContext)
        val power = container.appContext.getSystemService(PowerManager::class.java)
        batteryUnrestricted.value =
            power?.isIgnoringBatteryOptimizations(container.appContext.packageName) ?: true
        viewModelScope.launch {
            alertStatus.value = AlertStatusStore(container.alertStatusFile).load() ?: alertStatus.value
        }
    }

    /**
     * Queues a deal check immediately.
     *
     * The result appears in the status line once the worker has run, which is usually a few
     * seconds. This exists so a user who is wondering whether the feature works does not have to
     * wait an hour, or guess from the absence of a notification.
     */
    fun checkAlertsNow() {
        DealAlertScheduler.enqueueNow(container.appContext)
        AppLog.i("Alerts: a check was requested from Settings")
    }

    /**
     * Opens the screen where the user can exempt the app from battery optimisation.
     *
     * The app cannot grant this itself, and it should not: the permission that would allow a
     * one-tap request is reserved for a narrow set of app types. Opening the list is honest and
     * leaves the decision with the user. If a manufacturer has hidden that screen, the app's own
     * details page is the fallback, because it has a battery entry on most builds.
     */
    fun openBatterySettings() {
        val context = container.appContext
        val optimization = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(optimization) }.isSuccess) return
        val details = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(android.net.Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(details) }
    }

    /**
     * Opens the system screen where the user allows exact alarms for this app (API 31+).
     *
     * Android cannot grant this from the app, so the user makes the decision in system settings.
     * The URI identifies this package; if the manufacturer hid the screen, the app's own details
     * page is the fallback.
     */
    fun openExactAlarmSettings() {
        val context = container.appContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val exact = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                .setData(Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(exact) }.isSuccess) return
        }
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(details) }
    }

    // ------------------------------------------------------------------ updates

    /** Checks the official release feed for a newer version. */
    fun checkForUpdates() = updateController.check()

    /** Downloads the update the user has asked for. */
    fun downloadUpdate() = updateController.download()

    /** Cancels a check or a download in flight. */
    fun cancelUpdate() = updateController.cancel()

    /**
     * Starts the platform installer for the downloaded package.
     *
     * Returns the outcome so the screen can say what happened: the installer was started, the
     * permission is missing and the user was sent to grant it, or the installer could not be
     * started at all.
     */
    suspend fun installUpdate(): InstallOutcome {
        val state = updateController.state.value
        val file = (state as? UpdateState.ReadyToInstall)?.file
            ?: return InstallOutcome.NothingToInstall
        if (!installer.canRequestInstall()) {
            // The user has to grant this in system settings; the application cannot ask for it in
            // a dialog. Send them there and say what to do.
            return if (installer.openInstallPermissionSettings()) {
                InstallOutcome.PermissionNeeded
            } else {
                InstallOutcome.Failed("The system settings screen could not be opened.")
            }
        }
        InstallResults.reset()
        return if (installer.install(file)) {
            InstallOutcome.Started
        } else {
            InstallOutcome.Failed("The installation could not be started.")
        }
    }

    /** Removes a downloaded installer that is no longer needed. */
    fun discardUpdate() = updateController.discardDownload()

    fun linkAccount(store: StoreId, name: String?) =
        viewModelScope.launch { settingsRepository.setLinkedAccount(store, name) }

    fun clearCache() = viewModelScope.launch {
        clearing.value = true
        try {
            container.clearCaches()
        } finally {
            // A failed clear must not leave the button disabled forever or the size stale. The
            // screen posts its "cache cleared" snackbar from the true -> false transition of
            // isClearingCache, so restoring the flag here (and re-measuring) keeps that working on
            // both the success and the failure path. The snackbar itself stays in the UI layer.
            clearing.value = false
            measureCache()
        }
    }

    /**
     * Deletes every trace of the app's use: caches, day snapshots, settings, recent searches and
     * the whole wishlist.
     *
     * The intro pages come back too, because "seen the intro" is a stored preference like any
     * other — which is the behaviour the button's confirmation promises, and it means the next
     * launch starts from a genuinely clean slate.
     */
    fun deleteAllData() = viewModelScope.launch {
        deleting.value = true
        try {
            container.deleteAllData()
        } finally {
            // A failed write must not leave the button disabled forever or the size stale. The
            // repository's safe edit lets the container reach its alert re-arm even on a bad write;
            // re-reading diagnostics here keeps the screen honest about the resulting schedule.
            measureCache()
            refreshAlertDiagnostics()
            deleting.value = false
        }
    }

    /** Re-probes which store apps are installed; called whenever the screen is shown. */
    fun refreshStoreApps() = viewModelScope.launch {
        detectedApps.value = StoreId.MAJOR.associateWith { detectStoreApp(it) }
    }

    /**
     * Writes a diagnostics report to the cache and hands it to the system share sheet.
     *
     * The report carries the last few hundred log lines alongside the OS version, screen size and
     * free memory, because a crash reported from memory has none of that and is close to unusable.
     */
    fun exportLogs(context: Context) {
        viewModelScope.launch {
            // Fire-and-forget: a failure here used to be swallowed by the detached launch, leaving
            // the user with no report and no clue why. Log it instead. shareReport already catches
            // its own share-sheet errors, so this covers export/IO failures too.
            runCatching {
                val file = withContext(Dispatchers.IO) { AppLog.export(context) }
                AppLog.i("Exported diagnostics: ${file.name}, ${file.length()} bytes")
                shareReport(context, file)
            }.onFailure { error ->
                AppLog.e("Could not export diagnostics", error)
            }
        }
    }

    /**
     * Shares the report through a `FileProvider` URI.
     *
     * A plain `file://` URI throws `FileUriExposedException` on any modern Android, which is exactly
     * the kind of "it works on my device" bug this class exists to catch.
     */
    private fun shareReport(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.diagnostics", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Discount Hunter diagnostics")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Export logs"))
        } catch (error: Exception) {
            AppLog.e("Could not open the share sheet for the diagnostics report", error)
        }
    }

    /** Re-measures the cache on demand, e.g. when the Storage section is opened again. */
    fun refreshCacheSize() = measureCache()

    /**
     * Single-flight so a burst of actions cannot start several overlapping directory walks. A new
     * request cancels any queued measurement; a walk already in progress finishes before the new
     * one can publish its value.
     */
    private fun measureCache() {
        measureJob?.cancel()
        measureJob = viewModelScope.launch { cacheSize.value = container.cacheSizeBytes() }
    }

    private companion object {
        const val STATE_TIMEOUT_MILLIS = 5_000L
    }
}

/** Renders a byte count the way a person would read it. */
fun formatBytes(bytes: Long): String = when {
    bytes < 0 -> "…"
    bytes == 0L -> "Empty"
    bytes < 1024 -> "$bytes B"
    // Force a locale with a decimal point: a device set to a comma-decimal locale would otherwise
    // render sizes like "1,5 MB", which is inconsistent everywhere else in the app.
    bytes < 1024 * 1024 -> "${(bytes / 1024.0).let { String.format(Locale.US, "%.1f", it) }} KB"
    bytes < 1024L * 1024 * 1024 -> "${(bytes / (1024.0 * 1024.0)).let { String.format(Locale.US, "%.1f", it) }} MB"
    else -> "${(bytes / (1024.0 * 1024.0 * 1024.0)).let { String.format(Locale.US, "%.2f", it) }} GB"
}
