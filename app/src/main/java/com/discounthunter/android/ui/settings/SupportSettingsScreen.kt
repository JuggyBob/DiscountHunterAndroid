package com.discounthunter.android.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.discounthunter.android.R
import com.discounthunter.android.update.GitHubReleaseService

/**
 * Ways to support the project, with no tracking and no asking for money.
 *
 * [viewModel] is accepted for symmetry with the other sections; these links need no app state.
 */
@Composable
fun SupportSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
) {
    val context = LocalContext.current
    // Same constants the updater uses, so the star link cannot drift away from the repository the
    // app actually ships from.
    val repositoryUrl =
        "https://github.com/${GitHubReleaseService.OWNER}/${GitHubReleaseService.REPOSITORY}"

    SettingsSubScreen(
        title = stringResource(R.string.settings_support),
        onBack = onBack,
        modifier = modifier,
    ) {
        SettingsCard(
            title = stringResource(R.string.support_subscribe_title),
            subtitle = stringResource(R.string.support_subscribe_body),
        ) {
            SettingsActionRow(
                title = stringResource(R.string.support_youtube_juggybob),
                subtitle = stringResource(R.string.support_youtube_juggybob_subtitle),
                onClick = { openLink(context, "https://www.youtube.com/@juggybob") },
            )
            SettingsActionRow(
                title = stringResource(R.string.support_youtube_juggycode),
                subtitle = stringResource(R.string.support_youtube_juggycode_subtitle),
                onClick = { openLink(context, "https://www.youtube.com/@JuggyCode") },
            )
            SettingsActionRow(
                title = stringResource(R.string.support_star_button),
                subtitle = stringResource(R.string.support_star_subtitle),
                onClick = { openLink(context, repositoryUrl) },
            )
        }
    }
}

/** Opens a known, hard-coded URL in the browser — never text that came from a network response. */
private fun openLink(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
