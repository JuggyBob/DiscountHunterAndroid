package com.discounthunter.android.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.discounthunter.android.R
import com.discounthunter.android.update.ReleaseInfo

/**
 * The one-time "a newer version exists" prompt.
 *
 * It never downloads anything on its own: [onInstallNow] is the explicit opt-in, and the caller owns
 * what that means (start the download, then let the updater's own states take over). The third
 * action persists a dismissal for *this tag only*, so a later release can still prompt.
 */
@Composable
internal fun UpdateAvailableDialog(
    release: ReleaseInfo,
    installedVersion: String,
    onInstallNow: () -> Unit,
    onCancel: () -> Unit,
    onDismissForever: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.update_popup_title)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = stringResource(
                        R.string.update_popup_message,
                        release.versionLabel,
                        installedVersion,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.about_whats_new, release.versionLabel),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(8.dp))
                ReleaseNotes(release.body)
            }
        },
        confirmButton = {
            TextButton(onClick = onInstallNow) {
                Text(stringResource(R.string.update_install_now))
            }
        },
        dismissButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.update_cancel))
                }
                TextButton(onClick = onDismissForever) {
                    Text(stringResource(R.string.update_popup_dismiss_forever))
                }
            }
        },
    )
}
