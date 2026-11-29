package com.discounthunter.android.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.discounthunter.android.R
import com.discounthunter.android.data.settings.ThemeMode
import com.discounthunter.android.ui.theme.AppFont
import com.discounthunter.android.ui.theme.accentFor
import com.discounthunter.android.ui.theme.isDarkTheme
import com.discounthunter.android.ui.theme.parseAccent

/**
 * Appearance: theme, font and accent colour.
 *
 * The region is derived from the device locale, so there is no region picker here any more. Every
 * control writes straight through to persisted settings, so going back shows the change on the next
 * frame — the same behaviour the single long Settings page had.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAccentPicker by rememberSaveable { mutableStateOf(false) }
    var fontExpanded by rememberSaveable { mutableStateOf(false) }
    val currentFont = AppFont.fromId(state.settings.fontId)
    val darkTheme = isDarkTheme

    // The chip's label lambda is not composable, so resolve the four names here once.
    val themeLabels = mapOf(
        ThemeMode.SYSTEM to stringResource(R.string.theme_system),
        ThemeMode.DARK to stringResource(R.string.theme_dark),
        ThemeMode.LIGHT to stringResource(R.string.theme_light),
        ThemeMode.AMOLED to stringResource(R.string.theme_amoled),
    )

    SettingsSubScreen(
        title = stringResource(R.string.settings_appearance),
        onBack = onBack,
        modifier = modifier,
    ) {
        SettingsCard(title = stringResource(R.string.settings_theme)) {
            SettingsSelectChipRow(
                items = ThemeMode.entries,
                selected = state.settings.themeMode,
                label = { mode -> themeLabels[mode].orEmpty() },
                onSelect = viewModel::setThemeMode,
            )
        }

        SettingsCard(title = stringResource(R.string.settings_font)) {
            // The stable Box + DropdownMenu anchor pattern already used by the detail screen; this
            // BOM's Material3 does not expose the exposed-dropdown APIs.
            Box {
                OutlinedButton(
                    onClick = { fontExpanded = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(currentFont.labelRes),
                        fontFamily = currentFont.family,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Outlined.ArrowDropDown,
                        contentDescription = null,
                    )
                }
                DropdownMenu(
                    expanded = fontExpanded,
                    onDismissRequest = { fontExpanded = false },
                ) {
                    AppFont.entries.forEach { font ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(font.labelRes),
                                    fontFamily = font.family,
                                )
                            },
                            onClick = {
                                viewModel.setFontFamily(font.id)
                                fontExpanded = false
                            },
                        )
                    }
                }
            }
        }

        SettingsCard(title = stringResource(R.string.settings_accent)) {
            AccentSwatches(
                selectedArgb = parseAccent(state.settings.accentColorHex)?.toArgb(),
                defaultArgb = accentFor(null, darkTheme).toArgb(),
                customColor = accentFor(state.settings.accentColorHex, darkTheme),
                onSelect = viewModel::setAccentColor,
                onCustom = { showAccentPicker = true },
            )
            val invalid = state.settings.accentColorHex?.let { parseAccent(it) == null } == true
            if (invalid) {
                Text(
                    text = stringResource(R.string.accent_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = viewModel::resetAccentColor) {
                Text(stringResource(R.string.accent_reset))
            }
        }
    }

    if (showAccentPicker) {
        AccentColorPickerDialog(
            current = parseAccent(state.settings.accentColorHex),
            onDismiss = { showAccentPicker = false },
            onPick = { argb ->
                viewModel.setAccentColor(argb)
                showAccentPicker = false
            },
        )
    }
}
