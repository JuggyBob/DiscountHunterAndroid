package com.discounthunter.android.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import com.discounthunter.android.data.net.fold
import com.discounthunter.android.diagnostics.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * What the update feature is currently doing.
 *
 * The states are explicit because the alternative is a set of independent booleans that can
 * disagree with each other — a screen that shows a spinner *and* an error, or a download that
 * finishes while the button still says "Download".
 */
sealed interface UpdateState {

    /** Nothing has been requested yet. */
    data object Idle : UpdateState

    /** A check is in flight. */
    data object Checking : UpdateState

    /** The installed build is the current published release. */
    data class UpToDate(
        val installed: AppVersion,
        val release: ReleaseInfo?,
    ) : UpdateState

    /** A newer release exists and can be installed. */
    data class Available(
        val installed: AppVersion,
        val release: ReleaseInfo,
        val asset: ReleaseAsset,
    ) : UpdateState

    /** The artifact is being fetched. */
    data class Downloading(
        val release: ReleaseInfo,
        val bytesRead: Long,
        val totalBytes: Long,
    ) : UpdateState {
        val fraction: Float
            get() = if (totalBytes > 0) (bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    }

    /** The artifact is downloaded and verified, and is ready to install. */
    data class ReadyToInstall(
        val release: ReleaseInfo,
        val file: File,
    ) : UpdateState

    /** Something went wrong. [retryable] says whether trying again could work. */
    data class Failed(
        val message: String,
        val retryable: Boolean,
    ) : UpdateState

    /**
     * A release exists but carries no installable package.
     *
     * A distinct state from [Failed] because the remedy is different: there is nothing to retry,
     * and the user needs the release page rather than an error.
     */
    data class NoInstallableAsset(
        val release: ReleaseInfo,
        val reason: String,
    ) : UpdateState
}

/** What caused the most recent release check. */
enum class CheckTrigger { MANUAL, AUTOMATIC }

/**
 * Drives the in-app updater.
 *
 * ## One source of truth
 *
 * The updater and the about screen read the *same* release metadata, through this one service. A
 * second, parallel GitHub integration would eventually show two different versions of the same
 * release, and there would be no way to tell which was right.
 *
 * ## The check is on demand, with an explicit opt-in for automatic checks
 *
 * [check] is the user tapping the button; [checkForUpdates] is the opt-in automatic entry point the
 * UI may call on start when the user enabled it. Neither downloads anything — downloading always
 * needs a separate, deliberate tap on Install/Download.
 */
class UpdateController(
    private val context: Context,
    private val service: GitHubReleaseService,
    private val downloader: ApkDownloader,
    private val scope: CoroutineScope,
    private val installedVersion: () -> AppVersion? = { AppVersion.installed() },
) {

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Which kind of check produced the current state; feeds [UpdatePromptPolicy]. */
    private val _checkTrigger = MutableStateFlow(CheckTrigger.MANUAL)
    val checkTrigger: StateFlow<CheckTrigger> = _checkTrigger.asStateFlow()

    /** The most recent release metadata, kept so the about screen can show it without a fetch. */
    private val _release = MutableStateFlow<ReleaseInfo?>(null)
    val release: StateFlow<ReleaseInfo?> = _release.asStateFlow()

    private val mutex = Mutex()
    private var job: Job? = null

    /**
     * Monotonic id of the newest download attempt. A discard captures it and deletes its file only
     * while it is still current, so a newer download started in the meantime is never removed.
     */
    @Volatile
    private var generation = 0

    /** The exact file the newest download writes; no directory-wide walk is needed to clean up. */
    @Volatile
    private var currentTarget: File? = null

    /** The directory a downloaded installer is written to. */
    private val downloadDirectory: File
        get() = File(context.cacheDir, "updates").apply { if (!isDirectory) mkdirs() }

    /** Checks the feed because the user asked. */
    fun check() = check(CheckTrigger.MANUAL)

    /**
     * Checks the feed on the app's own initiative, when the user has enabled automatic checks.
     *
     * Safe to call from a ViewModel on start: a check in flight is never started again, and only the
     * metadata is fetched. Downloading and installing still require a separate user action.
     */
    fun checkForUpdates() = check(CheckTrigger.AUTOMATIC)

    /**
     * A check already in flight is not started again, so a user who taps the button twice does not
     * get two requests and two possible updates.
     */
    private fun check(trigger: CheckTrigger) {
        job?.let { if (it.isActive) return }
        _checkTrigger.value = trigger
        job = scope.launch {
            mutex.withLock {
                _state.value = UpdateState.Checking
                // A manual check must really ask GitHub; only the automatic entry point may reuse
                // a fresh cached copy. Both still fall back to a stale copy when offline.
                val outcome = service.latest(allowCache = trigger == CheckTrigger.AUTOMATIC)
                outcome.fold(
                    onSuccess = { info -> applyRelease(info) },
                    onFailure = { failure ->
                        AppLog.w("Updates: the release check failed (${failure.reason})")
                        _state.value = UpdateState.Failed(
                            message = failure.message,
                            retryable = failure.isTransient,
                        )
                    },
                )
            }
        }
    }

    /** Decides what the fetched release means for this install. */
    private fun applyRelease(info: ReleaseInfo) {
        _release.value = info
        val installed = installedVersion()

        if (info.prerelease || info.draft) {
            _state.value = UpdateState.NoInstallableAsset(
                release = info,
                reason = "That release is a preview, not a stable version.",
            )
            return
        }

        val published = info.version
        if (published == null) {
            // The version could not be read, so it is not known whether this is newer. Failing
            // safe means offering the release page rather than guessing.
            _state.value = UpdateState.NoInstallableAsset(
                release = info,
                reason = "The published version could not be read.",
            )
            return
        }

        if (installed == null) {
            _state.value = UpdateState.NoInstallableAsset(
                release = info,
                reason = "The installed version could not be read.",
            )
            return
        }

        if (published <= installed) {
            _state.value = UpdateState.UpToDate(installed, info)
            return
        }

        val asset = info.installableAsset()
        if (asset == null) {
            _state.value = UpdateState.NoInstallableAsset(
                release = info,
                reason = "That release does not publish an installable package.",
            )
            return
        }

        _state.value = UpdateState.Available(installed, info, asset)
    }

    /**
     * Downloads the update, having first checked that the user asked for it.
     *
     * Nothing is downloaded automatically: the user taps Download, and only then does a
     * multi-megabyte file start moving.
     */
    fun download() {
        val current = _state.value
        val available = current as? UpdateState.Available ?: return
        job?.let { if (it.isActive) return }
        val target = File(downloadDirectory, available.asset.name)
        val myGeneration = ++generation
        currentTarget = target
        job = scope.launch {
            mutex.withLock {
                // A discard may have happened between the tap and this coroutine getting the lock.
                if (generation != myGeneration) return@withLock
                _state.value = UpdateState.Downloading(available.release, 0L, available.asset.sizeBytes)

                val result = downloader.download(available.asset, target) { read, total ->
                    // Progress is reported from the download callback, which is already off the
                    // main thread; the state is a flow, so Compose recomposes on its own.
                    _state.value = UpdateState.Downloading(available.release, read, total)
                }

                result.fold(
                    onSuccess = { file ->
                        // A statement, not an expression: the `when` assigns to the state flow
                        // rather than producing a value.
                        when (val verdict = verifyPackage(file)) {
                            is PackageVerdict.Ok ->
                                _state.value = UpdateState.ReadyToInstall(available.release, file)

                            is PackageVerdict.WrongPackage -> {
                                file.delete()
                                _state.value = UpdateState.Failed(
                                    message = "That file is not a Discount Hunter update, so it was " +
                                        "not installed.",
                                    retryable = false,
                                )
                            }

                            is PackageVerdict.NotNewer -> {
                                file.delete()
                                _state.value = UpdateState.Failed(
                                    message = "That file is not newer than the version already " +
                                        "installed, so it was not installed.",
                                    retryable = false,
                                )
                            }

                            is PackageVerdict.Unverified -> {
                                file.delete()
                                _state.value = UpdateState.Failed(
                                    message = "The update's signing certificate could not be " +
                                        "verified, so it was not installed.",
                                    retryable = false,
                                )
                            }

                            is PackageVerdict.SignatureMismatch -> {
                                file.delete()
                                _state.value = UpdateState.Failed(
                                    message = "The update is not signed by the same key as this " +
                                        "app, so it was not installed.",
                                    retryable = false,
                                )
                            }
                        }
                        Unit
                    },
                    onFailure = { error ->
                        AppLog.e("Updates: the download could not be completed", error)
                        _state.value = UpdateState.Failed(
                            message = error.message ?: "The download could not be completed.",
                            retryable = true,
                        )
                    },
                )
            }
        }
    }

    /** Cancels a check or a download in flight, and returns to the state it started from. */
    fun cancel() {
        job?.cancel()
        job = null
        _state.value = when (val current = _state.value) {
            is UpdateState.Downloading -> UpdateState.Failed(
                message = "The download was cancelled.",
                retryable = true,
            )
            is UpdateState.Checking -> UpdateState.Idle
            else -> current
        }
    }

    /**
     * Removes the downloaded installer that is no longer needed.
     *
     * The public entry point stays synchronous: it captures the exact path and generation, cancels
     * the work and resets state. The delete happens on [Dispatchers.IO], after the cancelled
     * download has been joined, and only if this attempt is still the newest one. Walking the whole
     * directory here was unsafe: a discard could delete a newer download that had already replaced
     * the file this screen was showing.
     */
    fun discardDownload() {
        val previous = job
        val discardedGeneration = ++generation
        val target = currentTarget ?: (_state.value as? UpdateState.ReadyToInstall)?.file
        currentTarget = null
        previous?.cancel()
        job = null
        InstallResultsStore.clear() // also resets the in-memory outcome flow
        _state.value = UpdateState.Idle
        scope.launch {
            previous?.join()
            mutex.withLock {
                if (generation == discardedGeneration && target != null) {
                    withContext(Dispatchers.IO) {
                        // The downloader writes through a `.part` sibling before renaming; clean
                        // that up too, or a cancelled transfer leaves the artefact behind.
                        val part = File(target.parentFile, target.name + ".part")
                        runCatching { target.delete() }
                        runCatching { part.delete() }
                    }
                }
            }
        }
    }

    /**
     * Checks that a downloaded file really is this application, signed by the same key, and newer.
     *
     * Parsing an APK and reading signing certificates is disk and crypto work, so the whole check
     * runs on [Dispatchers.IO] rather than on the UI thread that invoked [download].
     *
     * The operating system will refuse an update signed with a different key, and it will refuse a
     * downgrade, but finding that out by trying is a poor experience. Checking first lets the app
     * say what is wrong.
     */
    private suspend fun verifyPackage(file: File): PackageVerdict = withContext(Dispatchers.IO) {
        val manager = context.packageManager
        val flags = signingFlags()
        val archive = try {
            manager.getPackageArchiveInfo(file.absolutePath, flags)
        } catch (error: Exception) {
            AppLog.e("Updates: the downloaded package could not be read", error)
            null
        } ?: return@withContext PackageVerdict.WrongPackage

        if (archive.packageName != context.packageName) {
            AppLog.w("Updates: the downloaded package is '${archive.packageName}', not this app")
            return@withContext PackageVerdict.WrongPackage
        }

        // `getPackageArchiveInfo(path, 0)` carries no signature information at all. The flags above
        // make the archive expose its signers; a file with no signer is never offered for install.
        val downloaded = signerDigests(archive)
        if (downloaded.isEmpty()) {
            AppLog.w("Updates: the downloaded package has no signing certificate")
            return@withContext PackageVerdict.Unverified
        }

        val installedInfo = try {
            manager.getPackageInfo(context.packageName, flags)
        } catch (error: Exception) {
            AppLog.e("Updates: the installed package could not be read", error)
            return@withContext PackageVerdict.Unverified
        }
        val installed = signerDigests(installedInfo)
        if (installed.isEmpty()) {
            AppLog.w("Updates: the installed package has no signing certificate")
            return@withContext PackageVerdict.Unverified
        }

        val pinned = PINNED_SIGNER_SHA256
        val trusted = downloaded.any { candidate ->
            candidate in installed && (pinned == null || candidate.equals(pinned, ignoreCase = true))
        }
        if (!trusted) {
            AppLog.w("Updates: the downloaded package is signed by a different certificate")
            return@withContext PackageVerdict.SignatureMismatch
        }

        val downloadedCode = archive.versionCodeCompat()
        val installedCode = installedInfo.versionCodeCompat()
        if (downloadedCode <= installedCode) {
            PackageVerdict.NotNewer
        } else {
            PackageVerdict.Ok
        }
    }

    /** Reads an archive's or installed package's signer certificate digests. */
    private fun signerDigests(info: PackageInfo): Set<String> {
        val signatures: Array<out Signature> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.apkContentsSigners ?: emptyArray()
            } else {
                @Suppress("DEPRECATION")
                info.signatures ?: emptyArray()
            }
        return signatures.mapNotNull { signer -> sha256(signer.toByteArray()) }.toSet()
    }

    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

    private fun sha256(bytes: ByteArray): String? = runCatching {
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /** The result of inspecting a downloaded package. */
    private sealed interface PackageVerdict {
        data object Ok : PackageVerdict
        data object WrongPackage : PackageVerdict
        data object NotNewer : PackageVerdict

        /** No signing certificate could be read from one of the packages. */
        data object Unverified : PackageVerdict

        /** The archive is signed by a key that is not trusted for this app. */
        data object SignatureMismatch : PackageVerdict
    }

    companion object {
        /**
         * Optional SHA-256 of the release signing certificate. Null means the certificate of the
         * installed app is the trust anchor, which is the only key Android will accept as an update
         * anyway. Set this once the release key is known to pin updates independently of the copy
         * currently installed on the device.
         */
        private val PINNED_SIGNER_SHA256: String? = null
    }
}

/**
 * The package's version code, on every API level the app supports.
 *
 * `longVersionCode` arrived in API 28 and `versionCode` is deprecated from then on, but the
 * application still supports API 24, so the older field has to be read on those devices.
 */
internal fun android.content.pm.PackageInfo.versionCodeCompat(): Long =
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
        longVersionCode
    } else {
        @Suppress("DEPRECATION")
        versionCode.toLong()
    }
