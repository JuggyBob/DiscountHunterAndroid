package com.discounthunter.android.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.discounthunter.android.R

/** Storage: what is cached, and the one-button way to remove every trace of use. */
@Composable
fun DataSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    onMessage: (String) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Dialogs survive rotation: a confirmation that was open when the device turned is still
    // open afterwards, rather than silently losing the user's decision.
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var confirmDeleteAll by rememberSaveable { mutableStateOf(false) }
    var clearInProgress by rememberSaveable { mutableStateOf(false) }
    val cacheClearedMessage = stringResource(R.string.cache_cleared)

    // The ViewModel's cache clear is fire-and-forget. Watch the true -> false transition so the
    // confirmation is posted when the work is actually done, and not on the tap itself.
    LaunchedEffect(state.isClearingCache) {
        if (state.isClearingCache) {
            clearInProgress = true
        } else if (clearInProgress) {
            clearInProgress = false
            onMessage(cacheClearedMessage)
        }
    }

    SettingsSubScreen(
        title = stringResource(R.string.settings_data),
        onBack = onBack,
        modifier = modifier,
    ) {
        SettingsCard(title = stringResource(R.string.settings_cache)) {
            Text(
                text = stringResource(R.string.settings_cache_size),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = when {
                    state.isClearingCache -> stringResource(R.string.cache_clearing)
                    // -1 means the on-demand directory walk has not produced a value yet.
                    state.cacheSizeBytes < 0 -> stringResource(R.string.cache_calculating)
                    else -> formatBytes(state.cacheSizeBytes)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            SettingsButtonRow(
                text = stringResource(R.string.settings_clear_cache),
                icon = Icons.Outlined.DeleteOutline,
                onClick = { confirmClear = true },
                enabled = !state.isClearingCache,
            )
        }

        SettingsCard(title = stringResource(R.string.settings_danger_zone)) {
            Text(
                text = stringResource(R.string.settings_delete_data_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error,
            )
            SettingsInfoText(text = stringResource(R.string.settings_delete_data_body))
            Spacer(Modifier.height(10.dp))
            SettingsButtonRow(
                text = stringResource(R.string.settings_delete_data),
                icon = Icons.Outlined.DeleteForever,
                onClick = { confirmDeleteAll = true },
                enabled = !state.isDeletingData,
                danger = true,
            )
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            icon = { Icon(Icons.Outlined.DeleteForever, contentDescription = null) },
            title = { Text(stringResource(R.string.settings_delete_data_confirm_title)) },
            text = { Text(stringResource(R.string.settings_delete_data_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteAllData()
                        confirmDeleteAll = false
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) { Text(stringResource(R.string.settings_delete_data_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text(stringResource(R.string.settings_delete_data_confirm_no))
                }
            },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.settings_clear_cache_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_cache_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearCache()
                        confirmClear = false
                    },
                ) { Text(stringResource(R.string.settings_clear_cache)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}
