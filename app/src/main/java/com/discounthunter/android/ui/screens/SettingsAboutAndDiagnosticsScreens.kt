package com.discounthunter.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import com.discounthunter.android.BuildConfig
import com.discounthunter.android.data.local.UserSettings
import com.discounthunter.android.domain.logic.AppUpdateCheckResult
import com.discounthunter.android.domain.logic.AppUpdateLogic
import com.discounthunter.android.domain.logic.AppUpdateRelease
import com.discounthunter.android.domain.model.DiagnosticHealth
import com.discounthunter.android.domain.model.EndpointDiagnosticResult
import com.discounthunter.android.ui.components.formatLastUpdated
import com.discounthunter.android.ui.components.openExternalUrl
import com.discounthunter.android.ui.theme.LocalIsAmoled
import com.discounthunter.android.ui.theme.appCardBorder
import com.discounthunter.android.ui.viewmodel.AppUpdateUiState
import com.discounthunter.android.ui.viewmodel.DiagnosticsUiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class LibraryCredit(
  val name: String,
  val license: String,
  val role: String,
)

private val openSourceCredits =
  listOf(
    LibraryCredit("Kotlin & Coroutines", "Apache 2.0", "Language runtime and async concurrency"),
    LibraryCredit("Jetpack Compose & Material 3", "Apache 2.0", "Declarative UI, navigation, and theming"),
    LibraryCredit("AndroidX Room & DataStore", "Apache 2.0", "Local wishlist, cache snapshots, and settings"),
    LibraryCredit("Coil Compose", "Apache 2.0", "Storefront cover and screenshot image loading"),
    LibraryCredit("AndroidX Media3 ExoPlayer", "Apache 2.0", "In-app trailer video playback"),
    LibraryCredit("OkHttp & Retrofit", "Apache 2.0", "HTTPS requests to public store APIs"),
    LibraryCredit("Moshi & kotlinx.serialization", "Apache 2.0", "JSON parsing and type-safe routes"),
  )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAboutScreen(
  settings: UserSettings,
  updateState: AppUpdateUiState,
  onToggleCheckForUpdatesOnStart: (Boolean) -> Unit,
  onCheckForUpdates: () -> Unit,
  onOpenUpdateDialog: (AppUpdateRelease) -> Unit,
  onClearIgnoredUpdateVersion: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current
  val isAmoled = LocalIsAmoled.current

  val runtimePkg =
    remember(context) {
      runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0)
      }.getOrNull()
    }
  val versionName = runtimePkg?.versionName ?: BuildConfig.VERSION_NAME
  val versionCode =
    runtimePkg?.let { PackageInfoCompat.getLongVersionCode(it) } ?: BuildConfig.VERSION_CODE.toLong()
  val appLabel =
    remember(context) {
      runCatching {
        context.applicationInfo.loadLabel(context.packageManager).toString()
      }.getOrDefault("Discount Hunter")
    }

  Scaffold(
    contentWindowInsets = WindowInsets(0),
    topBar = {
      TopAppBar(
        windowInsets = WindowInsets(0),
        title = { Text("About") },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Settings")
          }
        },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(innerPadding).testTag("settings_about_screen"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Hero Identity Card
      item {
        Surface(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Surface(
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.primaryContainer,
              border = appCardBorder(),
              modifier = Modifier.size(56.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Filled.LocalOffer,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.size(28.dp),
                )
              }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = appLabel,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Cross-store PC game deal tracker for Steam, Epic Games Store, and GOG.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = appCardBorder(),
              ) {
                Text(
                  text = "v$versionName ($versionCode)",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  maxLines = 1,
                  softWrap = false,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
          }
        }
      }

      // App Updates (GitHub Releases)
      item {
        AboutSectionHeading("App Updates")
        Surface(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text(
                  text = "Check for updates on app start",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "Automatically checks GitHub Releases (JuggyBob/DiscountHunterAndroid) at launch.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.checkForUpdatesOnStart,
                onCheckedChange = onToggleCheckForUpdatesOnStart,
                modifier = Modifier.testTag("updates_on_start_switch"),
              )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
              modifier = Modifier.fillMaxWidth().padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Button(
                onClick = onCheckForUpdates,
                enabled = !updateState.isChecking,
                modifier =
                  Modifier.fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("check_for_updates_button"),
              ) {
                if (updateState.isChecking) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text("Checking for updates…", maxLines = 1, softWrap = false)
                } else {
                  Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text("Check for updates", maxLines = 1, softWrap = false)
                }
              }

              when (val res = updateState.result) {
                is AppUpdateCheckResult.UpdateAvailable -> {
                  Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = appCardBorder(highlighted = true),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(12.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                      Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                      ) {
                        Text(
                          text = "Update available: ${res.release.tagName}",
                          style = MaterialTheme.typography.titleSmall,
                          color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                          text = "Installed: v${AppUpdateLogic.normalizeVersion(res.currentVersion)}",
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                      OutlinedButton(
                        onClick = { onOpenUpdateDialog(res.release) },
                        border = appCardBorder(highlighted = true),
                        modifier =
                          Modifier.minimumInteractiveComponentSize()
                            .testTag("view_available_update_button"),
                      ) {
                        Text("View Update", maxLines = 1, softWrap = false)
                      }
                    }
                  }
                }
                is AppUpdateCheckResult.UpToDate -> {
                  val timestampNote =
                    updateState.lastCheckedEpochMs?.let { " • Checked ${formatLastUpdated(it)}" }.orEmpty()
                  Text(
                    text =
                      if (res.note != null) {
                        "You're on v${AppUpdateLogic.normalizeVersion(res.currentVersion)} (${res.note})$timestampNote"
                      } else {
                        "You're up to date (v${AppUpdateLogic.normalizeVersion(res.currentVersion)})$timestampNote"
                      },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("update_status_text"),
                  )
                }
                is AppUpdateCheckResult.Error -> {
                  Text(
                    text = res.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("update_status_text"),
                  )
                }
                null -> {
                  Text(
                    text = "Tap to check GitHub Releases for a newer build.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              val ignoredVer = settings.ignoredUpdateVersion
              if (!ignoredVer.isNullOrBlank()) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "Startup pop-up skipped for v$ignoredVer",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                  )
                  TextButton(
                    onClick = onClearIgnoredUpdateVersion,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_ignored_update_button"),
                  ) {
                    Text("Reset", maxLines = 1, softWrap = false)
                  }
                }
              }

              OutlinedButton(
                onClick = { openExternalUrl(context, AppUpdateLogic.GITHUB_RELEASES_URL) },
                border = appCardBorder(),
                modifier =
                  Modifier.fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("open_github_releases_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open GitHub Releases", maxLines = 1, softWrap = false)
              }
            }
          }
        }
      }

      // Build Metadata
      item {
        AboutSectionHeading("Application Build")
        Surface(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            AboutKeyValueRow("Version", versionName)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Build Code", versionCode.toString())
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Package ID", context.packageName)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Build Variant", BuildConfig.BUILD_TYPE)
          }
        }
      }

      // Store Data Sources
      item {
        AboutSectionHeading("Storefront Data Sources")
        Surface(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text =
                "• Steam: Public Storefront API (featuredcategories, storesearch, appdetails)\n" +
                  "• Epic Games Store: Public freeGamesPromotions CDN & catalog GraphQL\n" +
                  "• GOG: Public catalog.gog.com/v1/catalog & api.gog.com/products",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text =
                "Discount Hunter never embeds private store credentials, never invents mystery giveaway titles, and marks offline sample preview items explicitly as SAMPLE DATA.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      // Open-Source Licenses
      item {
        AboutSectionHeading("Open-Source Libraries")
      }

      item {
        Surface(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            openSourceCredits.forEachIndexed { index, lib ->
              if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              }
              Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(lib.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                  Text(
                    text = lib.license,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                  )
                }
                Text(
                  text = lib.role,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AboutSectionHeading(title: String) {
  Text(
    text = title.uppercase(),
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(bottom = 6.dp),
  )
}

@Composable
private fun AboutKeyValueRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Medium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDiagnosticsScreen(
  uiState: DiagnosticsUiState,
  onRunChecks: () -> Unit,
  onCopyReport: (String) -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val isAmoled = LocalIsAmoled.current

  val timeFormatter =
    remember {
      DateTimeFormatter.ofPattern("MMM d, HH:mm:ss", Locale.US)
    }
  fun formatTimestamp(epochMs: Long?): String {
    if (epochMs == null) return "Never"
    return Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(timeFormatter)
  }

  Scaffold(
    contentWindowInsets = WindowInsets(0),
    topBar = {
      TopAppBar(
        windowInsets = WindowInsets(0),
        title = { Text("Diagnostics") },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Settings")
          }
        },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(innerPadding).testTag("settings_diagnostics_screen"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Actions Row: Run Checks + Copy Report
      item {
        Surface(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text =
                "Run live reachability & latency checks against Steam, Epic Games Store, and GOG endpoints or copy a sanitized report.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Button(
                onClick = onRunChecks,
                enabled = !uiState.isRunningChecks,
                modifier =
                  Modifier.weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("run_diagnostics_button"),
              ) {
                if (uiState.isRunningChecks) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                  )
                } else {
                  Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = if (uiState.isRunningChecks) "Checking…" else "Run Checks",
                  maxLines = 1,
                  softWrap = false,
                )
              }

              OutlinedButton(
                onClick = { onCopyReport(uiState.buildSanitizedReport()) },
                border = appCardBorder(),
                modifier =
                  Modifier.weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("copy_diagnostics_button"),
              ) {
                Icon(
                  imageVector = Icons.Filled.ContentCopy,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy Report", maxLines = 1, softWrap = false)
              }
            }
          }
        }
      }

      // Endpoint Reachability Results
      item {
        AboutSectionHeading("Store Endpoint Checks")
        if (uiState.endpointResults.isEmpty()) {
          Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
            shape = MaterialTheme.shapes.medium,
            color =
              if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
              else MaterialTheme.colorScheme.surfaceContainer,
            border = appCardBorder(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.HourglassTop,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = "Tap \"Run Checks\" above to probe live storefront endpoints and measure response latency.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      if (uiState.endpointResults.isNotEmpty()) {
        items(uiState.endpointResults, key = { it.id }) { result ->
          EndpointDiagnosticCard(result = result, isAmoled = isAmoled)
        }
      }

      // Local Storage & Cache Health
      item {
        AboutSectionHeading("Local Storage & Sync Health")
        Surface(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Storage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text("Room & DataStore Summary", style = MaterialTheme.typography.titleSmall)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Wishlist Entries", uiState.wishlistCount.toString())
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Cached Snapshots", uiState.cacheHealth.snapshotCount.toString())
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val kbLabel =
              String.format(Locale.US, "%.1f KB", uiState.cacheHealth.totalPayloadBytes / 1024.0)
            AboutKeyValueRow("Cache Payload", kbLabel)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Last Deals Sync", formatTimestamp(uiState.lastDealsRefreshEpochMs))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Last Check Run", formatTimestamp(uiState.lastCheckEpochMs))
          }
        }
      }

      // Epic Ingestion Breakdown
      item {
        AboutSectionHeading("Epic Ingestion Breakdown")
        Surface(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          val epic = uiState.epicDiagnostics
          if (epic == null) {
            Text(
              text = "No live Epic Games Store deals sync recorded in this session yet.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(14.dp),
            )
          } else {
            Column(modifier = Modifier.fillMaxWidth()) {
              AboutKeyValueRow("Region / Currency", "${epic.regionCode} (${epic.currencyCode})")
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              AboutKeyValueRow("Free Games CDN", epic.freeFeedStatus)
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              AboutKeyValueRow(
                "Free Feed Items",
                "${epic.freeFeedParsedOffers} parsed / ${epic.freeFeedRawElements} raw",
              )
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              AboutKeyValueRow("Catalog GraphQL", epic.catalogStatus)
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              val reportedLabel = epic.catalogReportedTotal?.toString() ?: "Unknown"
              AboutKeyValueRow(
                "Catalog Items",
                "${epic.catalogParsedDiscounts} parsed / ${epic.catalogRawElements} raw (total $reportedLabel)",
              )
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              AboutKeyValueRow(
                "Parsed Offer Types",
                "${epic.parsedActiveFree} active free · ${epic.parsedUpcomingFree} upcoming · ${epic.parsedPaidDiscounts} paid",
              )
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              AboutKeyValueRow(
                "Filtered Out",
                "Demo ${epic.excludedDemosOrTrials} · F2P ${epic.excludedPermanentlyFree} · Non-disc ${epic.excludedNonDiscounted} · Invalid ${epic.excludedMissingFields}",
              )
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              val todayLabel = epic.displayedOnTodayDeals?.toString() ?: "—"
              AboutKeyValueRow(
                "Deduplicated / Grouped",
                "${epic.deduplicatedWithinEpic} merged · ${epic.finalGroupedEpicDeals} grouped ($todayLabel today)",
              )
              if (epic.notes.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                  text = epic.notes.joinToString("\n"),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
              }
            }
          }
        }
      }

      // Recent Store Sync Events / Error Log
      item {
        AboutSectionHeading("Recent Store Events")
        Surface(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          if (uiState.recentEvents.isEmpty()) {
            Text(
              text = "No store sync events recorded in this session yet.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(14.dp),
            )
          } else {
            Column(modifier = Modifier.fillMaxWidth()) {
              uiState.recentEvents.take(12).forEachIndexed { idx, event ->
                if (idx > 0) {
                  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                Row(
                  modifier = Modifier.fillMaxWidth().padding(12.dp),
                  verticalAlignment = Alignment.Top,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(
                    imageVector =
                      if (event.success) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint =
                      if (event.success) MaterialTheme.colorScheme.tertiary
                      else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp).padding(top = 2.dp),
                  )
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Text(
                        text = "${event.store.shortName} • ${event.operation}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                      )
                      Text(
                        text = formatTimestamp(event.timestampEpochMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Text(
                      text = event.detail,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
            }
          }
        }
      }

      // App & Device Info
      item {
        AboutSectionHeading("App & Device Context")
        Surface(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            AboutKeyValueRow("App Version", "${uiState.appVersionName} (${uiState.appVersionCode})")
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Device", uiState.deviceModel)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Android", "${uiState.androidRelease} (API ${uiState.sdkInt})")
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Active Region", uiState.settings.preferredRegion.displayLabel)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutKeyValueRow("Theme Mode", uiState.settings.themeMode.displayName)
          }
        }
      }
    }
  }
}

@Composable
private fun EndpointDiagnosticCard(
  result: EndpointDiagnosticResult,
  isAmoled: Boolean,
) {
  val (icon, badgeColor, badgeTextColor, label) =
    when (result.health) {
      DiagnosticHealth.PASS ->
        Quadruple(
          Icons.Filled.CheckCircle,
          MaterialTheme.colorScheme.tertiaryContainer,
          MaterialTheme.colorScheme.onTertiaryContainer,
          "PASS",
        )
      DiagnosticHealth.WARN ->
        Quadruple(
          Icons.Filled.WarningAmber,
          MaterialTheme.colorScheme.secondaryContainer,
          MaterialTheme.colorScheme.onSecondaryContainer,
          "WARN",
        )
      DiagnosticHealth.FAIL ->
        Quadruple(
          Icons.Filled.ErrorOutline,
          MaterialTheme.colorScheme.errorContainer,
          MaterialTheme.colorScheme.onErrorContainer,
          "FAIL",
        )
      DiagnosticHealth.IDLE ->
        Quadruple(
          Icons.Filled.HourglassTop,
          MaterialTheme.colorScheme.surfaceContainerHigh,
          MaterialTheme.colorScheme.onSurfaceVariant,
          "IDLE",
        )
    }

  Surface(
    modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
    shape = MaterialTheme.shapes.medium,
    color =
      if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
      else MaterialTheme.colorScheme.surfaceContainer,
    border = appCardBorder(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = badgeTextColor,
        modifier = Modifier.size(20.dp),
      )

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = result.label,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = result.summary,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Surface(
        shape = MaterialTheme.shapes.extraSmall,
        color = badgeColor,
        border = appCardBorder(),
      ) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = badgeTextColor,
          maxLines = 1,
          softWrap = false,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
  }
}

private data class Quadruple<A, B, C, D>(
  val first: A,
  val second: B,
  val third: C,
  val fourth: D,
)
