package com.discounthunter.android.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.discounthunter.android.config.SupportLinksConfig
import com.discounthunter.android.data.local.AccentPreset
import com.discounthunter.android.data.local.AppFontOption
import com.discounthunter.android.data.local.AppThemeMode
import com.discounthunter.android.data.local.UserSettings
import com.discounthunter.android.domain.model.StoreRegion
import com.discounthunter.android.notifications.DealNotificationHelper
import com.discounthunter.android.ui.components.ColorWheelPickerDialog
import com.discounthunter.android.ui.components.openExternalUrl
import com.discounthunter.android.ui.theme.LocalIsAmoled
import com.discounthunter.android.ui.theme.LocalMotionPolicy
import com.discounthunter.android.ui.theme.appCardBorder
import com.discounthunter.android.ui.theme.fontFamilyFor

@Composable
fun SettingsHubScreen(
  settings: UserSettings,
  onOpenAppearance: () -> Unit,
  onOpenPreferences: () -> Unit,
  onOpenSupport: () -> Unit,
  onOpenAbout: () -> Unit,
  onOpenDiagnostics: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("settings_hub"),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = "Settings",
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
          text = "Customize appearance, storefront region, diagnostics, and app info",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    item {
      SettingsSectionLabel("Personalization")
    }

    item {
      SettingsHubCard(
        icon = Icons.Filled.Palette,
        title = "Appearance",
        subtitle =
          "${settings.themeMode.displayName} • ${settings.accentPreset.displayName} • ${settings.fontOption.displayName}",
        onClick = onOpenAppearance,
        testTag = "settings_nav_appearance",
      )
    }

    item {
      SettingsSectionLabel("Catalog & Behavior")
    }

    item {
      SettingsHubCard(
        icon = Icons.Filled.Tune,
        title = "User Preferences",
        subtitle =
          "${settings.preferredRegion.displayLabel} • ${if (settings.samplePreviewMode) "Sample Mode On" else "Live Store APIs"}",
        onClick = onOpenPreferences,
        testTag = "settings_nav_preferences",
      )
    }

    item {
      SettingsSectionLabel("Diagnostics & Info")
    }

    item {
      SettingsHubCard(
        icon = Icons.Filled.BugReport,
        title = "Diagnostics",
        subtitle = "Endpoint checks, storage health, recent errors, and sanitized report export",
        onClick = onOpenDiagnostics,
        testTag = "settings_nav_diagnostics",
      )
    }

    item {
      SettingsHubCard(
        icon = Icons.Filled.Info,
        title = "About",
        subtitle = "App version, updates, build metadata, data sources, and open-source licenses",
        onClick = onOpenAbout,
        testTag = "settings_nav_about",
      )
    }

    item {
      SettingsSectionLabel("Support & Credits")
    }

    item {
      SettingsHubCard(
        icon = Icons.Filled.Favorite,
        title = "Support",
        subtitle = "JuggyBob & JuggyCode channels, GitHub, and storefront transparency",
        onClick = onOpenSupport,
        testTag = "settings_nav_support",
      )
    }
  }
}

@Composable
private fun SettingsSectionLabel(title: String) {
  Text(
    text = title.uppercase(),
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
  )
}

@Composable
private fun SettingsHubCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
  testTag: String,
) {
  val isAmoled = LocalIsAmoled.current
  Surface(
    modifier =
      Modifier.fillMaxWidth()
        .widthIn(max = 640.dp)
        .minimumInteractiveComponentSize()
        .clip(MaterialTheme.shapes.medium)
        .clickable(onClick = onClick)
        .testTag(testTag),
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
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(44.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAppearanceScreen(
  settings: UserSettings,
  onBack: () -> Unit,
  onSelectTheme: (AppThemeMode) -> Unit,
  onSelectAccentPreset: (AccentPreset) -> Unit,
  onConfirmCustomAccent: (Long) -> Unit,
  onSelectFont: (AppFontOption) -> Unit,
  onToggleExpressiveAnimations: (Boolean) -> Unit,
) {
  BackHandler(onBack = onBack)

  var showColorWheel by remember { mutableStateOf(false) }
  var fontDropdownExpanded by remember { mutableStateOf(false) }
  val motion = LocalMotionPolicy.current
  val isAmoled = LocalIsAmoled.current

  Scaffold(
    contentWindowInsets = WindowInsets(0),
    topBar = {
      TopAppBar(
        windowInsets = WindowInsets(0),
        title = { Text("Appearance") },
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
      modifier = Modifier.fillMaxSize().padding(innerPadding).testTag("settings_appearance_screen"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      // 1. Visual 2x2 Theme Preview Selector
      item {
        Column(
          modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Filled.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Theme", style = MaterialTheme.typography.titleMedium)
          }

          val rows = remember { AppThemeMode.entries.chunked(2) }
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { rowModes ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                rowModes.forEach { mode ->
                  ThemeModePreviewCard(
                    mode = mode,
                    selected = settings.themeMode == mode,
                    accent = settings.effectiveAccentColor,
                    onClick = { onSelectTheme(mode) },
                    modifier = Modifier.weight(1f),
                  )
                }
              }
            }
          }
        }
      }

      // 2. Accent Color Row + Custom Color Wheel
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
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(Icons.Filled.ColorLens, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Accent Color", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                text = settings.accentPreset.displayName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
              )
            }

            LazyRow(
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              modifier = Modifier.fillMaxWidth().testTag("accent_color_row"),
            ) {
              items(AccentPreset.entries) { preset ->
                val isCustom = preset == AccentPreset.CUSTOM
                val isSelected = settings.accentPreset == preset
                val swatchColor =
                  if (isCustom) Color(settings.customAccentArgb) else Color(preset.colorArgb)

                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                  modifier =
                    Modifier.minimumInteractiveComponentSize()
                      .clip(MaterialTheme.shapes.small)
                      .clickable {
                        if (isCustom) showColorWheel = true
                        else onSelectAccentPreset(preset)
                      }
                      .padding(6.dp)
                      .testTag("accent_option_${preset.name.lowercase()}"),
                ) {
                  Box(
                    modifier =
                      Modifier.size(48.dp)
                        .clip(CircleShape)
                        .then(
                          if (isCustom) {
                            Modifier.background(
                              Brush.sweepGradient(
                                listOf(
                                  Color.Red,
                                  Color.Yellow,
                                  Color.Green,
                                  Color.Cyan,
                                  Color.Blue,
                                  Color.Magenta,
                                  Color.Red,
                                )
                              )
                            )
                          } else {
                            Modifier.background(swatchColor)
                          }
                        )
                        .border(
                          width = if (isSelected) 3.dp else 1.dp,
                          color =
                            if (isSelected) MaterialTheme.colorScheme.onBackground
                            else MaterialTheme.colorScheme.outlineVariant,
                          shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                  ) {
                    if (isSelected) {
                      Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier =
                          Modifier.size(22.dp)
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                            .padding(3.dp),
                      )
                    }
                  }
                  Text(
                    text = preset.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false,
                    color =
                      if (isSelected) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }

      // 3. Font Dropdown with 15 bundled options + Live Font Preview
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
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.TextFields, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Text("App Font (${AppFontOption.entries.size} options)", style = MaterialTheme.typography.titleMedium)
            }

            ExposedDropdownMenuBox(
              expanded = fontDropdownExpanded,
              onExpandedChange = { fontDropdownExpanded = !fontDropdownExpanded },
              modifier = Modifier.fillMaxWidth(),
            ) {
              OutlinedTextField(
                value = "${settings.fontOption.displayName} — ${settings.fontOption.categoryLabel}",
                onValueChange = {},
                readOnly = true,
                trailingIcon = {
                  ExposedDropdownMenuDefaults.TrailingIcon(expanded = fontDropdownExpanded)
                },
                colors =
                  OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                  ),
                modifier =
                  Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
                    .testTag("font_dropdown_field"),
              )

              ExposedDropdownMenu(
                expanded = fontDropdownExpanded,
                onDismissRequest = { fontDropdownExpanded = false },
              ) {
                AppFontOption.entries.forEach { fontOption ->
                  val previewFamily = remember(fontOption) { fontFamilyFor(fontOption) }
                  DropdownMenuItem(
                    text = {
                      Column {
                        Text(
                          text = fontOption.displayName,
                          fontFamily = previewFamily,
                          fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                          text = fontOption.categoryLabel,
                          style = MaterialTheme.typography.bodySmall,
                          fontFamily = previewFamily,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                    },
                    trailingIcon = {
                      if (settings.fontOption == fontOption) {
                        Icon(
                          imageVector = Icons.Filled.Check,
                          contentDescription = "Selected",
                          tint = MaterialTheme.colorScheme.primary,
                        )
                      }
                    },
                    onClick = {
                      onSelectFont(fontOption)
                      fontDropdownExpanded = false
                    },
                    modifier = Modifier.testTag("font_option_${fontOption.name.lowercase()}"),
                  )
                }
              }
            }

            Surface(
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              border = appCardBorder(),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "Live Typography Preview",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = "$14.99  -50%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                  )
                }
                Text(
                  text = "Cyberpunk 2077 • Steam, Epic & GOG",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "Compare real storefront prices cleanly with ${settings.fontOption.displayName}.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }

      // 4. Expressive Animations Toggle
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
            modifier =
              Modifier.fillMaxWidth()
                .padding(16.dp)
                .testTag("expressive_animations_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Animation,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text("Expressive animations", style = MaterialTheme.typography.titleSmall)
              val note =
                if (motion.systemReducedMotion) {
                  "Device reduced-motion is currently active and overrides expressive motion."
                } else {
                  "Uses Material 3 Expressive spring physics for transitions and loading. Core sorting and viewer transitions remain clear when disabled."
                }
              Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = settings.expressiveAnimations,
              onCheckedChange = onToggleExpressiveAnimations,
              modifier = Modifier.testTag("expressive_animations_switch"),
            )
          }
        }
      }
    }
  }

  if (showColorWheel) {
    ColorWheelPickerDialog(
      initialColor = Color(settings.customAccentArgb),
      onDismiss = { showColorWheel = false },
      onConfirm = { argb ->
        onConfirmCustomAccent(argb)
        showColorWheel = false
      },
    )
  }
}

@Composable
fun ThemeModePreviewCard(
  mode: AppThemeMode,
  selected: Boolean,
  accent: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isAmoled = LocalIsAmoled.current
  val previewBg =
    when (mode) {
      AppThemeMode.LIGHT -> Color(0xFFF7F7F8)
      AppThemeMode.DARK -> Color(0xFF161616)
      AppThemeMode.AMOLED -> Color(0xFF000000)
      AppThemeMode.SYSTEM -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
  val previewSurface =
    when (mode) {
      AppThemeMode.LIGHT -> Color(0xFFFFFFFF)
      AppThemeMode.DARK -> Color(0xFF242424)
      AppThemeMode.AMOLED -> Color(0xFF0E0E0E)
      AppThemeMode.SYSTEM -> MaterialTheme.colorScheme.surface
    }
  val previewOutline =
    when (mode) {
      AppThemeMode.LIGHT -> Color(0xFF969696)
      AppThemeMode.DARK -> Color(0xFF3A3A3E)
      AppThemeMode.AMOLED -> Color(0x2EFFFFFF)
      AppThemeMode.SYSTEM -> MaterialTheme.colorScheme.outlineVariant
    }

  Surface(
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .clip(MaterialTheme.shapes.medium)
        .clickable(onClick = onClick)
        .testTag("theme_option_${mode.name.lowercase()}"),
    shape = MaterialTheme.shapes.medium,
    color =
      if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
      else if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
      else MaterialTheme.colorScheme.surfaceContainer,
    border = appCardBorder(highlighted = selected),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Mini swatch preview of the theme palette
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(previewBg)
            .border(1.dp, previewOutline, RoundedCornerShape(10.dp))
            .padding(6.dp),
      ) {
        Column(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.SpaceBetween,
        ) {
          Box(
            modifier =
              Modifier.fillMaxWidth(0.65f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(accent)
          )
          Box(
            modifier =
              Modifier.fillMaxWidth()
                .height(18.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(previewSurface)
                .border(0.75.dp, previewOutline, RoundedCornerShape(5.dp))
          )
        }
        if (selected) {
          Box(
            modifier =
              Modifier.align(Alignment.TopEnd)
                .size(18.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Filled.Check,
              contentDescription = "Selected",
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(12.dp),
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = mode.displayName,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          softWrap = false,
          color =
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = mode.subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPreferencesScreen(
  settings: UserSettings,
  onBack: () -> Unit,
  onSelectRegion: (StoreRegion) -> Unit,
  onToggleMysteryPlaceholders: (Boolean) -> Unit,
  onToggleAutoRefresh: (Boolean) -> Unit,
  onToggleSampleMode: (Boolean) -> Unit,
  onToggleDealNotifications: (Boolean) -> Unit,
  onClearCaches: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var regionExpanded by remember { mutableStateOf(false) }
  var hasNotificationPermission by remember {
    mutableStateOf(DealNotificationHelper.hasPostPermission(context))
  }
  var permissionDeniedNotice by remember { mutableStateOf(false) }
  val isAmoled = LocalIsAmoled.current

  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        val granted = DealNotificationHelper.hasPostPermission(context)
        hasNotificationPermission = granted
        if (granted) {
          permissionDeniedNotice = false
        }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      val systemAllowed = granted && DealNotificationHelper.hasPostPermission(context)
      hasNotificationPermission = systemAllowed
      if (systemAllowed) {
        permissionDeniedNotice = false
        onToggleDealNotifications(true)
      } else {
        permissionDeniedNotice = true
        onToggleDealNotifications(false)
      }
    }

  val openNotificationSettings: () -> Unit = {
    val appSettingsIntent =
      Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    val fallbackIntent =
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    runCatching { context.startActivity(appSettingsIntent) }
      .onFailure { runCatching { context.startActivity(fallbackIntent) } }
  }

  Scaffold(
    contentWindowInsets = WindowInsets(0),
    topBar = {
      TopAppBar(
        windowInsets = WindowInsets(0),
        title = { Text("User Preferences") },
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
      modifier =
        Modifier.fillMaxSize().padding(innerPadding).testTag("settings_preferences_screen"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        SettingsSectionLabel("Storefront & Region")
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
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Text("Store Region & Currency", style = MaterialTheme.typography.titleMedium)
            }
            Text(
              text =
                "Sets the regional storefront country and currency requested from Steam, Epic Games Store, and GOG.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            ExposedDropdownMenuBox(
              expanded = regionExpanded,
              onExpandedChange = { regionExpanded = !regionExpanded },
            ) {
              OutlinedTextField(
                value = settings.preferredRegion.displayLabel,
                onValueChange = {},
                readOnly = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = regionExpanded) },
                colors =
                  OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                  ),
                modifier =
                  Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
                    .testTag("region_dropdown"),
              )
              ExposedDropdownMenu(
                expanded = regionExpanded,
                onDismissRequest = { regionExpanded = false },
              ) {
                StoreRegion.entries.forEach { region ->
                  DropdownMenuItem(
                    text = { Text(region.displayLabel) },
                    trailingIcon = {
                      if (settings.preferredRegion == region) {
                        Icon(Icons.Filled.Check, contentDescription = "Selected")
                      }
                    },
                    onClick = {
                      onSelectRegion(region)
                      regionExpanded = false
                    },
                  )
                }
              }
            }
          }
        }
      }

      item {
        SettingsSectionLabel("Deal & Giveaway Notifications")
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
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector =
                  if (settings.dealNotificationsEnabled && hasNotificationPermission) {
                    Icons.Filled.NotificationsActive
                  } else {
                    Icons.Filled.NotificationsOff
                  },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text(
                  text = "Deal & giveaway alerts",
                  style = MaterialTheme.typography.titleSmall,
                )
                Text(
                  text =
                    "Alerts you when wishlisted games go on verified sale (title and discount %) or when paid games become temporarily free on Epic, Steam, or GOG. Permanently free games, demos, and sample data are excluded.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.dealNotificationsEnabled,
                onCheckedChange = { wantEnabled ->
                  if (!wantEnabled) {
                    permissionDeniedNotice = false
                    onToggleDealNotifications(false)
                  } else {
                    hasNotificationPermission = DealNotificationHelper.hasPostPermission(context)
                    if (hasNotificationPermission) {
                      permissionDeniedNotice = false
                      onToggleDealNotifications(true)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                      permissionDeniedNotice = true
                      onToggleDealNotifications(false)
                    }
                  }
                },
                modifier = Modifier.testTag("deal_notifications_switch"),
              )
            }

            Text(
              text =
                "Background checks run conservatively about once every 6 hours while connected, subject to Android battery and Doze scheduling.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (permissionDeniedNotice || (settings.dealNotificationsEnabled && !hasNotificationPermission)) {
              Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
              ) {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    text =
                      if (permissionDeniedNotice) {
                        "Notification permission was denied. Deal alerts remain disabled until allowed in Android Notification Settings."
                      } else {
                        "Notifications are currently disabled in Android system settings. Re-enable them to receive alerts."
                      },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                  )
                  OutlinedButton(
                    onClick = openNotificationSettings,
                    border = appCardBorder(),
                    modifier =
                      Modifier.fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_notification_settings_button"),
                  ) {
                    Text("Open Notification Settings", maxLines = 1, softWrap = false)
                  }
                }
              }
            }
          }
        }
      }

      item {
        SettingsSectionLabel("Calendar & Sync Behavior")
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
            PreferenceToggleRow(
              title = "Show unannounced Epic mystery slots",
              subtitle =
                "Displays scheduled \"Not announced yet\" slots on the calendar when Epic hides upcoming giveaway titles.",
              checked = settings.showMysteryPlaceholders,
              onCheckedChange = onToggleMysteryPlaceholders,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PreferenceToggleRow(
              title = "Auto-refresh deals on launch",
              subtitle =
                "Fetches fresh storefront prices automatically when opening Discount Hunter.",
              checked = settings.autoRefreshOnLaunch,
              onCheckedChange = onToggleAutoRefresh,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PreferenceToggleRow(
              title = "Sample Preview Mode (Offline Demo)",
              subtitle =
                "Replaces live store requests with clearly labeled SAMPLE DATA records. Never shows sample entries as live offers.",
              checked = settings.samplePreviewMode,
              onCheckedChange = onToggleSampleMode,
            )
          }
        }
      }

      item {
        SettingsSectionLabel("Local Storage")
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
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text("Storefront Snapshot Cache", style = MaterialTheme.typography.titleSmall)
            Text(
              text =
                "Clears cached store offers used for offline fallback without affecting your saved Wishlist.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
              onClick = onClearCaches,
              border = appCardBorder(),
              modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("clear_cache_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.DeleteOutline,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Clear Cached Store Snapshots", maxLines = 1, softWrap = false)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PreferenceToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      Text(
        subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSupportScreen(
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current
  val isAmoled = LocalIsAmoled.current

  Scaffold(
    contentWindowInsets = WindowInsets(0),
    topBar = {
      TopAppBar(
        windowInsets = WindowInsets(0),
        title = { Text("Support") },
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
      modifier = Modifier.fillMaxSize().padding(innerPadding).testTag("settings_support_screen"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        SettingsSectionLabel("Creator & Project Profiles")
      }

      items(SupportLinksConfig.profiles, key = { it.id }) { profile ->
        val icon =
          when (profile.id) {
            "github" -> Icons.Filled.Code
            else -> Icons.Filled.PlayCircle
          }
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
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(42.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                  )
                }
              }
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = profile.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = profile.displayName,
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = profile.description,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            OutlinedButton(
              onClick = { openExternalUrl(context, profile.url) },
              border = appCardBorder(),
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .testTag("support_link_${profile.id}"),
            ) {
              Text("Open ${profile.displayName}", maxLines = 1, softWrap = false)
              Spacer(modifier = Modifier.width(6.dp))
              Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
      }

      item {
        Spacer(modifier = Modifier.height(4.dp))
        SettingsSectionLabel("Store Data Transparency")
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
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "Public Storefront Integrations",
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text =
                "• Steam: Public Storefront API (featuredcategories, storesearch, appdetails)\n" +
                  "• Epic Games Store: Public freeGamesPromotions CDN feed & store GraphQL catalog\n" +
                  "• GOG: Public catalog.gog.com/v1/catalog & api.gog.com/products endpoints\n\n" +
                  "No private store credentials are embedded in this app. Rate limits or regional storefront blocks are surfaced honestly without fabricating live offers.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
