package com.discounthunter.android.ui.viewmodel

import android.content.Context
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.discounthunter.android.BuildConfig
import com.discounthunter.android.data.local.UserSettings
import com.discounthunter.android.data.local.UserSettingsRepository
import com.discounthunter.android.data.repository.CacheHealthSummary
import com.discounthunter.android.data.repository.DealsRepository
import com.discounthunter.android.data.repository.WishlistRepository
import com.discounthunter.android.domain.model.EndpointDiagnosticResult
import com.discounthunter.android.domain.model.EpicIngestionDiagnostics
import com.discounthunter.android.domain.model.StoreDiagnosticLogEntry
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreSyncStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class DiagnosticsUiState(
  val isRunningChecks: Boolean = false,
  val lastCheckEpochMs: Long? = null,
  val endpointResults: List<EndpointDiagnosticResult> = emptyList(),
  val lastDealsRefreshEpochMs: Long? = null,
  val storeStatuses: Map<StoreId, StoreSyncStatus> =
    StoreId.entries.associateWith { StoreSyncStatus.Idle },
  val recentEvents: List<StoreDiagnosticLogEntry> = emptyList(),
  val epicDiagnostics: EpicIngestionDiagnostics? = null,
  val cacheHealth: CacheHealthSummary = CacheHealthSummary(0, 0L, null),
  val wishlistCount: Int = 0,
  val settings: UserSettings = UserSettings(),
  val appVersionName: String = BuildConfig.VERSION_NAME,
  val appVersionCode: Long = BuildConfig.VERSION_CODE.toLong(),
  val packageName: String = BuildConfig.APPLICATION_ID,
  val androidRelease: String = Build.VERSION.RELEASE ?: "Unknown",
  val sdkInt: Int = Build.VERSION.SDK_INT,
  val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
) {
  fun buildSanitizedReport(): String {
    val zone = ZoneId.systemDefault()
    val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z", Locale.US)
    fun fmtTs(ts: Long?): String =
      if (ts == null) "Never"
      else Instant.ofEpochMilli(ts).atZone(zone).format(fmt)

    return buildString {
      appendLine("=== Discount Hunter Diagnostics Report ===")
      appendLine("Generated: ${fmtTs(System.currentTimeMillis())}")
      appendLine("Sanitization: Contains no credentials, API keys, tokens, or personal data.")
      appendLine()
      appendLine("--- App & Device ---")
      appendLine("App Version: $appVersionName (build $appVersionCode)")
      appendLine("Package ID: $packageName")
      appendLine("Build Type: ${BuildConfig.BUILD_TYPE}")
      appendLine("Device: $deviceModel (Android $androidRelease, API $sdkInt)")
      appendLine()
      appendLine("--- Configuration ---")
      appendLine("Region: ${settings.preferredRegion.countryCode} (${settings.preferredRegion.currencyCode})")
      appendLine("Theme: ${settings.themeMode.name} | Expressive Motion: ${settings.expressiveAnimations}")
      appendLine("Auto-Refresh: ${settings.autoRefreshOnLaunch} | Sample Mode: ${settings.samplePreviewMode}")
      appendLine()
      appendLine("--- Local Storage Health ---")
      appendLine("Wishlist Entries: $wishlistCount")
      appendLine("Cached Store Snapshots: ${cacheHealth.snapshotCount}")
      appendLine("Cache Payload Size: ${(cacheHealth.totalPayloadBytes / 1024.0).let { String.format(Locale.US, "%.1f KB", it) }}")
      appendLine("Last Snapshot Timestamp: ${fmtTs(cacheHealth.latestSnapshotEpochMs)}")
      appendLine("Last Deals Sync: ${fmtTs(lastDealsRefreshEpochMs)}")
      appendLine()
      appendLine("--- Store Endpoint Checks ---")
      if (endpointResults.isEmpty()) {
        appendLine("Not run yet in this session.")
      } else {
        endpointResults.forEach { r ->
          appendLine("- ${r.label} [${r.health.name}]: ${r.summary}")
        }
      }
      appendLine()
      appendLine("--- Epic Ingestion Breakdown ---")
      val epic = epicDiagnostics
      if (epic == null) {
        appendLine("No live Epic deal sync recorded in this session.")
      } else {
        appendLine("Fetched At: ${fmtTs(epic.fetchedAtEpochMs)} | Region: ${epic.regionCode} (${epic.currencyCode})")
        appendLine("Free Feed: ${epic.freeFeedStatus} | Raw=${epic.freeFeedRawElements}, Parsed=${epic.freeFeedParsedOffers}")
        appendLine(
          "Catalog GraphQL: ${epic.catalogStatus} | Pages=${epic.catalogPagesFetched}, ReportedTotal=${epic.catalogReportedTotal ?: "Unknown"}, Raw=${epic.catalogRawElements}, Parsed=${epic.catalogParsedDiscounts}"
        )
        appendLine(
          "Parsed Mix: ActiveFree=${epic.parsedActiveFree}, UpcomingFree=${epic.parsedUpcomingFree}, Mystery=${epic.parsedMysterySlots}, PaidDiscounts=${epic.parsedPaidDiscounts}"
        )
        appendLine(
          "Excluded: Demos/Trials=${epic.excludedDemosOrTrials}, PermanentlyFree=${epic.excludedPermanentlyFree}, NonDiscounted=${epic.excludedNonDiscounted}, MissingFields=${epic.excludedMissingFields}"
        )
        appendLine(
          "DeduplicatedWithinEpic=${epic.deduplicatedWithinEpic} | FinalGroupedEpicDeals=${epic.finalGroupedEpicDeals} | DisplayedOnToday=${epic.displayedOnTodayDeals ?: "N/A"}"
        )
        epic.notes.forEach { note -> appendLine("Note: $note") }
      }
      appendLine()
      appendLine("--- Recent Store Sync Events ---")
      if (recentEvents.isEmpty()) {
        appendLine("No recent events recorded.")
      } else {
        recentEvents.take(15).forEach { e ->
          val tag = if (e.success) "OK" else "ERR"
          appendLine("- [${fmtTs(e.timestampEpochMs)}] ${e.store.shortName} (${e.operation}) [$tag]: ${e.detail}")
        }
      }
    }
  }
}

class DiagnosticsViewModel(
  private val appContext: Context,
  private val dealsRepository: DealsRepository,
  private val wishlistRepository: WishlistRepository,
  private val settingsRepository: UserSettingsRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(loadStaticSnapshot())
  val uiState: StateFlow<DiagnosticsUiState> = _uiState.asStateFlow()

  init {
    refreshLocalSummary()
  }

  fun refreshLocalSummary() {
    viewModelScope.launch {
      val settings = settingsRepository.settingsFlow.first()
      val cache = dealsRepository.getCacheHealthSummary()
      val wishCount = wishlistRepository.getWishlistCount()
      _uiState.value =
        _uiState.value.copy(
          lastDealsRefreshEpochMs = dealsRepository.lastDealsRefreshEpochMs,
          storeStatuses = dealsRepository.lastStoreSyncStatuses,
          recentEvents = dealsRepository.getRecentDiagnosticEvents(),
          epicDiagnostics = dealsRepository.lastEpicIngestionDiagnostics,
          cacheHealth = cache,
          wishlistCount = wishCount,
          settings = settings,
        )
    }
  }

  fun runAllChecks() {
    if (_uiState.value.isRunningChecks) return
    viewModelScope.launch {
      _uiState.value = _uiState.value.copy(isRunningChecks = true)
      val settings = settingsRepository.settingsFlow.first()
      val results = dealsRepository.runLiveEndpointDiagnostics(settings.preferredRegion)
      val cache = dealsRepository.getCacheHealthSummary()
      val wishCount = wishlistRepository.getWishlistCount()

      _uiState.value =
        _uiState.value.copy(
          isRunningChecks = false,
          lastCheckEpochMs = System.currentTimeMillis(),
          endpointResults = results,
          lastDealsRefreshEpochMs = dealsRepository.lastDealsRefreshEpochMs,
          storeStatuses = dealsRepository.lastStoreSyncStatuses,
          recentEvents = dealsRepository.getRecentDiagnosticEvents(),
          epicDiagnostics = dealsRepository.lastEpicIngestionDiagnostics,
          cacheHealth = cache,
          wishlistCount = wishCount,
          settings = settings,
        )
    }
  }

  private fun loadStaticSnapshot(): DiagnosticsUiState {
    val pkgInfo =
      runCatching {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0)
      }.getOrNull()
    val versionName = pkgInfo?.versionName ?: BuildConfig.VERSION_NAME
    val versionCode = pkgInfo?.let { PackageInfoCompat.getLongVersionCode(it) }
      ?: BuildConfig.VERSION_CODE.toLong()
    return DiagnosticsUiState(
      appVersionName = versionName,
      appVersionCode = versionCode,
      packageName = appContext.packageName,
    )
  }

  class Factory(
    private val context: Context,
    private val dealsRepository: DealsRepository,
    private val wishlistRepository: WishlistRepository,
    private val settingsRepository: UserSettingsRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return DiagnosticsViewModel(
        appContext = context.applicationContext,
        dealsRepository = dealsRepository,
        wishlistRepository = wishlistRepository,
        settingsRepository = settingsRepository,
      ) as T
    }
  }
}
