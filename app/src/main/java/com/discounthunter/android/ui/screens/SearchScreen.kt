package com.discounthunter.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.discounthunter.android.R
import com.discounthunter.android.domain.logic.DealSortOption
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreSyncStatus
import com.discounthunter.android.domain.model.UnifiedGameDeal
import com.discounthunter.android.ui.components.DealCard
import com.discounthunter.android.ui.components.ExpressiveLoader
import com.discounthunter.android.ui.components.StoreFilterAndSortRow
import com.discounthunter.android.ui.theme.LocalIsAmoled
import com.discounthunter.android.ui.theme.LocalMotionPolicy
import com.discounthunter.android.ui.theme.appCardBorder
import com.discounthunter.android.ui.viewmodel.SearchUiState
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
  uiState: SearchUiState,
  onQueryChanged: (String) -> Unit,
  onSubmitSearch: () -> Unit,
  onRetrySearch: () -> Unit,
  onToggleStore: (StoreId) -> Unit,
  onSelectAllStores: () -> Unit,
  onToggleFreeOnly: () -> Unit,
  onSelectSort: (DealSortOption) -> Unit,
  onToggleWishlist: (UnifiedGameDeal) -> Unit,
  onOpenDetails: (UnifiedGameDeal) -> Unit,
  modifier: Modifier = Modifier,
) {
  val keyboardController = LocalSoftwareKeyboardController.current
  val motion = LocalMotionPolicy.current
  val isAmoled = LocalIsAmoled.current
  val gridState = rememberLazyGridState()
  val coroutineScope = rememberCoroutineScope()

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val useTwoColumns = maxWidth >= 760.dp

    Column(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Search",
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onBackground,
          maxLines = 1,
        )

        OutlinedTextField(
          value = uiState.query,
          onValueChange = onQueryChanged,
          modifier = Modifier.fillMaxWidth().testTag("search_input"),
          placeholder = {
            Text(
              "Search Steam, Epic Games Store, and GOG…",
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
            if (uiState.query.isNotEmpty()) {
              IconButton(
                onClick = { onQueryChanged("") },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("search_clear_button"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Close,
                  contentDescription = "Clear search",
                )
              }
            }
          },
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          keyboardActions =
            KeyboardActions(
              onSearch = {
                keyboardController?.hide()
                onSubmitSearch()
              }
            ),
        )

        StoreFilterAndSortRow(
          selectedStores = uiState.selectedStores,
          showFreeOnly = uiState.showFreeOnly,
          sortOption = uiState.sortOption,
          onToggleStore = onToggleStore,
          onSelectAllStores = onSelectAllStores,
          onToggleFreeOnly = onToggleFreeOnly,
          onSelectSort = onSelectSort,
          defaultSortLabel = "Relevance",
        )
      }

      val bodyPhase =
        when {
          !uiState.hasSearched -> SearchPhase.IDLE
          uiState.isSearching && uiState.totalMatchingCount == 0 && uiState.selectedStores.isNotEmpty() ->
            SearchPhase.LOADING
          uiState.results.isEmpty() -> SearchPhase.EMPTY
          else -> SearchPhase.RESULTS
        }

      AnimatedContent(
        targetState = bodyPhase,
        transitionSpec = {
          if (motion.useExpressiveMotion) {
            fadeIn(tween(220)) togetherWith fadeOut(tween(160))
          } else {
            fadeIn(tween(100)) togetherWith fadeOut(tween(90))
          }
        },
        modifier = Modifier.fillMaxSize(),
        label = "search_phase_transition",
      ) { phase ->
        when (phase) {
          SearchPhase.IDLE -> {
            Box(
              modifier = Modifier.fillMaxSize().padding(24.dp),
              contentAlignment = Alignment.Center,
            ) {
              Surface(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color =
                  if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
                  else MaterialTheme.colorScheme.surfaceContainer,
                border = appCardBorder(),
              ) {
                Column(
                  modifier = Modifier.padding(24.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp),
                  )
                  Text(
                    text = "Compare prices across all 3 stores",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                  )
                  Text(
                    text =
                      "Type any game title to query Steam, Epic Games Store, and GOG concurrently. Results stream in as each store responds.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                  )
                }
              }
            }
          }

          SearchPhase.LOADING -> {
            Box(
              modifier = Modifier.fillMaxSize(),
              contentAlignment = Alignment.Center,
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                ExpressiveLoader()
                Text(
                  text = "Searching stores for \"${uiState.query}\"…",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          SearchPhase.EMPTY -> {
            val noStoresSelected = uiState.selectedStores.isEmpty()
            val hiddenByFilters = !noStoresSelected && uiState.totalMatchingCount > 0
            val allFailed =
              !noStoresSelected &&
                !hiddenByFilters &&
                uiState.storeStatuses.values.all {
                  it is StoreSyncStatus.Error ||
                    it is StoreSyncStatus.Offline ||
                    it is StoreSyncStatus.RateLimited
                }
            Box(
              modifier = Modifier.fillMaxSize().padding(24.dp),
              contentAlignment = Alignment.Center,
            ) {
              Surface(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color =
                  if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
                  else MaterialTheme.colorScheme.surfaceContainer,
                border = appCardBorder(),
              ) {
                Column(
                  modifier = Modifier.padding(24.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.SearchOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(42.dp),
                  )
                  Text(
                    text =
                      when {
                        noStoresSelected -> "No stores selected"
                        hiddenByFilters -> "No matching results with current filters"
                        allFailed -> "Search failed across stores"
                        else -> "No games found for \"${uiState.query}\""
                      },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                  )
                  Text(
                    text =
                      when {
                        noStoresSelected ->
                          "Steam, Epic Games Store, and GOG filters are all turned off. Restore all stores to view matching games."
                        hiddenByFilters ->
                          "0 of ${uiState.totalMatchingCount} results match the active store or Free Only filters."
                        allFailed -> "Check your internet connection or try again in a moment."
                        else -> "Try a shorter keyword or check spelling."
                      },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                  )
                  Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (noStoresSelected) {
                      Button(
                        onClick = onSelectAllStores,
                        modifier = Modifier.testTag("search_restore_all_stores_button"),
                      ) {
                        Text("Restore All Stores", maxLines = 1, softWrap = false)
                      }
                    } else if (hiddenByFilters) {
                      OutlinedButton(
                        onClick = {
                          onSelectAllStores()
                          if (uiState.showFreeOnly) onToggleFreeOnly()
                        },
                        border = appCardBorder(),
                      ) {
                        Text("Clear Filters", maxLines = 1, softWrap = false)
                      }
                    } else if (allFailed) {
                      Button(onClick = onRetrySearch) {
                        Text(stringResource(R.string.action_retry), maxLines = 1, softWrap = false)
                      }
                    }
                  }
                }
              }
            }
          }

          SearchPhase.RESULTS -> {
            Column(modifier = Modifier.fillMaxSize()) {
              if (uiState.isSearching) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                  ExpressiveLoader(size = 24.dp)
                  Text(
                    text = "Showing partial results while remaining stores finish…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(if (useTwoColumns) 2 else 1),
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("search_results_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                // Stable zero-height top anchor prevents LazyVerticalGrid from chasing the former #1 item
                // down the viewport when a lower item is starred and promoted to the top.
                item(key = "search_results_top_anchor", span = { GridItemSpan(maxLineSpan) }) {
                  Spacer(modifier = Modifier.height(1.dp))
                }

                items(uiState.results, key = { it.id }) { deal ->
                  Box(
                    modifier =
                      Modifier.fillMaxWidth()
                        .animateItem(
                          fadeInSpec = tween(if (motion.useExpressiveMotion) 200 else 100),
                          fadeOutSpec = tween(if (motion.useExpressiveMotion) 160 else 90),
                          placementSpec =
                            if (motion.useExpressiveMotion) spring(stiffness = 380f, dampingRatio = 0.82f)
                            else tween(140),
                        ),
                    contentAlignment = Alignment.Center,
                  ) {
                    DealCard(
                      deal = deal,
                      onOpenDetails = { onOpenDetails(deal) },
                      onToggleWishlist = {
                        val isStarring = !deal.isWishlisted
                        onToggleWishlist(deal)
                        if (isStarring && gridState.firstVisibleItemIndex > 1) {
                          coroutineScope.launch { gridState.animateScrollToItem(0) }
                        }
                      },
                      modifier =
                        if (useTwoColumns) Modifier.fillMaxWidth() else Modifier.widthIn(max = 600.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

private enum class SearchPhase {
  IDLE,
  LOADING,
  EMPTY,
  RESULTS,
}
