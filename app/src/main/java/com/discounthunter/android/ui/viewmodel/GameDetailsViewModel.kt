package com.discounthunter.android.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.discounthunter.android.data.local.UserSettingsRepository
import com.discounthunter.android.data.repository.DealsRepository
import com.discounthunter.android.data.repository.WishlistRepository
import com.discounthunter.android.domain.model.GameDetails
import com.discounthunter.android.domain.model.StoreIdentifiers
import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.domain.model.UnifiedGameDeal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface GameDetailsUiState {
  data object Loading : GameDetailsUiState

  data class Ready(val details: GameDetails) : GameDetailsUiState

  data class NotFound(val message: String) : GameDetailsUiState
}

class GameDetailsViewModel(
  private val gameId: String,
  private val fallbackTitle: String,
  private val dealsRepository: DealsRepository,
  private val wishlistRepository: WishlistRepository,
  private val settingsRepository: UserSettingsRepository,
) : ViewModel() {

  private val loadedDetailsFlow = MutableStateFlow<GameDetails?>(null)
  private val isLoadingFlow = MutableStateFlow(true)
  private var activeDeal: UnifiedGameDeal? = null

  val uiState: StateFlow<GameDetailsUiState> =
    combine(loadedDetailsFlow, isLoadingFlow, wishlistRepository.wishlistedIdsFlow) {
      details,
      loading,
      wishIds ->
      when {
        details != null ->
          GameDetailsUiState.Ready(
            details.copy(
              isLoadingDetails = loading,
              isWishlisted = wishIds.containsKey(details.gameId),
            )
          )
        loading -> GameDetailsUiState.Loading
        else -> GameDetailsUiState.NotFound("Could not find details for \"$fallbackTitle\".")
      }
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = GameDetailsUiState.Loading,
    )

  init {
    loadDetails()
  }

  fun loadDetails() {
    viewModelScope.launch {
      isLoadingFlow.value = true
      val settings = settingsRepository.settingsFlow.first()
      val wishEntities = wishlistRepository.wishlistEntitiesFlow.first()
      val dealFromCache = dealsRepository.getCachedDeal(gameId)
      val dealFromWishlist =
        wishlistRepository.mapEntitiesToDeals(wishEntities, emptyMap()).firstOrNull { it.id == gameId }

      val seedDeal =
        dealFromCache
          ?: dealFromWishlist
          ?: UnifiedGameDeal(
            id = gameId,
            canonicalTitle = fallbackTitle.ifBlank { "Game" },
            coverImageUrl = null,
            coverSource = null,
            identifiers = StoreIdentifiers(),
            storeOffers = emptyMap(),
            bestAvailableOffer = null,
            isFreeOffer = false,
            lastUpdatedEpochMs = System.currentTimeMillis(),
            isSampleData = settings.samplePreviewMode,
          )
      activeDeal = seedDeal

      val wishlisted = wishEntities.any { it.gameId == gameId }

      // Emit immediate seed preview while remote metadata/prices resolve
      loadedDetailsFlow.value =
        GameDetails(
          gameId = seedDeal.id,
          title = seedDeal.canonicalTitle,
          editionNote = seedDeal.editionNote,
          coverUrl = seedDeal.coverImageUrl,
          coverSource = seedDeal.coverSource,
          identifiers = seedDeal.identifiers,
          storeOffers = seedDeal.storeOffers,
          bestOffer = seedDeal.bestAvailableOffer,
          hasCurrencyMismatch = seedDeal.hasCurrencyMismatch,
          lastUpdatedEpochMs = seedDeal.lastUpdatedEpochMs,
          isSampleData = seedDeal.isSampleData,
          isLoadingDetails = true,
          isWishlisted = wishlisted,
        )

      val resolved =
        dealsRepository.loadGameDetails(
          deal = seedDeal,
          region = settings.preferredRegion,
          isWishlisted = wishlisted,
        )
      loadedDetailsFlow.value = resolved
      isLoadingFlow.value = false
    }
  }

  fun toggleWishlist() {
    val current = loadedDetailsFlow.value ?: return
    val dealToToggle =
      activeDeal?.copy(
        canonicalTitle = current.title,
        coverImageUrl = current.coverUrl,
        coverSource = current.coverSource,
        identifiers = current.identifiers,
        storeOffers = current.storeOffers,
        bestAvailableOffer = current.bestOffer,
        isFreeOffer = current.bestOffer?.price?.isTemporaryFreePromotion == true,
        lastUpdatedEpochMs = current.lastUpdatedEpochMs,
        isSampleData = current.isSampleData,
      )
        ?: UnifiedGameDeal(
          id = current.gameId,
          canonicalTitle = current.title,
          editionNote = current.editionNote,
          coverImageUrl = current.coverUrl,
          coverSource = current.coverSource,
          identifiers = current.identifiers,
          storeOffers = current.storeOffers,
          bestAvailableOffer = current.bestOffer,
          isFreeOffer = current.bestOffer?.price?.isTemporaryFreePromotion == true,
          lastUpdatedEpochMs = current.lastUpdatedEpochMs,
          isSampleData = current.isSampleData,
        )
    viewModelScope.launch { wishlistRepository.toggleWishlist(dealToToggle) }
  }

  class Factory(
    private val gameId: String,
    private val fallbackTitle: String,
    private val dealsRepository: DealsRepository,
    private val wishlistRepository: WishlistRepository,
    private val settingsRepository: UserSettingsRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return GameDetailsViewModel(
        gameId,
        fallbackTitle,
        dealsRepository,
        wishlistRepository,
        settingsRepository,
      ) as T
    }
  }
}
