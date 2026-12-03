package com.discounthunter.android.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.discounthunter.android.data.local.UserSettings
import com.discounthunter.android.data.local.UserSettingsRepository
import com.discounthunter.android.data.repository.DealsRepository
import com.discounthunter.android.data.repository.WishlistRepository
import com.discounthunter.android.domain.logic.DealSortOption
import com.discounthunter.android.domain.logic.DealSorter
import com.discounthunter.android.domain.logic.SearchRelevanceRanker
import com.discounthunter.android.domain.model.CalendarDaySlot
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.domain.model.StoreRegion
import com.discounthunter.android.domain.model.StoreSyncStatus
import com.discounthunter.android.domain.model.UnifiedGameDeal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DealsUiState(
  val selectedDate: LocalDate = LocalDate.now(),
  val calendarDays: List<CalendarDaySlot> = emptyList(),
  val selectedStores: Set<StoreId> = StoreId.entries.toSet(),
  val showFreeOnly: Boolean = false,
  val sortOption: DealSortOption = DealSortOption.DEFAULT,
  val searchQuery: String = "",
  val dealsForSelectedDate: List<UnifiedGameDeal> = emptyList(),
  val totalDealsCountForDate: Int = 0,
  val storeStatuses: Map<StoreId, StoreSyncStatus> =
    StoreId.entries.associateWith { StoreSyncStatus.Idle },
  val isRefreshing: Boolean = false,
  val lastUpdatedEpochMs: Long? = null,
  val isSampleData: Boolean = false,
  val hasSpecialDailyDropPeriod: Boolean = false,
  val region: StoreRegion = StoreRegion.US,
)

class DealsViewModel(
  private val dealsRepository: DealsRepository,
  private val wishlistRepository: WishlistRepository,
  private val settingsRepository: UserSettingsRepository,
) : ViewModel() {

  private val selectedDateFlow = MutableStateFlow(LocalDate.now())
  private val selectedStoresFlow = MutableStateFlow(StoreId.entries.toSet())
  private val showFreeOnlyFlow = MutableStateFlow(false)
  private val sortOptionFlow = MutableStateFlow(DealSortOption.DEFAULT)
  private val searchQueryFlow = MutableStateFlow("")
  private val rawDealsFlow = MutableStateFlow<List<UnifiedGameDeal>>(emptyList())
  private val optimisticWishlistOverridesFlow = MutableStateFlow<Map<String, Long?>>(emptyMap())
  private val storeStatusesFlow =
    MutableStateFlow<Map<StoreId, StoreSyncStatus>>(
      StoreId.entries.associateWith { StoreSyncStatus.Idle }
    )
  private val isRefreshingFlow = MutableStateFlow(false)
  private val lastUpdatedFlow = MutableStateFlow<Long?>(null)
  private val isSampleFlow = MutableStateFlow(false)

  private val stableOrderIndexMap = mutableMapOf<String, Int>()
  private var refreshJob: Job? = null
  private var lastLoadedRegion: StoreRegion? = null
  private var lastLoadedSampleMode: Boolean? = null

  private val filterStateFlow =
    combine(
      selectedDateFlow,
      selectedStoresFlow,
      showFreeOnlyFlow,
      sortOptionFlow,
      searchQueryFlow,
    ) { date, stores, freeOnly, sortOption, query ->
      DealsFilterState(
        selectedDate = date,
        selectedStores = stores,
        freeOnly = freeOnly,
        sortOption = sortOption,
        searchQuery = query,
      )
    }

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

  private val fetchMetaFlow =
    combine(storeStatusesFlow, isRefreshingFlow, lastUpdatedFlow, isSampleFlow) {
      statuses,
      refreshing,
      updatedMs,
      isSample ->
      FetchMeta(statuses, refreshing, updatedMs, isSample)
    }

  val uiState: StateFlow<DealsUiState> =
    combine(
        filterStateFlow,
        rawDealsFlow,
        effectiveWishlistIdsFlow,
        settingsRepository.settingsFlow,
        fetchMetaFlow,
      ) { filter, rawDeals, wishlistedIds, settings, meta ->
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)

        val mergedDeals =
          rawDeals.map { deal ->
            val wishTs = wishlistedIds[deal.id]
            deal.copy(
              isWishlisted = wishTs != null,
              wishlistAddedAtEpochMs = wishTs,
            )
          }

        val dealsOnDate =
          mergedDeals.filter { deal ->
            if (!settings.showMysteryPlaceholders && deal.isMysteryUnannounced) return@filter false
            if (deal.bestAvailableOffer?.price?.isPermanentlyFreeOrDemo == true) return@filter false
            matchesDate(deal, filter.selectedDate, today, zone)
          }

        val storeFilteredDeals =
          DealSorter.filterByStoresAndFree(
            deals = dealsOnDate,
            selectedStores = filter.selectedStores,
            freeOnly = filter.freeOnly,
          )
        val visibleDeals =
          if (filter.searchQuery.isBlank()) {
            storeFilteredDeals
          } else {
            storeFilteredDeals.filter { deal ->
              SearchRelevanceRanker.matchesInDealsFeed(filter.searchQuery, deal)
            }
          }

        val sortedDeals = DealSorter.sort(visibleDeals, filter.sortOption)
        val calendar = buildCalendarSlots(today, mergedDeals, settings, zone)
        val hasDailyDrops = calendar.any { it.isSpecialDailyDropPattern }

        DealsUiState(
          selectedDate = filter.selectedDate,
          calendarDays = calendar,
          selectedStores = filter.selectedStores,
          showFreeOnly = filter.freeOnly,
          sortOption = filter.sortOption,
          searchQuery = filter.searchQuery,
          dealsForSelectedDate = sortedDeals,
          totalDealsCountForDate = dealsOnDate.size,
          storeStatuses = meta.statuses,
          isRefreshing = meta.isRefreshing,
          lastUpdatedEpochMs = meta.lastUpdatedMs,
          isSampleData = meta.isSample,
          hasSpecialDailyDropPeriod = hasDailyDrops,
          region = settings.preferredRegion,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DealsUiState(),
      )

  init {
    viewModelScope.launch {
      settingsRepository.settingsFlow.collect { settings ->
        val regionChanged = lastLoadedRegion != null && lastLoadedRegion != settings.preferredRegion
        val sampleChanged =
          lastLoadedSampleMode != null && lastLoadedSampleMode != settings.samplePreviewMode
        if (lastLoadedRegion == null) {
          if (settings.autoRefreshOnLaunch || settings.samplePreviewMode) {
            refreshDeals(settings)
          } else {
            lastLoadedRegion = settings.preferredRegion
            lastLoadedSampleMode = settings.samplePreviewMode
          }
        } else if (regionChanged || sampleChanged) {
          refreshDeals(settings)
        }
      }
    }
  }

  fun refreshDeals(explicitSettings: UserSettings? = null) {
    refreshJob?.cancel()
    refreshJob =
      viewModelScope.launch {
        val settings = explicitSettings ?: settingsRepository.settingsFlow.first()
        lastLoadedRegion = settings.preferredRegion
        lastLoadedSampleMode = settings.samplePreviewMode
        isRefreshingFlow.value = true
        storeStatusesFlow.value = StoreId.entries.associateWith { StoreSyncStatus.Loading }

        val wishlistedIds = wishlistRepository.wishlistedIdsFlow.first()
        val snapshot =
          dealsRepository.fetchAllDeals(
            region = settings.preferredRegion,
            useSampleMode = settings.samplePreviewMode,
            wishlistedIds = wishlistedIds,
            existingOrderIndex = stableOrderIndexMap.toMap(),
          )

        snapshot.deals.forEach { d ->
          if (!stableOrderIndexMap.containsKey(d.id)) {
            stableOrderIndexMap[d.id] = d.stableOrderIndex
          }
        }
        rawDealsFlow.value = snapshot.deals
        storeStatusesFlow.value = snapshot.storeStatuses
        lastUpdatedFlow.value = snapshot.lastUpdatedEpochMs
        isSampleFlow.value = snapshot.isSampleData
        isRefreshingFlow.value = false

        if (!snapshot.isSampleData) {
          val zone = ZoneId.systemDefault()
          val today = LocalDate.now(zone)
          val epicTodayCount =
            snapshot.deals.count { deal ->
              (settings.showMysteryPlaceholders || !deal.isMysteryUnannounced) &&
                deal.storeOffers[StoreId.EPIC] is StoreOfferState.Available &&
                matchesDate(deal, today, today, zone)
            }
          dealsRepository.recordEpicDisplayedOnTodayDeals(epicTodayCount)
        }

        val entities = wishlistRepository.wishlistEntitiesFlow.first()
        wishlistRepository.syncWithLiveDeals(snapshot.deals.associateBy { it.id }, entities)
      }
  }

  fun selectDate(date: LocalDate) {
    selectedDateFlow.value = date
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

  fun onSearchQueryChanged(query: String) {
    searchQueryFlow.value = query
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

  fun enableSamplePreviewMode() {
    viewModelScope.launch { settingsRepository.setSamplePreviewMode(true) }
  }

  private fun matchesDate(
    deal: UnifiedGameDeal,
    selectedDate: LocalDate,
    today: LocalDate,
    zone: ZoneId,
  ): Boolean {
    val startMs = deal.offerStartEpochMs
    val endMs = deal.offerEndEpochMs

    if (startMs != null || endMs != null) {
      val startDate =
        startMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today
      val endDate =
        endMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: startDate
      return !selectedDate.isBefore(startDate) && !selectedDate.isAfter(endDate)
    }

    return selectedDate == today && !deal.isScheduledUpcoming
  }

  private fun buildCalendarSlots(
    today: LocalDate,
    deals: List<UnifiedGameDeal>,
    settings: UserSettings,
    zone: ZoneId,
  ): List<CalendarDaySlot> {
    val epicShortWindows =
      deals.count { deal ->
        val epicOffer = (deal.storeOffers[StoreId.EPIC] as? StoreOfferState.Available)?.offer
        val start = epicOffer?.offerWindowStartEpochMs
        val end = epicOffer?.offerWindowEndEpochMs
        epicOffer != null &&
          (deal.isFreeOffer || deal.isMysteryUnannounced) &&
          start != null &&
          end != null &&
          (end - start) in 1L..(36L * 3600L * 1000L)
      }
    val hasDailyPattern = epicShortWindows >= 2

    return (-7L..21L).map { offset ->
      val date = today.plusDays(offset)
      val dayDeals =
        deals.filter { deal ->
          if (!settings.showMysteryPlaceholders && deal.isMysteryUnannounced) false
          else if (deal.bestAvailableOffer?.price?.isPermanentlyFreeOrDemo == true) false
          else matchesDate(deal, date, today, zone)
        }
      val hasDailyOnDate =
        hasDailyPattern &&
          dayDeals.any { d ->
            val start = d.offerStartEpochMs
            val end = d.offerEndEpochMs
            start != null && end != null && (end - start) <= 36L * 3600L * 1000L
          }

      CalendarDaySlot(
        date = date,
        hasFreeOffers = dayDeals.any { it.isFreeOffer && !it.isMysteryUnannounced },
        hasPaidDeals = dayDeals.any { !it.isFreeOffer && !it.isMysteryUnannounced },
        hasScheduledUpcoming = dayDeals.any { it.isScheduledUpcoming && !it.isMysteryUnannounced },
        hasMysteryUnannounced = dayDeals.any { it.isMysteryUnannounced },
        isSpecialDailyDropPattern = hasDailyOnDate,
      )
    }
  }

  private data class DealsFilterState(
    val selectedDate: LocalDate,
    val selectedStores: Set<StoreId>,
    val freeOnly: Boolean,
    val sortOption: DealSortOption,
    val searchQuery: String,
  )

  private data class FetchMeta(
    val statuses: Map<StoreId, StoreSyncStatus>,
    val isRefreshing: Boolean,
    val lastUpdatedMs: Long?,
    val isSample: Boolean,
  )

  class Factory(
    private val dealsRepository: DealsRepository,
    private val wishlistRepository: WishlistRepository,
    private val settingsRepository: UserSettingsRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return DealsViewModel(dealsRepository, wishlistRepository, settingsRepository) as T
    }
  }
}
