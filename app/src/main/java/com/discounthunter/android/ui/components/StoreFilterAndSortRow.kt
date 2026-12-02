package com.discounthunter.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.discounthunter.android.domain.logic.DealSortOption
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.ui.theme.LocalStorePalette

/**
 * Single compact, horizontally scrollable row shared by Deals and Search:
 * 1. Multi-select store filters (Steam, Epic, GOG) + inline "All" restore chip when partial/empty
 * 2. Free Only toggle
 * 3. Compact Sort control opening the sort options dropdown
 */
@Composable
fun StoreFilterAndSortRow(
  selectedStores: Set<StoreId>,
  showFreeOnly: Boolean,
  sortOption: DealSortOption,
  onToggleStore: (StoreId) -> Unit,
  onSelectAllStores: () -> Unit,
  onToggleFreeOnly: () -> Unit,
  onSelectSort: (DealSortOption) -> Unit,
  modifier: Modifier = Modifier,
  defaultSortLabel: String = DealSortOption.DEFAULT.label,
) {
  val palette = LocalStorePalette.current
  var sortMenuExpanded by remember { mutableStateOf(false) }

  Row(
    modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // 1. Multi-select Store filters: Steam, Epic, GOG
    for (store in StoreId.entries) {
      val storeColors = palette.forStore(store)
      val selected = store in selectedStores
      FilterChip(
        selected = selected,
        onClick = { onToggleStore(store) },
        label = { Text(store.shortName, maxLines = 1, softWrap = false) },
        leadingIcon = {
          Box(
            modifier =
              Modifier.requiredSize(9.dp)
                .clip(CircleShape)
                .background(
                  if (selected) storeColors.border
                  else storeColors.border.copy(alpha = 0.55f)
                )
          )
        },
        border =
          FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = storeColors.border,
          ),
        colors =
          FilterChipDefaults.filterChipColors(
            selectedContainerColor = storeColors.container,
            selectedLabelColor = storeColors.content,
          ),
        modifier = Modifier.testTag("filter_store_${store.name.lowercase()}"),
      )
    }

    // Compact inline restore-all chip when any store is deselected
    AnimatedVisibility(
      visible = selectedStores.size < StoreId.entries.size,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      FilterChip(
        selected = false,
        onClick = onSelectAllStores,
        label = { Text("All", maxLines = 1, softWrap = false) },
        leadingIcon = {
          Icon(
            imageVector = Icons.Filled.SelectAll,
            contentDescription = "Select all stores",
            modifier = Modifier.requiredSize(15.dp),
          )
        },
        border =
          FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = false,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
          ),
        modifier = Modifier.testTag("filter_all_stores"),
      )
    }

    // 2. Free Only toggle
    FilterChip(
      selected = showFreeOnly,
      onClick = onToggleFreeOnly,
      label = { Text("Free Only", maxLines = 1, softWrap = false) },
      leadingIcon = {
        Icon(
          imageVector = Icons.Filled.CardGiftcard,
          contentDescription = null,
          modifier = Modifier.requiredSize(16.dp),
        )
      },
      border =
        FilterChipDefaults.filterChipBorder(
          enabled = true,
          selected = showFreeOnly,
          borderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
      modifier = Modifier.testTag("filter_free_only"),
    )

    // 3. Compact Sort control
    Box {
      val isCustomSort = sortOption != DealSortOption.DEFAULT
      FilterChip(
        selected = isCustomSort,
        onClick = { sortMenuExpanded = true },
        label = {
          Text(
            text = if (isCustomSort) compactSortLabel(sortOption) else "Sort",
            maxLines = 1,
            softWrap = false,
          )
        },
        leadingIcon = {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Sort,
            contentDescription = null,
            modifier = Modifier.requiredSize(16.dp),
          )
        },
        trailingIcon = {
          Icon(
            imageVector = Icons.Filled.ArrowDropDown,
            contentDescription = null,
            modifier = Modifier.requiredSize(18.dp),
          )
        },
        border =
          FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = isCustomSort,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
          ),
        modifier = Modifier.testTag("filter_sort_button"),
      )

      DropdownMenu(
        expanded = sortMenuExpanded,
        onDismissRequest = { sortMenuExpanded = false },
      ) {
        DealSortOption.entries.forEach { option ->
          val optionLabel =
            if (option == DealSortOption.DEFAULT) defaultSortLabel else option.label
          DropdownMenuItem(
            text = { Text(optionLabel) },
            trailingIcon = {
              if (sortOption == option) {
                Icon(
                  imageVector = Icons.Filled.Check,
                  contentDescription = "Selected",
                  tint = MaterialTheme.colorScheme.primary,
                )
              }
            },
            onClick = {
              onSelectSort(option)
              sortMenuExpanded = false
            },
            modifier = Modifier.testTag("filter_sort_option_${option.name.lowercase()}"),
          )
        }
      }
    }
  }
}

private fun compactSortLabel(option: DealSortOption): String =
  when (option) {
    DealSortOption.DEFAULT -> "Sort"
    DealSortOption.NAME_ASC -> "Sort: A–Z"
    DealSortOption.PRICE_DESC -> "Sort: High–Low"
    DealSortOption.PRICE_ASC -> "Sort: Low–High"
  }
