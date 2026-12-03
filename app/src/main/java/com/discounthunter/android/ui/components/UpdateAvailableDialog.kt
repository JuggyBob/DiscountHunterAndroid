package com.discounthunter.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.discounthunter.android.domain.logic.AppUpdateLogic
import com.discounthunter.android.domain.logic.AppUpdateRelease
import com.discounthunter.android.ui.theme.LocalIsAmoled
import com.discounthunter.android.ui.theme.appCardBorder

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateAvailableDialog(
  release: AppUpdateRelease,
  currentVersion: String,
  initialNeverShowAgain: Boolean,
  onInstallAndUpdate: (neverShowAgain: Boolean) -> Unit,
  onCancel: (neverShowAgain: Boolean) -> Unit,
) {
  val isAmoled = LocalIsAmoled.current
  var neverShowAgain by remember(release.normalizedVersion, initialNeverShowAgain) {
    mutableStateOf(initialNeverShowAgain)
  }

  Dialog(
    onDismissRequest = { onCancel(neverShowAgain) },
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 20.dp)
          .widthIn(max = 520.dp)
          .testTag("update_available_dialog"),
      shape = MaterialTheme.shapes.large,
      color =
        if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
        else MaterialTheme.colorScheme.surfaceContainerHigh,
      tonalElevation = 6.dp,
      border = appCardBorder(highlighted = true),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Header
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer,
            border = appCardBorder(),
            modifier = Modifier.size(46.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Filled.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(24.dp),
              )
            }
          }

          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Update Available",
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
            val subtitleText =
              buildString {
                append(release.releaseName)
                release.publishedDateFormatted?.let { append(" • $it") }
              }
            Text(
              text = subtitleText,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        // Version & APK badges
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            shape = MaterialTheme.shapes.extraSmall,
            color = MaterialTheme.colorScheme.secondaryContainer,
            border = appCardBorder(),
          ) {
            Text(
              text = "v${AppUpdateLogic.normalizeVersion(currentVersion)} → ${release.tagName}",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
          }

          val apkName = release.apkFileName
          if (!apkName.isNullOrBlank()) {
            val sizeLabel = AppUpdateLogic.formatFileSize(release.apkSizeBytes)
            Surface(
              shape = MaterialTheme.shapes.extraSmall,
              color = MaterialTheme.colorScheme.surfaceContainerHighest,
              border = appCardBorder(),
            ) {
              Text(
                text = if (sizeLabel != null) "$apkName • $sizeLabel" else apkName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
        }

        // Changelog container
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "NEW CHANGELOG",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          Surface(
            modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp, max = 210.dp),
            shape = MaterialTheme.shapes.small,
            color =
              if (isAmoled) MaterialTheme.colorScheme.surface
              else MaterialTheme.colorScheme.surfaceContainer,
            border = appCardBorder(),
          ) {
            val scrollState = rememberScrollState()
            Text(
              text = release.changelog,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
              modifier =
                Modifier.fillMaxWidth()
                  .verticalScroll(scrollState)
                  .padding(12.dp)
                  .testTag("update_changelog_text"),
            )
          }
        }

        // Never show again toggle
        Surface(
          modifier =
            Modifier.fillMaxWidth()
              .clip(MaterialTheme.shapes.small)
              .clickable { neverShowAgain = !neverShowAgain }
              .testTag("update_never_show_again_row"),
          shape = MaterialTheme.shapes.small,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainer
            else MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = "Never show again",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Skip automatic pop-ups for v${release.normalizedVersion}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = neverShowAgain,
              onCheckedChange = { neverShowAgain = it },
              modifier = Modifier.testTag("update_never_show_again_switch"),
            )
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text(
          text =
            if (release.hasDirectApk) {
              "Opens the GitHub release APK download in your browser for installation."
            } else {
              "Opens the GitHub release page in your browser to download the update."
            },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = { onCancel(neverShowAgain) },
            border = appCardBorder(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier =
              Modifier.weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("update_cancel_button"),
          ) {
            Text("Cancel")
          }
          Button(
            onClick = { onInstallAndUpdate(neverShowAgain) },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier =
              Modifier.weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("update_install_button"),
          ) {
            Text("Install & Update")
          }
        }
      }
    }
  }
}
