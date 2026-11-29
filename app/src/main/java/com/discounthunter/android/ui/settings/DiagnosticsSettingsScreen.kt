package com.discounthunter.android.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.discounthunter.android.R

/** Diagnostics: get the app's own log out of the device and into a bug report. */
@Composable
fun DiagnosticsSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
) {
    val context = LocalContext.current

    SettingsSubScreen(
        title = stringResource(R.string.settings_diagnostics),
        onBack = onBack,
        modifier = modifier,
    ) {
        SettingsCard(
            icon = Icons.Outlined.BugReport,
            title = stringResource(R.string.settings_export_logs_title),
            subtitle = stringResource(R.string.settings_export_logs_body),
        ) {
            SettingsButtonRow(
                text = stringResource(R.string.settings_export_logs),
                icon = Icons.Outlined.BugReport,
                onClick = { viewModel.exportLogs(context) },
            )
        }
    }
}
