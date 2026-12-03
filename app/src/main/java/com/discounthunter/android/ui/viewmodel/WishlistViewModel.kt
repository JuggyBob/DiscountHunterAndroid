package com.discounthunter.android.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.discounthunter.android.data.local.UserSettingsRepository
import com.discounthunter.android.data.local.WishlistEntity
import com.discounthunter.android.data.repository.DealsRepository
import com.discounthunter.android.data.repository.WishlistRepository
import com.discounthunter.android.domain.model.UnifiedGameDeal
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WishlistUiState(
  val items: List<UnifiedGameDeal> = emptyList(),
  val isClearingAll: Boolean = false,
  val clearingRevealIds: Set<String> = emptySet(),
  val isRefreshingPrices: Boolean = false,
)

class WishlistViewModel(
  private val wishlistRepository: WishlistRepository,
  private val dealsRepository: DealsRepository,
  private val settingsRepository: UserSettingsRepository,
) : ViewModel() {

  private val isClearingAllFlow = MutableStateFlow(false)
  private val clearingIdsFlow = MutableStateFlow<Set<String>>(emptySet())
  private val isRefreshingFlow = MutableStateFlow(false)
  private val liveUpdatesFlow = MutableStateFlow<Map<String, UnifiedGameDeal>>(emptyMap())

  private val _undoBannerEvents = MutableSharedFlow<Int>(extraBufferCapacity = 1)
  val undoBannerEvents: SharedFlow<Int> = _undoBannerEvents.asSharedFlow()

  private var lastClearedBackup: List<WishlistEntity> = emptyList()

  val uiState: StateFlow<WishlistUiState> =
    combine(
        wishlistRepository.wishlistEntitiesFlow,
        liveUpdatesFlow,
        isClearingAllFlow,
        clearingIdsFlow,
        isRefreshingFlow,
      ) { entities, liveMap, isClearing, clearingIds, refreshing ->
        val cachedLookup =
          entities.mapNotNull { e -> dealsRepository.getCachedDeal(e.gameId)?.let { e.gameId to it } }.toMap()
        val combinedLookup = cachedLookup + liveMap
        val mapped = wishlistRepository.mapEntitiesToDeals(entities, combinedLookup)
        WishlistUiState(
          items = mapped,
          isClearingAll = isClearing,
          clearingRevealIds = clearingIds,
          isRefreshingPrices = refreshing,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = WishlistUiState(),
      )

  fun removeSingle(deal: UnifiedGameDeal) {
    if (isClearingAllFlow.value) return
    viewModelScope.launch { wishlistRepository.removeById(deal.id) }
  }

  fun removeAllCoordinated(animateExpressive: Boolean) {
    if (isClearingAllFlow.value) return
    viewModelScope.launch {
      val currentEntities = wishlistRepository.wishlistEntitiesFlow.first()
      if (currentEntities.isEmpty()) return@launch

      isClearingAllFlow.value = true
      val orderedDeals = uiState.value.items
      lastClearedBackup = currentEntities

      // Stagger visual removal across items smoothly before committing Room deletion
      val stepDelayMs = if (animateExpressive) 55L else 20L
      val staggeredIds = mutableSetOf<String>()
      for (deal in orderedDeals.take(12)) {
        staggeredIds += deal.id
        clearingIdsFlow.value = staggeredIds.toSet()
        delay(stepDelayMs)
      }
      if (orderedDeals.size > 12) {
        clearingIdsFlow.value = orderedDeals.map { it.id }.toSet()
        delay(if (animateExpressive) 140L else 40L)
      } else {
        delay(if (animateExpressive) 180L else 60L)
      }

      wishlistRepository.removeAllReturningBackup(currentEntities)
      clearingIdsFlow.value = emptySet()
      isClearingAllFlow.value = false
      _undoBannerEvents.tryEmit(currentEntities.size)
    }
  }

  fun undoRemoveAll() {
    val backup = lastClearedBackup
    if (backup.isEmpty()) return
    lastClearedBackup = emptyList()
    viewModelScope.launch { wishlistRepository.restoreAll(backup) }
  }

  fun refreshWishlistPrices() {
    if (isRefreshingFlow.value) return
    viewModelScope.launch {
      isRefreshingFlow.value = true
      val settings = settingsRepository.settingsFlow.first()
      val wishIds = wishlistRepository.wishlistedIdsFlow.first()
      val snapshot =
        dealsRepository.fetchAllDeals(
          region = settings.preferredRegion,
          useSampleMode = settings.samplePreviewMode,
          wishlistedIds = wishIds,
          existingOrderIndex = emptyMap(),
        )
      val byId = snapshot.deals.associateBy { it.id }
      liveUpdatesFlow.value = byId
      val entities = wishlistRepository.wishlistEntitiesFlow.first()
      wishlistRepository.syncWithLiveDeals(byId, entities)
      isRefreshingFlow.value = false
    }
  }

  class Factory(
    private val wishlistRepository: WishlistRepository,
    private val dealsRepository: DealsRepository,
    private val settingsRepository: UserSettingsRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return WishlistViewModel(wishlistRepository, dealsRepository, settingsRepository) as T
    }
  }
}
