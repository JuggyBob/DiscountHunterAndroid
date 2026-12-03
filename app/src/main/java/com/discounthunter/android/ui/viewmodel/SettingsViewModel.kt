package com.discounthunter.android.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.discounthunter.android.BuildConfig
import com.discounthunter.android.data.local.AccentPreset
import com.discounthunter.android.data.local.AppFontOption
import com.discounthunter.android.data.local.AppThemeMode
import com.discounthunter.android.data.local.UserSettings
import com.discounthunter.android.data.local.UserSettingsRepository
import com.discounthunter.android.data.remote.update.GitHubUpdateService
import com.discounthunter.android.data.repository.DealsRepository
import com.discounthunter.android.domain.logic.AppUpdateCheckResult
import com.discounthunter.android.domain.logic.AppUpdateLogic
import com.discounthunter.android.domain.logic.AppUpdateRelease
import com.discounthunter.android.domain.model.StoreRegion
import com.discounthunter.android.notifications.DealAlertScheduler
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppUpdateUiState(
  val isChecking: Boolean = false,
  val lastCheckedEpochMs: Long? = null,
  val result: AppUpdateCheckResult? = null,
  val activeDialogRelease: AppUpdateRelease? = null,
)

class SettingsViewModel(
  context: Context,
  private val settingsRepository: UserSettingsRepository,
  private val dealsRepository: DealsRepository,
  private val gitHubUpdateService: GitHubUpdateService,
) : ViewModel() {

  private val appContext = context.applicationContext

  val installedVersionName: String =
    runCatching {
      appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME

  private val persistedSettingsFlow: StateFlow<UserSettings?> =
    settingsRepository.settingsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = null,
    )

  val settings: StateFlow<UserSettings> =
    settingsRepository.settingsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = UserSettings(),
    )

  /**
   * Starts as null while DataStore reads the initial snapshot to prevent flashing onboarding
   * for returning users, then resolves to true only on first start.
   */
  val isOnboardingRequired: StateFlow<Boolean?> =
    persistedSettingsFlow
      .map { loaded -> loaded?.let { !it.hasCompletedOnboarding } }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null,
      )

  private val _updateUiState = MutableStateFlow(AppUpdateUiState())
  val updateUiState: StateFlow<AppUpdateUiState> = _updateUiState.asStateFlow()

  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
  val messages: SharedFlow<String> = _messages.asSharedFlow()

  private var hasAttemptedStartupUpdateCheck = false

  fun setThemeMode(mode: AppThemeMode) {
    viewModelScope.launch { settingsRepository.setThemeMode(mode) }
  }

  fun setAccentPreset(preset: AccentPreset) {
    viewModelScope.launch { settingsRepository.setAccentPreset(preset) }
  }

  fun setCustomAccent(argb: Long) {
    viewModelScope.launch { settingsRepository.setCustomAccent(argb) }
  }

  fun setFontOption(font: AppFontOption) {
    viewModelScope.launch { settingsRepository.setFontOption(font) }
  }

  fun setExpressiveAnimations(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setExpressiveAnimations(enabled) }
  }

  fun setPreferredRegion(region: StoreRegion) {
    viewModelScope.launch { settingsRepository.setPreferredRegion(region) }
  }

  fun setShowMysteryPlaceholders(show: Boolean) {
    viewModelScope.launch { settingsRepository.setShowMysteryPlaceholders(show) }
  }

  fun setAutoRefreshOnLaunch(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setAutoRefreshOnLaunch(enabled) }
  }

  fun setSamplePreviewMode(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setSamplePreviewMode(enabled) }
  }

  fun setDealNotificationsEnabled(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepository.setDealNotificationsEnabled(enabled)
      DealAlertScheduler.syncSchedule(appContext, enabled)
    }
  }

  fun setCheckForUpdatesOnStart(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setCheckForUpdatesOnStart(enabled) }
  }

  fun clearIgnoredUpdateVersion() {
    viewModelScope.launch {
      settingsRepository.setIgnoredUpdateVersion(null)
      _messages.tryEmit("Re-enabled automatic update prompts.")
    }
  }

  fun runStartupUpdateCheckIfEnabled() {
    if (hasAttemptedStartupUpdateCheck) return
    hasAttemptedStartupUpdateCheck = true
    viewModelScope.launch {
      val currentSettings = persistedSettingsFlow.first { it != null } ?: return@launch
      if (!currentSettings.hasCompletedOnboarding || !currentSettings.checkForUpdatesOnStart) {
        return@launch
      }
      performUpdateCheck(
        isManual = false,
        ignoredVersion = currentSettings.ignoredUpdateVersion,
      )
    }
  }

  fun checkForUpdatesManual() {
    viewModelScope.launch {
      val currentSettings = persistedSettingsFlow.first { it != null } ?: settings.value
      performUpdateCheck(
        isManual = true,
        ignoredVersion = currentSettings.ignoredUpdateVersion,
      )
    }
  }

  fun openUpdateDialog(release: AppUpdateRelease) {
    _updateUiState.update { it.copy(activeDialogRelease = release) }
  }

  fun handleUpdateDialogAction(
    release: AppUpdateRelease,
    neverShowAgain: Boolean,
  ) {
    _updateUiState.update { it.copy(activeDialogRelease = null) }
    viewModelScope.launch {
      val currentIgnored = persistedSettingsFlow.first { it != null }?.ignoredUpdateVersion
      if (neverShowAgain) {
        settingsRepository.setIgnoredUpdateVersion(release.normalizedVersion)
      } else if (AppUpdateLogic.isVersionIgnored(release, currentIgnored)) {
        settingsRepository.setIgnoredUpdateVersion(null)
      }
    }
  }

  private suspend fun performUpdateCheck(
    isManual: Boolean,
    ignoredVersion: String?,
  ) {
    if (_updateUiState.value.isChecking) return
    _updateUiState.update { it.copy(isChecking = true) }

    val outcome = gitHubUpdateService.checkLatestRelease(installedVersionName)
    val shouldShowDialog =
      outcome is AppUpdateCheckResult.UpdateAvailable &&
        (isManual || !AppUpdateLogic.isVersionIgnored(outcome.release, ignoredVersion))

    _updateUiState.update { prev ->
      prev.copy(
        isChecking = false,
        lastCheckedEpochMs = System.currentTimeMillis(),
        result = outcome,
        activeDialogRelease =
          if (shouldShowDialog) {
            (outcome as AppUpdateCheckResult.UpdateAvailable).release
          } else {
            prev.activeDialogRelease
          },
      )
    }
  }

  fun completeOnboarding() {
    viewModelScope.launch {
      settingsRepository.setHasCompletedOnboarding(true)
    }
  }

  fun clearCachedStoreData() {
    viewModelScope.launch {
      dealsRepository.clearCaches()
      _messages.tryEmit("Cleared cached store snapshots.")
    }
  }

  class Factory(
    private val context: Context,
    private val settingsRepository: UserSettingsRepository,
    private val dealsRepository: DealsRepository,
    private val gitHubUpdateService: GitHubUpdateService,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return SettingsViewModel(
        context = context,
        settingsRepository = settingsRepository,
        dealsRepository = dealsRepository,
        gitHubUpdateService = gitHubUpdateService,
      ) as T
    }
  }
}
