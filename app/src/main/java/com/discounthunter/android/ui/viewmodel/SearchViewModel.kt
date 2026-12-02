package com.discounthunter.android.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.discounthunter.android.data.local.UserSettingsRepository
import com.discounthunter.android.data.repository.DealsRepository
import com.discounthunter.android.data.repository.SearchProgressSnapshot
import com.discounthunter.android.data.repository.WishlistRepository
import com.discounthunter.android.domain.logic.DealSortOption
import com.discounthunter.android.domain.logic.DealSorter
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreSyncStatus
import com.discounthunter.android.domain.model.UnifiedGameDeal
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
  val query: String = "",
  val results: List<UnifiedGameDeal> = emptyList(),
  val totalMatchingCount: Int = 0,
  val selectedStores: Set<StoreId> = StoreId.entries.toSet(),
  val showFreeOnly: Boolean = false,
  val sortOption: DealSortOption = DealSortOption.DEFAULT,
  val storeStatuses: Map<StoreId, StoreSyncStatus> =
    StoreId.entries.associateWith { StoreSyncStatus.Idle },
  val isSearching: Boolean = false,
  val hasSearched: Boolean = false,
  val isSampleData: Boolean = false,
)

class SearchViewModel(
  private val dealsRepository: DealsRepository,
  private val wishlistRepository: WishlistRepository,
  private val settingsRepository: UserSettingsRepository,
) : ViewModel() {

  private val queryFlow = MutableStateFlow("")
  private val selectedStoresFlow = MutableStateFlow(StoreId.entries.toSet())
  private val showFreeOnlyFlow = MutableStateFlow(false)
  private val sortOptionFlow = MutableStateFlow(DealSortOption.DEFAULT)
  private val rawProgressFlow =
    MutableStateFlow(
      SearchProgressSnapshot(
        query = "",
        results = emptyList(),
        storeStatuses = StoreId.entries.associateWith { StoreSyncStatus.Idle },
        isAnyLoading = false,
        isSampleData = false,
      )
    )
  private val optimisticWishlistOverridesFlow = MutableStateFlow<Map<String, Long?>>(emptyMap())
  private val hasSearchedFlow = MutableStateFlow(false)

  private val searchGeneration = AtomicLong(0L)
  private var searchJob: Job? = null
  private var debounceJob: Job? = null

  private val effectiveWishlistIdsFlow =
    combine(
      wishlistRepository.wishlistedIdsFlow,
      optimisticWishlistOverridesFlow,
    ) { persisted, overrides ->
      if (overrides.isEmpty()) {
        persisted
      } else {
        val merged = persisted.toMutableMap()
        for ((id, ts) in overrides) {
          if (ts != null) merged[id] = ts else merged.remove(id)
        }
        merged
      }
    }

  private val filterStateFlow =
    combine(selectedStoresFlow, showFreeOnlyFlow, sortOptionFlow) { stores, freeOnly, sortOption ->
      SearchFilterState(
        selectedStores = stores,
        showFreeOnly = freeOnly,
        sortOption = sortOption,
      )
    }

  val uiState: StateFlow<SearchUiState> =
    combine(
        queryFlow,
        rawProgressFlow,
        effectiveWishlistIdsFlow,
        hasSearchedFlow,
        filterStateFlow,
      ) { query, progress, wishlistedIds, hasSearched, filter ->
        val activeProgress =
          if (progress.query.trim() == query.trim()) {
            progress
          } else {
            SearchProgressSnapshot(
              query = query,
              results = emptyList(),
              storeStatuses = StoreId.entries.associateWith { StoreSyncStatus.Idle },
              isAnyLoading = hasSearched && query.isNotBlank(),
              isSampleData = false,
            )
          }

        // Re-apply current wishlist state (persisted + optimistic) to query-matched results,
        // apply shared Store/Free filters, and pin wishlisted matches at the top cleanly.
        val wishlistOverlayed =
          activeProgress.results.map { deal ->
            val wishTs = wishlistedIds[deal.id]
            deal.copy(isWishlisted = wishTs != null, wishlistAddedAtEpochMs = wishTs)
          }
        val filteredResults =
          DealSorter.filterByStoresAndFree(
            deals = wishlistOverlayed,
            selectedStores = filter.selectedStores,
            freeOnly = filter.showFreeOnly,
          )
        val sortedResults = DealSorter.sortSearchResults(filteredResults, filter.sortOption)

        SearchUiState(
          query = query,
          results = sortedResults,
          totalMatchingCount = wishlistOverlayed.size,
          selectedStores = filter.selectedStores,
          showFreeOnly = filter.showFreeOnly,
          sortOption = filter.sortOption,
          storeStatuses = activeProgress.storeStatuses,
          isSearching = activeProgress.isAnyLoading,
          hasSearched = hasSearched,
          isSampleData = activeProgress.isSampleData,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SearchUiState(),
      )

  fun onQueryChanged(newQuery: String) {
    queryFlow.value = newQuery
    debounceJob?.cancel()
    if (newQuery.isBlank()) {
      searchJob?.cancel()
      searchGeneration.incrementAndGet()
      hasSearchedFlow.value = false
      rawProgressFlow.value =
        SearchProgressSnapshot(
          query = "",
          results = emptyList(),
          storeStatuses = StoreId.entries.associateWith { StoreSyncStatus.Idle },
          isAnyLoading = false,
          isSampleData = false,
        )
      return
    }
    debounceJob =
      viewModelScope.launch {
        delay(380L)
        executeSearch(newQuery)
      }
  }

  fun submitSearch() {
    debounceJob?.cancel()
    val current = queryFlow.value
    if (current.isNotBlank()) {
      executeSearch(current)
    }
  }

  fun retrySearch() {
    val current = queryFlow.value
    if (current.isNotBlank()) {
      executeSearch(current)
    }
  }

  fun toggleStoreFilter(store: StoreId) {
    selectedStoresFlow.update { current ->
      if (store in current) current - store else current + store
    }
  }

  fun selectAllStores() {
    selectedStoresFlow.value = StoreId.entries.toSet()
  }

  fun toggleFreeOnly() {
    showFreeOnlyFlow.value = !showFreeOnlyFlow.value
  }

  fun selectSortOption(option: DealSortOption) {
    sortOptionFlow.value = option
  }

  fun toggleWishlist(deal: UnifiedGameDeal) {
    if (deal.isMysteryUnannounced) return
    val nextTimestamp = if (deal.isWishlisted) null else System.currentTimeMillis()
    optimisticWishlistOverridesFlow.update { current -> current + (deal.id to nextTimestamp) }
    viewModelScope.launch {
      try {
        wishlistRepository.toggleWishlist(deal)
      } finally {
        optimisticWishlistOverridesFlow.update { current -> current - deal.id }
      }
    }
  }

  private fun executeSearch(query: String) {
    searchJob?.cancel()
    val generation = searchGeneration.incrementAndGet()
    hasSearchedFlow.value = true

    searchJob =
      viewModelScope.launch {
        val settings = settingsRepository.settingsFlow.first()
        val wishIds = wishlistRepository.wishlistedIdsFlow.first()
        dealsRepository
          .searchAcrossStores(
            query = query,
            region = settings.preferredRegion,
            useSampleMode = settings.samplePreviewMode,
            wishlistedIds = wishIds,
          )
          .collect { snapshot ->
            // Ignore stale out-of-order emissions from superseded searches
            if (searchGeneration.get() == generation && queryFlow.value.trim() == query.trim()) {
              rawProgressFlow.value = snapshot
            }
          }
      }
  }

  private data class SearchFilterState(
    val selectedStores: Set<StoreId>,
    val showFreeOnly: Boolean,
    val sortOption: DealSortOption,
  )

  class Factory(
    private val dealsRepository: DealsRepository,
    private val wishlistRepository: WishlistRepository,
    private val settingsRepository: UserSettingsRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return SearchViewModel(dealsRepository, wishlistRepository, settingsRepository) as T
    }
  }
}
