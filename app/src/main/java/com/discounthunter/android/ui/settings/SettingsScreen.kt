package com.discounthunter.android.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.discounthunter.android.R
import com.discounthunter.android.ui.navigation.Destinations

/**
 * Settings landing page.
 *
 * Six sections, one tap apart. Each row carries the same card treatment the controls used to have
 * when everything lived on one long page; the controls themselves now live in their own section so
 * a user can reach the thing they came for without passing four unrelated cards.
 *
 * [viewModel] is deliberately still accepted: the single, hoisted ViewModel is the one all sections
 * share, and keeping it in the signature makes that ownership explicit at the call site.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SETTINGS_MENU.forEach { entry ->
                SettingsMenuRow(entry = entry, onClick = { onNavigate(entry.route) })
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private data class SettingsMenuEntry(
    val route: String,
    val titleRes: Int,
    val subtitleRes: Int,
    val icon: ImageVector,
)

private val SETTINGS_MENU = listOf(
    SettingsMenuEntry(
        route = Destinations.SETTINGS_APPEARANCE,
        titleRes = R.string.settings_appearance,
        subtitleRes = R.string.settings_appearance_summary,
        icon = Icons.Outlined.Palette,
    ),
    SettingsMenuEntry(
        route = Destinations.SETTINGS_PREFERENCES,
        titleRes = R.string.settings_user_preferences,
        subtitleRes = R.string.settings_user_preferences_summary,
        icon = Icons.Outlined.Tune,
    ),
    SettingsMenuEntry(
        route = Destinations.SETTINGS_DATA,
        titleRes = R.string.settings_data,
        subtitleRes = R.string.settings_data_summary,
        icon = Icons.Outlined.Storage,
    ),
    SettingsMenuEntry(
        route = Destinations.SETTINGS_DIAGNOSTICS,
        titleRes = R.string.settings_diagnostics,
        subtitleRes = R.string.settings_diagnostics_summary,
        icon = Icons.Outlined.BugReport,
    ),
    SettingsMenuEntry(
        route = Destinations.SETTINGS_ABOUT,
        titleRes = R.string.settings_about,
        subtitleRes = R.string.settings_about_summary_existing,
        icon = Icons.Outlined.Info,
    ),
    SettingsMenuEntry(
        route = Destinations.SETTINGS_SUPPORT,
        titleRes = R.string.settings_support,
        subtitleRes = R.string.settings_support_summary,
        icon = Icons.Outlined.Favorite,
    ),
)

@Composable
private fun SettingsMenuRow(entry: SettingsMenuEntry, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(entry.titleRes),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(entry.subtitleRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
