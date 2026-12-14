package com.discounthunter.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.discounthunter.android.R
import com.discounthunter.android.domain.logic.DealSortOption
import com.discounthunter.android.domain.model.CalendarDaySlot
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreSyncStatus
import com.discounthunter.android.domain.model.UnifiedGameDeal
import com.discounthunter.android.ui.components.DealCard
import com.discounthunter.android.ui.components.ExpressiveLoader
import com.discounthunter.android.ui.components.StoreFilterAndSortRow
import com.discounthunter.android.ui.components.formatLastUpdated
import com.discounthunter.android.ui.theme.LocalIsAmoled
import com.discounthunter.android.ui.theme.LocalMotionPolicy
import com.discounthunter.android.ui.theme.appCardBorder
import com.discounthunter.android.ui.viewmodel.DealsUiState
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DealsScreen(
  uiState: DealsUiState,
  onSelectDate: (LocalDate) -> Unit,
  onToggleStore: (StoreId) -> Unit,
  onSelectAllStores: () -> Unit,
  onToggleFreeOnly: () -> Unit,
  onSelectSort: (DealSortOption) -> Unit,
  onSearchQueryChanged: (String) -> Unit,
  onRefresh: () -> Unit,
  onToggleWishlist: (UnifiedGameDeal) -> Unit,
  onOpenDetails: (UnifiedGameDeal) -> Unit,
  onEnableSampleMode: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val zone = ZoneId.systemDefault()
  val today = LocalDate.now(zone)
  val motion = LocalMotionPolicy.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val calendarListState = rememberLazyListState()
  val gridState = rememberLazyGridState()

  LaunchedEffect(uiState.calendarDays.size) {
    val todayIdx = uiState.calendarDays.indexOfFirst { it.date == today }
    if (todayIdx > 0) {
      calendarListState.scrollToItem((todayIdx - 1).coerceAtLeast(0))
    }
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val useTwoColumns = maxWidth >= 760.dp

    LazyVerticalGrid(
      state = gridState,
      columns = GridCells.Fixed(if (useTwoColumns) 2 else 1),
      modifier = Modifier.fillMaxSize().testTag("deals_list"),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Top Header
      item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = "Deals",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
              )
              val subtitle =
                buildString {
                  append("${uiState.region.countryCode} · ${uiState.region.currencyCode}")
                  uiState.lastUpdatedEpochMs?.let { ts ->
                    append("  •  Updated ${formatLastUpdated(ts)}")
                  }
                }
              Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
              AnimatedVisibility(
                visible = uiState.selectedDate != today,
                enter = fadeIn(tween(180)) + expandVertically(),
                exit = fadeOut(tween(150)) + shrinkVertically(),
              ) {
                TextButton(
                  onClick = { onSelectDate(today) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Today,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Today", maxLines = 1, softWrap = false)
                }
              }
              IconButton(
                onClick = onRefresh,
                enabled = !uiState.isRefreshing,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("refresh_deals_button"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Refresh,
                  contentDescription = "Refresh deals",
                  tint = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }

          AnimatedVisibility(visible = uiState.isSampleData) {
            Surface(
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.errorContainer,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.WarningAmber,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text =
                    "Sample Preview Mode is enabled. Prices and schedules shown below are labeled sample records, not live store offers.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                )
              }
            }
          }
        }
      }

      // Horizontally Scrollable Calendar Row (full-bleed via negative horizontal padding compensation inside LazyVerticalGrid)
      item(key = "calendar_row", span = { GridItemSpan(maxLineSpan) }) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          LazyRow(
            state = calendarListState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().testTag("deals_calendar_row"),
          ) {
            items(uiState.calendarDays, key = { it.date.toString() }) { slot ->
              CalendarDayChip(
                slot = slot,
                isSelected = slot.date == uiState.selectedDate,
                isToday = slot.date == today,
                onClick = { onSelectDate(slot.date) },
              )
            }
          }

          if (uiState.hasSpecialDailyDropPeriod) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.CardGiftcard,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(15.dp),
              )
              Text(
                text = "Epic daily promotional drop schedule detected in local time",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      // Compact Filter & Sort Row (directly below the calendar)
      item(key = "filter_and_sort_row", span = { GridItemSpan(maxLineSpan) }) {
        StoreFilterAndSortRow(
          selectedStores = uiState.selectedStores,
          showFreeOnly = uiState.showFreeOnly,
          sortOption = uiState.sortOption,
          onToggleStore = onToggleStore,
          onSelectAllStores = onSelectAllStores,
          onToggleFreeOnly = onToggleFreeOnly,
          onSelectSort = onSelectSort,
          defaultSortLabel = DealSortOption.DEFAULT.label,
        )
      }

      // In-feed Search Bar (in its current place below the filter-and-sort row)
      item(key = "deals_search_row", span = { GridItemSpan(maxLineSpan) }) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchQueryChanged,
            modifier = Modifier.fillMaxWidth().testTag("deals_search_input"),
            placeholder = {
              Text(
                "Filter current deals by title…",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            colors =
              OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
              ),
            leadingIcon = {
              Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
              )
            },
            trailingIcon = {
              if (uiState.searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { onSearchQueryChanged("") },
                  modifier =
                    Modifier.minimumInteractiveComponentSize()
                      .testTag("deals_search_clear_button"),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Clear deals filter",
                  )
                }
              }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { keyboardController?.hide() }),
          )

          val showingCount = uiState.dealsForSelectedDate.size
          val totalCount = uiState.totalDealsCountForDate
          val isFiltered =
            uiState.searchQuery.isNotBlank() ||
              uiState.selectedStores.size < StoreId.entries.size ||
              uiState.showFreeOnly
          Text(
            text =
              if (isFiltered) {
                "Showing $showingCount of $totalCount deals"
              } else {
                "$showingCount ${if (showingCount == 1) "deal" else "deals"}"
              },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      // Content area
      if (uiState.isRefreshing && uiState.dealsForSelectedDate.isEmpty() && uiState.selectedStores.isNotEmpty()) {
        item(key = "loading_state", span = { GridItemSpan(maxLineSpan) }) {
          Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              ExpressiveLoader()
              Text(
                text = "Checking Steam, Epic Games Store, and GOG…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else if (uiState.dealsForSelectedDate.isEmpty()) {
        item(key = "empty_state", span = { GridItemSpan(maxLineSpan) }) {
          DealsEmptyState(
            uiState = uiState,
            today = today,
            onRetry = onRefresh,
            onJumpToday = { onSelectDate(today) },
            onSelectAllStores = onSelectAllStores,
            onClearFilters = {
              onSelectAllStores()
              if (uiState.showFreeOnly) onToggleFreeOnly()
              if (uiState.searchQuery.isNotEmpty()) onSearchQueryChanged("")
            },
            onEnableSampleMode = onEnableSampleMode,
          )
        }
      } else {
        items(uiState.dealsForSelectedDate, key = { it.id }) { deal ->
          Box(
            modifier =
              Modifier.fillMaxWidth()
                .animateItem(
                  fadeInSpec = tween(if (motion.useExpressiveMotion) 220 else 100),
                  fadeOutSpec = tween(if (motion.useExpressiveMotion) 180 else 90),
                  placementSpec =
                    if (motion.useExpressiveMotion) spring(stiffness = 380f, dampingRatio = 0.82f)
                    else tween(140),
                ),
            contentAlignment = Alignment.Center,
          ) {
            DealCard(
              deal = deal,
              onOpenDetails = { onOpenDetails(deal) },
              onToggleWishlist = { onToggleWishlist(deal) },
              modifier = if (useTwoColumns) Modifier.fillMaxWidth() else Modifier.widthIn(max = 600.dp),
            )
          }
        }
      }
    }
  }
}

/**
 * Fixed-width, non-scaled calendar day cell so icons, dots, and borders never thin or compress
 * while scrolling horizontally.
 */
@Composable
private fun CalendarDayChip(
  slot: CalendarDaySlot,
  isSelected: Boolean,
  isToday: Boolean,
  onClick: () -> Unit,
) {
  val bgColor by
    animateColorAsState(
      targetValue =
        when {
          isSelected -> MaterialTheme.colorScheme.primary
          isToday -> MaterialTheme.colorScheme.primaryContainer
          else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
      animationSpec = tween(durationMillis = 160),
      label = "cal_day_bg",
    )
  val textColor =
    when {
      isSelected -> MaterialTheme.colorScheme.onPrimary
      isToday -> MaterialTheme.colorScheme.onPrimaryContainer
      else -> MaterialTheme.colorScheme.onSurface
    }
  val borderColor =
    when {
      isSelected -> MaterialTheme.colorScheme.primary
      isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
      else -> MaterialTheme.colorScheme.outlineVariant
    }

  val dowFmt = remember { DateTimeFormatter.ofPattern("EEE", Locale.getDefault()) }
  val monthFmt = remember { DateTimeFormatter.ofPattern("MMM", Locale.getDefault()) }
  val dowText = if (isToday) "Today" else slot.date.format(dowFmt)
  val monthText = slot.date.format(monthFmt)
  val highlightMonth = isToday || isSelected || slot.date.dayOfMonth == 1

  Surface(
    modifier =
      Modifier.width(64.dp)
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .testTag("calendar_day_${slot.date}"),
    shape = RoundedCornerShape(14.dp),
    color = bgColor,
    border = BorderStroke(1.dp, borderColor),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = dowText,
        style = MaterialTheme.typography.labelSmall,
        color = textColor.copy(alpha = 0.85f),
        maxLines = 1,
        softWrap = false,
      )
      Text(
        text = slot.date.dayOfMonth.toString(),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = textColor,
        maxLines = 1,
        softWrap = false,
      )
      Text(
        text = monthText,
        style = MaterialTheme.typography.labelSmall,
        color = textColor.copy(alpha = if (highlightMonth) 0.9f else 0.55f),
        maxLines = 1,
        softWrap = false,
      )

      // Activity indicator dots / daily-drop icon with explicit requiredSize so stroke & diameter never shrink
      Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth().height(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (slot.isSpecialDailyDropPattern) {
          Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = "Daily drop window",
            tint = if (isSelected) textColor else MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.requiredSize(11.dp),
          )
        } else {
          if (slot.hasFreeOffers) {
            Box(
              modifier =
                Modifier.requiredSize(6.dp)
                  .clip(CircleShape)
                  .background(if (isSelected) textColor else MaterialTheme.colorScheme.tertiary)
            )
          }
          if (slot.hasMysteryUnannounced) {
            Box(
              modifier =
                Modifier.requiredSize(6.dp)
                  .clip(CircleShape)
                  .background(if (isSelected) textColor else Color(0xFFF59E0B))
            )
          }
          if (slot.hasPaidDeals) {
            Box(
              modifier =
                Modifier.requiredSize(6.dp)
                  .clip(CircleShape)
                  .background(
                    if (isSelected) textColor.copy(alpha = 0.82f)
                    else MaterialTheme.colorScheme.primary
                  )
            )
          }
        }
      }
    }
  }
}

@Composable
private fun DealsEmptyState(
  uiState: DealsUiState,
  today: LocalDate,
  onRetry: () -> Unit,
  onJumpToday: () -> Unit,
  onSelectAllStores: () -> Unit,
  onClearFilters: () -> Unit,
  onEnableSampleMode: () -> Unit,
) {
  val isAmoled = LocalIsAmoled.current
  val noStoresSelected = uiState.selectedStores.isEmpty()
  val allFailedOrOffline =
    uiState.storeStatuses.values.all {
      it is StoreSyncStatus.Offline ||
        it is StoreSyncStatus.Error ||
        it is StoreSyncStatus.RateLimited
    }
  val hasStoreFilter = uiState.selectedStores.size < StoreId.entries.size
  val hasFilters =
    hasStoreFilter ||
      uiState.showFreeOnly ||
      uiState.searchQuery.isNotBlank()
  val isFuture = uiState.selectedDate.isAfter(today)
  val isPast = uiState.selectedDate.isBefore(today)
  val dateStr =
    uiState.selectedDate.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))

  Surface(
    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    shape = MaterialTheme.shapes.large,
    color =
      if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
      else MaterialTheme.colorScheme.surfaceContainer,
    border = appCardBorder(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector =
          when {
            noStoresSelected -> Icons.Filled.EventBusy
            allFailedOrOffline -> Icons.Filled.WarningAmber
            isFuture -> Icons.Filled.CalendarMonth
            else -> Icons.Filled.EventBusy
          },
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(44.dp),
      )

      val headline =
        when {
          noStoresSelected -> "No stores selected"
          allFailedOrOffline && !uiState.isSampleData -> "Stores unreachable right now"
          hasFilters -> "No matching deals on $dateStr"
          isFuture -> "No deals scheduled for $dateStr"
          isPast -> "No deals recorded for $dateStr"
          else -> "No deals found right now"
        }

      val body =
        when {
          noStoresSelected ->
            "Steam, Epic Games Store, and GOG filters are all turned off. Restore all stores to browse active offers."
          allFailedOrOffline && !uiState.isSampleData ->
            "Steam, Epic Games Store, or GOG could not be reached from this device or network. Check connectivity and retry, or enable labeled Sample Preview Mode to inspect the interface offline."
          hasFilters ->
            "Try clearing your search, store, or free-only filters to see all available offers for $dateStr."
          isFuture ->
            "No offer has been announced or scheduled for this date yet. Upcoming Epic Games Store offers appear here once published; unannounced mystery drops are only shown when listed by the store."
          isPast ->
            "Live storefront APIs only list currently active deals and upcoming Epic promotions. Jump to Today to browse active offers."
          else -> "Tap Retry to refresh store feeds."
        }

      Text(
        text = headline,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
      Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(top = 4.dp),
      ) {
        if (noStoresSelected) {
          Button(
            onClick = onSelectAllStores,
            modifier = Modifier.testTag("restore_all_stores_button"),
          ) {
            Text("Restore All Stores", maxLines = 1, softWrap = false)
          }
          if (uiState.showFreeOnly || uiState.searchQuery.isNotBlank()) {
            OutlinedButton(
              onClick = onClearFilters,
              border = appCardBorder(),
            ) {
              Text("Clear Filters", maxLines = 1, softWrap = false)
            }
          }
        } else {
          if (hasFilters) {
            OutlinedButton(
              onClick = onClearFilters,
              border = appCardBorder(),
            ) {
              Text("Clear Filters", maxLines = 1, softWrap = false)
            }
          }
          if (isPast || isFuture) {
            Button(onClick = onJumpToday) {
              Text("Jump to Today", maxLines = 1, softWrap = false)
            }
          } else {
            Button(onClick = onRetry) {
              Text(stringResource(R.string.action_retry), maxLines = 1, softWrap = false)
            }
          }
        }
      }

      if (!noStoresSelected && allFailedOrOffline && !uiState.isSampleData) {
        TextButton(onClick = onEnableSampleMode) {
          Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Preview Labeled Sample Data (Offline)", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}
