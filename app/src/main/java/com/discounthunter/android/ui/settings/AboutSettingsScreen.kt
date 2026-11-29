package com.discounthunter.android.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.discounthunter.android.BuildConfig
import com.discounthunter.android.R
import com.discounthunter.android.update.UpdateState

/** Updates and the about dialog — the identity of the app and how to get a newer one. */
@Composable
fun AboutSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    onMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Every dialog survives rotation: a release-note or licence panel that was open when the
    // device turned must still be open afterwards.
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showFontLicences by rememberSaveable { mutableStateOf(false) }
    var showReleaseNotes by rememberSaveable { mutableStateOf(false) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val latestRelease by viewModel.latestRelease.collectAsStateWithLifecycle()
    val installResult by viewModel.installResult.collectAsStateWithLifecycle()
    // Resolved here, in composable scope: the install callback below is a plain () -> Unit and
    // cannot call stringResource itself.
    val permissionNeededMessage = stringResource(R.string.update_permission_needed)
    val installFailedMessage = stringResource(R.string.update_install_failed)

    SettingsSubScreen(
        title = stringResource(R.string.settings_about),
        onBack = onBack,
        modifier = modifier,
    ) {
        // Updates: a deliberate action, plus the opt-in for checking on launch. A check never
        // downloads anything by itself.
        SettingsCard(title = stringResource(R.string.settings_updates)) {
            SettingsInfoText(
                text = when (val current = updateState) {
                    is UpdateState.Checking -> stringResource(R.string.update_checking)
                    is UpdateState.UpToDate -> stringResource(R.string.update_up_to_date)
                    is UpdateState.Available -> stringResource(
                        R.string.update_available,
                        current.installed.toString(),
                        current.release.versionLabel,
                    )
                    is UpdateState.Downloading -> stringResource(R.string.update_downloading)
                    is UpdateState.ReadyToInstall -> stringResource(R.string.update_ready)
                    is UpdateState.Failed -> current.message
                    is UpdateState.NoInstallableAsset -> current.reason
                    UpdateState.Idle -> latestRelease
                        ?.let { stringResource(R.string.about_latest) + ": " + it.versionLabel }
                        ?: stringResource(R.string.settings_updates_summary)
                },
            )
            SettingsSwitchRow(
                title = stringResource(R.string.settings_update_auto_check),
                subtitle = stringResource(R.string.settings_update_auto_check_note),
                checked = state.settings.autoCheckUpdates,
                onCheckedChange = viewModel::setAutoCheckUpdates,
            )
            SettingsButtonRow(
                text = stringResource(R.string.update_check),
                onClick = viewModel::checkForUpdates,
                enabled = updateState !is UpdateState.Checking &&
                    updateState !is UpdateState.Downloading,
            )
            // Read-only: shows notes from metadata already on hand; never checks or downloads.
            SettingsActionRow(
                title = stringResource(R.string.update_release_notes),
                icon = Icons.Outlined.Info,
                onClick = { showReleaseNotes = true },
            )
        }

        // App identity.
        SettingsCard(
            icon = Icons.Outlined.Info,
            title = stringResource(R.string.settings_about),
            subtitle = stringResource(R.string.about_summary),
        ) {
            Text(
                text = stringResource(R.string.about_app_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.titleSmall,
            )
            SettingsButtonRow(
                text = stringResource(R.string.about_title),
                onClick = { showAbout = true },
            )
        }

        // Legal: the bundled typefaces keep their own licences.
        SettingsCard(title = stringResource(R.string.settings_legal)) {
            SettingsInfoText(text = stringResource(R.string.font_licences_body))
            SettingsButtonRow(
                text = stringResource(R.string.font_licences_view),
                onClick = { showFontLicences = true },
            )
        }
    }

    if (showAbout) {
        AboutDialog(
            installedVersionName = BuildConfig.VERSION_NAME,
            updateState = updateState,
            release = latestRelease,
            installResult = installResult,
            onCheckForUpdates = { viewModel.checkForUpdates() },
            onDownload = { viewModel.downloadUpdate() },
            onInstall = {
                scope.launch {
                    // The system installer takes over the screen; say what happened when it returns
                    // rather than leaving the user to guess whether the update went through.
                    when (val outcome = viewModel.installUpdate()) {
                        is InstallOutcome.PermissionNeeded -> onMessage(permissionNeededMessage)
                        is InstallOutcome.Failed ->
                            onMessage(outcome.message.ifBlank { installFailedMessage })
                        else -> Unit
                    }
                }
            },
            onCancel = { viewModel.cancelUpdate() },
            onOpenReleasePage = { url ->
                // The release page is the official one from the API, or the releases index when
                // nothing has been fetched. Either way it is a known address, never one embedded
                // in release-note text.
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                runCatching { context.startActivity(intent) }
            },
            onDismiss = { showAbout = false },
        )
    }

    if (showReleaseNotes) {
        AlertDialog(
            onDismissRequest = { showReleaseNotes = false },
            title = { Text(stringResource(R.string.update_release_notes)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    val release = latestRelease
                    if (release != null) {
                        ReleaseNotes(release.body)
                    } else {
                        Text(
                            text = stringResource(R.string.update_no_release_notes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReleaseNotes = false }) {
                    Text(stringResource(R.string.about_close))
                }
            },
        )
    }

    if (showFontLicences) {
        AlertDialog(
            onDismissRequest = { showFontLicences = false },
            title = { Text(stringResource(R.string.font_licences)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    FONT_LICENCES.forEach { licence ->
                        Text(
                            text = stringResource(
                                R.string.font_licence_entry,
                                stringResource(licence.labelRes),
                                licence.fileName,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFontLicences = false }) {
                    Text(stringResource(R.string.about_close))
                }
            },
        )
    }
}

/** One file in `assets/fonts/licenses`, labelled with the family it covers. */
private data class FontLicence(val labelRes: Int, val fileName: String)

/** All 17 bundled licence/notice files, in the order they ship in the APK. */
private val FONT_LICENCES = listOf(
    FontLicence(R.string.font_dm_sans, "dm_sans_OFL.txt"),
    FontLicence(R.string.font_ibm_plex_mono, "ibm_plex_mono_OFL.txt"),
    FontLicence(R.string.font_inter, "inter_OFL.txt"),
    FontLicence(R.string.font_jetbrains_mono, "jetbrains_mono_OFL.txt"),
    FontLicence(R.string.font_lato, "lato_OFL.txt"),
    FontLicence(R.string.font_manrope, "manrope_OFL.txt"),
    FontLicence(R.string.font_merriweather, "merriweather_OFL.txt"),
    FontLicence(R.string.font_montserrat, "montserrat_OFL.txt"),
    FontLicence(R.string.font_nunito_sans, "nunito_sans_OFL.txt"),
    FontLicence(R.string.font_outfit, "outfit_OFL.txt"),
    FontLicence(R.string.font_plus_jakarta_sans, "plus_jakarta_sans_OFL.txt"),
    FontLicence(R.string.font_poppins, "poppins_OFL.txt"),
    FontLicence(R.string.font_licence_roboto_license, "roboto_LICENSE.txt"),
    FontLicence(R.string.font_licence_roboto_notice, "roboto_NOTICE.txt"),
    FontLicence(R.string.font_licence_roboto_slab_license, "roboto_slab_LICENSE.txt"),
    FontLicence(R.string.font_licence_roboto_slab_notice, "roboto_slab_NOTICE.txt"),
    FontLicence(R.string.font_work_sans, "work_sans_OFL.txt"),
)
