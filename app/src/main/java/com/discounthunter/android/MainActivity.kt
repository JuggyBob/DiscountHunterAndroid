package com.discounthunter.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.discounthunter.android.data.local.UserSettings
import com.discounthunter.android.di.AppContainer
import com.discounthunter.android.domain.model.UnifiedGameDeal
import com.discounthunter.android.notifications.DealAlertScheduler
import com.discounthunter.android.notifications.DealNotificationHelper
import com.discounthunter.android.ui.navigation.AppRoute
import com.discounthunter.android.ui.screens.DealsScreen
import com.discounthunter.android.ui.screens.GameDetailsScreen
import com.discounthunter.android.ui.screens.OnboardingScreen
import com.discounthunter.android.ui.screens.SearchScreen
import com.discounthunter.android.ui.screens.SettingsAboutScreen
import com.discounthunter.android.ui.screens.SettingsAppearanceScreen
import com.discounthunter.android.ui.screens.SettingsDiagnosticsScreen
import com.discounthunter.android.ui.screens.SettingsHubScreen
import com.discounthunter.android.ui.screens.SettingsPreferencesScreen
import com.discounthunter.android.ui.screens.SettingsSupportScreen
import com.discounthunter.android.domain.logic.AppUpdateLogic
import com.discounthunter.android.ui.components.UpdateAvailableDialog
import com.discounthunter.android.ui.components.openExternalUrl
import com.discounthunter.android.ui.screens.WishlistScreen
import com.discounthunter.android.ui.theme.DiscountHunterTheme
import com.discounthunter.android.ui.theme.LocalMotionPolicy
import com.discounthunter.android.ui.viewmodel.DealsViewModel
import com.discounthunter.android.ui.viewmodel.DiagnosticsViewModel
import com.discounthunter.android.ui.viewmodel.GameDetailsViewModel
import com.discounthunter.android.ui.viewmodel.SearchViewModel
import com.discounthunter.android.ui.viewmodel.SettingsViewModel
import com.discounthunter.android.ui.viewmodel.WishlistViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  private val pendingNotificationTarget = MutableStateFlow<Pair<String, String>?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    extractNotificationTarget(intent)
    val container = (application as DiscountHunterApplication).container

    setContent {
      DiscountHunterApp(
        container = container,
        notificationTargetFlow = pendingNotificationTarget,
        onConsumeNotificationTarget = { pendingNotificationTarget.value = null },
      )
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    extractNotificationTarget(intent)
  }

  private fun extractNotificationTarget(intent: Intent?) {
    val gameId = intent?.getStringExtra(DealNotificationHelper.EXTRA_GAME_ID)?.takeIf { it.isNotBlank() }
    if (gameId != null) {
      val gameTitle =
        intent.getStringExtra(DealNotificationHelper.EXTRA_GAME_TITLE)?.takeIf { it.isNotBlank() }
          ?: "Game Deal"
      pendingNotificationTarget.value = gameId to gameTitle
    }
  }
}

private data class TopNavItem(
  val route: AppRoute,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

private val topDestinations =
  listOf(
    TopNavItem(
      route = AppRoute.Deals,
      labelRes = R.string.nav_deals,
      selectedIcon = Icons.Filled.LocalOffer,
      unselectedIcon = Icons.Outlined.LocalOffer,
      testTag = "nav_deals",
    ),
    TopNavItem(
      route = AppRoute.Wishlist,
      labelRes = R.string.nav_wishlist,
      selectedIcon = Icons.Filled.Bookmark,
      unselectedIcon = Icons.Outlined.BookmarkBorder,
      testTag = "nav_wishlist",
    ),
    TopNavItem(
      route = AppRoute.Search,
      labelRes = R.string.nav_search,
      selectedIcon = Icons.Filled.Search,
      unselectedIcon = Icons.Outlined.Search,
      testTag = "nav_search",
    ),
    TopNavItem(
      route = AppRoute.Settings,
      labelRes = R.string.nav_settings,
      selectedIcon = Icons.Filled.Settings,
      unselectedIcon = Icons.Outlined.Settings,
      testTag = "nav_settings",
    ),
  )

@Composable
fun DiscountHunterApp(
  container: AppContainer,
  notificationTargetFlow: StateFlow<Pair<String, String>?> = MutableStateFlow(null),
  onConsumeNotificationTarget: () -> Unit = {},
) {
  val context = LocalContext.current
  val settingsViewModel: SettingsViewModel =
    viewModel(
      factory =
        SettingsViewModel.Factory(
          context = context,
          settingsRepository = container.userSettingsRepository,
          dealsRepository = container.dealsRepository,
          gitHubUpdateService = container.gitHubUpdateService,
        )
    )
  val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
  val isOnboardingRequired by settingsViewModel.isOnboardingRequired.collectAsStateWithLifecycle()

  LaunchedEffect(settings.dealNotificationsEnabled) {
    DealAlertScheduler.syncSchedule(context, settings.dealNotificationsEnabled)
  }

  DiscountHunterTheme(settings = settings) {
    val motion = LocalMotionPolicy.current
    AnimatedContent(
      targetState = isOnboardingRequired,
      transitionSpec = {
        if (motion.useExpressiveMotion) {
          (fadeIn(tween(260)) + slideInHorizontally(initialOffsetX = { it / 6 })).togetherWith(
            fadeOut(tween(180)) + slideOutHorizontally(targetOffsetX = { -it / 6 })
          )
        } else {
          fadeIn(tween(100)).togetherWith(fadeOut(tween(90)))
        }
      },
      label = "root_onboarding_gate",
    ) { onboardingNeeded ->
      when (onboardingNeeded) {
        null -> {
          Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        }
        true -> {
          OnboardingScreen(
            settings = settings,
            onSelectTheme = settingsViewModel::setThemeMode,
            onSelectAccentPreset = settingsViewModel::setAccentPreset,
            onConfirmCustomAccent = settingsViewModel::setCustomAccent,
            onCompleteOnboarding = settingsViewModel::completeOnboarding,
          )
        }
        false -> {
          DiscountHunterMainContent(
            container = container,
            settings = settings,
            settingsViewModel = settingsViewModel,
            notificationTargetFlow = notificationTargetFlow,
            onConsumeNotificationTarget = onConsumeNotificationTarget,
          )
        }
      }
    }
  }
}

@Composable
private fun DiscountHunterMainContent(
  container: AppContainer,
  settings: UserSettings,
  settingsViewModel: SettingsViewModel,
  notificationTargetFlow: StateFlow<Pair<String, String>?>,
  onConsumeNotificationTarget: () -> Unit,
) {
  val context = LocalContext.current
  val dealsViewModel: DealsViewModel =
    viewModel(
      factory =
        DealsViewModel.Factory(
          dealsRepository = container.dealsRepository,
          wishlistRepository = container.wishlistRepository,
          settingsRepository = container.userSettingsRepository,
        )
    )
    val wishlistViewModel: WishlistViewModel =
      viewModel(
        factory =
          WishlistViewModel.Factory(
            wishlistRepository = container.wishlistRepository,
            dealsRepository = container.dealsRepository,
            settingsRepository = container.userSettingsRepository,
          )
      )
    val searchViewModel: SearchViewModel =
      viewModel(
        factory =
          SearchViewModel.Factory(
            dealsRepository = container.dealsRepository,
            wishlistRepository = container.wishlistRepository,
            settingsRepository = container.userSettingsRepository,
          )
      )

    val coroutineScope = rememberCoroutineScope()
    val diagnosticsViewModel: DiagnosticsViewModel =
      viewModel(
        factory =
          DiagnosticsViewModel.Factory(
            context = context,
            dealsRepository = container.dealsRepository,
            wishlistRepository = container.wishlistRepository,
            settingsRepository = container.userSettingsRepository,
          )
      )

    val dealsState by dealsViewModel.uiState.collectAsStateWithLifecycle()
    val wishlistState by wishlistViewModel.uiState.collectAsStateWithLifecycle()
    val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val diagnosticsState by diagnosticsViewModel.uiState.collectAsStateWithLifecycle()
    val updateState by settingsViewModel.updateUiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
      settingsViewModel.runStartupUpdateCheckIfEnabled()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val motion = LocalMotionPolicy.current

    val showTopLevelNav =
      currentDestination == null ||
        currentDestination.hasRoute<AppRoute.Deals>() ||
        currentDestination.hasRoute<AppRoute.Wishlist>() ||
        currentDestination.hasRoute<AppRoute.Search>() ||
        currentDestination.hasRoute<AppRoute.Settings>()

    LaunchedEffect(Unit) {
      wishlistViewModel.undoBannerEvents.collect { removedCount ->
        val result =
          snackbarHostState.showSnackbar(
            message = "Removed $removedCount ${if (removedCount == 1) "game" else "games"} from wishlist",
            actionLabel = "Undo",
            duration = SnackbarDuration.Short,
          )
        if (result == SnackbarResult.ActionPerformed) {
          wishlistViewModel.undoRemoveAll()
        }
      }
    }

    LaunchedEffect(Unit) {
      settingsViewModel.messages.collect { msg ->
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
      }
    }

    val navigateToTopLevel: (AppRoute) -> Unit = { target ->
      navController.navigate(target) {
        popUpTo(navController.graph.findStartDestination().id) {
          saveState = true
        }
        launchSingleTop = true
        restoreState = true
      }
    }

    val notificationTarget by notificationTargetFlow.collectAsStateWithLifecycle()
    LaunchedEffect(notificationTarget) {
      val target = notificationTarget ?: return@LaunchedEffect
      navController.navigate(
        AppRoute.GameDetails(gameId = target.first, fallbackTitle = target.second)
      )
      onConsumeNotificationTarget()
    }

    val openDetails: (UnifiedGameDeal) -> Unit = { deal ->
      navController.navigate(
        AppRoute.GameDetails(gameId = deal.id, fallbackTitle = deal.canonicalTitle)
      )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useNavRail = maxWidth >= 720.dp

      Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
          if (showTopLevelNav && !useNavRail) {
            NavigationBar {
              topDestinations.forEach { item ->
                val selected =
                  when (item.route) {
                    AppRoute.Deals -> currentDestination?.hasRoute<AppRoute.Deals>() == true
                    AppRoute.Wishlist -> currentDestination?.hasRoute<AppRoute.Wishlist>() == true
                    AppRoute.Search -> currentDestination?.hasRoute<AppRoute.Search>() == true
                    AppRoute.Settings -> currentDestination?.hasRoute<AppRoute.Settings>() == true
                    else -> false
                  }
                NavigationBarItem(
                  selected = selected,
                  onClick = { navigateToTopLevel(item.route) },
                  icon = {
                    NavDestinationIcon(
                      item = item,
                      selected = selected,
                      wishlistCount = wishlistState.items.size,
                    )
                  },
                  label = { Text(stringResource(item.labelRes)) },
                  modifier = Modifier.testTag(item.testTag),
                )
              }
            }
          }
        },
      ) { innerPadding ->
        Row(
          modifier =
            Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)
        ) {
          if (showTopLevelNav && useNavRail) {
            NavigationRail {
              topDestinations.forEach { item ->
                val selected =
                  when (item.route) {
                    AppRoute.Deals -> currentDestination?.hasRoute<AppRoute.Deals>() == true
                    AppRoute.Wishlist -> currentDestination?.hasRoute<AppRoute.Wishlist>() == true
                    AppRoute.Search -> currentDestination?.hasRoute<AppRoute.Search>() == true
                    AppRoute.Settings -> currentDestination?.hasRoute<AppRoute.Settings>() == true
                    else -> false
                  }
                NavigationRailItem(
                  selected = selected,
                  onClick = { navigateToTopLevel(item.route) },
                  icon = {
                    NavDestinationIcon(
                      item = item,
                      selected = selected,
                      wishlistCount = wishlistState.items.size,
                    )
                  },
                  label = { Text(stringResource(item.labelRes)) },
                  modifier = Modifier.testTag(item.testTag),
                )
              }
            }
          }

          NavHost(
            navController = navController,
            startDestination = AppRoute.Deals,
            modifier = Modifier.weight(1f).fillMaxSize(),
            enterTransition = {
              if (motion.useExpressiveMotion) {
                fadeIn(tween(240)) + scaleIn(initialScale = 0.96f, animationSpec = tween(240))
              } else {
                fadeIn(tween(100))
              }
            },
            exitTransition = {
              if (motion.useExpressiveMotion) {
                fadeOut(tween(180))
              } else {
                fadeOut(tween(90))
              }
            },
            popEnterTransition = {
              if (motion.useExpressiveMotion) {
                fadeIn(tween(220)) + scaleIn(initialScale = 0.97f, animationSpec = tween(220))
              } else {
                fadeIn(tween(100))
              }
            },
            popExitTransition = {
              if (motion.useExpressiveMotion) {
                fadeOut(tween(180)) + slideOutHorizontally(targetOffsetX = { it / 8 })
              } else {
                fadeOut(tween(90))
              }
            },
          ) {
            composable<AppRoute.Deals> {
              DealsScreen(
                uiState = dealsState,
                onSelectDate = dealsViewModel::selectDate,
                onToggleStore = dealsViewModel::toggleStoreFilter,
                onSelectAllStores = dealsViewModel::selectAllStores,
                onToggleFreeOnly = dealsViewModel::toggleFreeOnly,
                onSelectSort = dealsViewModel::selectSortOption,
                onSearchQueryChanged = dealsViewModel::onSearchQueryChanged,
                onRefresh = { dealsViewModel.refreshDeals() },
                onToggleWishlist = dealsViewModel::toggleWishlist,
                onOpenDetails = openDetails,
                onEnableSampleMode = dealsViewModel::enableSamplePreviewMode,
              )
            }

            composable<AppRoute.Wishlist> {
              WishlistScreen(
                uiState = wishlistState,
                onRemoveSingle = wishlistViewModel::removeSingle,
                onRemoveAll = wishlistViewModel::removeAllCoordinated,
                onRefreshPrices = wishlistViewModel::refreshWishlistPrices,
                onOpenDetails = openDetails,
              )
            }

            composable<AppRoute.Search> {
              SearchScreen(
                uiState = searchState,
                onQueryChanged = searchViewModel::onQueryChanged,
                onSubmitSearch = searchViewModel::submitSearch,
                onRetrySearch = searchViewModel::retrySearch,
                onToggleStore = searchViewModel::toggleStoreFilter,
                onSelectAllStores = searchViewModel::selectAllStores,
                onToggleFreeOnly = searchViewModel::toggleFreeOnly,
                onSelectSort = searchViewModel::selectSortOption,
                onToggleWishlist = searchViewModel::toggleWishlist,
                onOpenDetails = openDetails,
              )
            }

            composable<AppRoute.Settings> {
              SettingsHubScreen(
                settings = settings,
                onOpenAppearance = { navController.navigate(AppRoute.SettingsAppearance) },
                onOpenPreferences = { navController.navigate(AppRoute.SettingsPreferences) },
                onOpenSupport = { navController.navigate(AppRoute.SettingsSupport) },
                onOpenAbout = { navController.navigate(AppRoute.SettingsAbout) },
                onOpenDiagnostics = {
                  diagnosticsViewModel.refreshLocalSummary()
                  navController.navigate(AppRoute.SettingsDiagnostics)
                },
              )
            }

            composable<AppRoute.SettingsAppearance>(
              enterTransition = {
                if (motion.useExpressiveMotion) {
                  slideInHorizontally(initialOffsetX = { it / 3 }) + fadeIn(tween(220))
                } else {
                  fadeIn(tween(100))
                }
              },
              popExitTransition = {
                if (motion.useExpressiveMotion) {
                  slideOutHorizontally(targetOffsetX = { it / 3 }) + fadeOut(tween(180))
                } else {
                  fadeOut(tween(100))
                }
              },
            ) {
              SettingsAppearanceScreen(
                settings = settings,
                onBack = { navController.popBackStack() },
                onSelectTheme = settingsViewModel::setThemeMode,
                onSelectAccentPreset = settingsViewModel::setAccentPreset,
                onConfirmCustomAccent = settingsViewModel::setCustomAccent,
                onSelectFont = settingsViewModel::setFontOption,
                onToggleExpressiveAnimations = settingsViewModel::setExpressiveAnimations,
              )
            }

            composable<AppRoute.SettingsPreferences>(
              enterTransition = {
                if (motion.useExpressiveMotion) {
                  slideInHorizontally(initialOffsetX = { it / 3 }) + fadeIn(tween(220))
                } else {
                  fadeIn(tween(100))
                }
              },
              popExitTransition = {
                if (motion.useExpressiveMotion) {
                  slideOutHorizontally(targetOffsetX = { it / 3 }) + fadeOut(tween(180))
                } else {
                  fadeOut(tween(100))
                }
              },
            ) {
              SettingsPreferencesScreen(
                settings = settings,
                onBack = { navController.popBackStack() },
                onSelectRegion = settingsViewModel::setPreferredRegion,
                onToggleMysteryPlaceholders = settingsViewModel::setShowMysteryPlaceholders,
                onToggleAutoRefresh = settingsViewModel::setAutoRefreshOnLaunch,
                onToggleSampleMode = settingsViewModel::setSamplePreviewMode,
                onToggleDealNotifications = settingsViewModel::setDealNotificationsEnabled,
                onClearCaches = settingsViewModel::clearCachedStoreData,
              )
            }

            composable<AppRoute.SettingsSupport>(
              enterTransition = {
                if (motion.useExpressiveMotion) {
                  slideInHorizontally(initialOffsetX = { it / 3 }) + fadeIn(tween(220))
                } else {
                  fadeIn(tween(100))
                }
              },
              popExitTransition = {
                if (motion.useExpressiveMotion) {
                  slideOutHorizontally(targetOffsetX = { it / 3 }) + fadeOut(tween(180))
                } else {
                  fadeOut(tween(100))
                }
              },
            ) {
              SettingsSupportScreen(onBack = { navController.popBackStack() })
            }

            composable<AppRoute.SettingsAbout>(
              enterTransition = {
                if (motion.useExpressiveMotion) {
                  slideInHorizontally(initialOffsetX = { it / 3 }) + fadeIn(tween(220))
                } else {
                  fadeIn(tween(100))
                }
              },
              popExitTransition = {
                if (motion.useExpressiveMotion) {
                  slideOutHorizontally(targetOffsetX = { it / 3 }) + fadeOut(tween(180))
                } else {
                  fadeOut(tween(100))
                }
              },
            ) {
              SettingsAboutScreen(
                settings = settings,
                updateState = updateState,
                onToggleCheckForUpdatesOnStart = settingsViewModel::setCheckForUpdatesOnStart,
                onCheckForUpdates = settingsViewModel::checkForUpdatesManual,
                onOpenUpdateDialog = settingsViewModel::openUpdateDialog,
                onClearIgnoredUpdateVersion = settingsViewModel::clearIgnoredUpdateVersion,
                onBack = { navController.popBackStack() },
              )
            }

            composable<AppRoute.SettingsDiagnostics>(
              enterTransition = {
                if (motion.useExpressiveMotion) {
                  slideInHorizontally(initialOffsetX = { it / 3 }) + fadeIn(tween(220))
                } else {
                  fadeIn(tween(100))
                }
              },
              popExitTransition = {
                if (motion.useExpressiveMotion) {
                  slideOutHorizontally(targetOffsetX = { it / 3 }) + fadeOut(tween(180))
                } else {
                  fadeOut(tween(100))
                }
              },
            ) {
              LaunchedEffect(Unit) {
                diagnosticsViewModel.refreshLocalSummary()
              }
              SettingsDiagnosticsScreen(
                uiState = diagnosticsState,
                onRunChecks = diagnosticsViewModel::runAllChecks,
                onCopyReport = { report ->
                  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                  cm?.setPrimaryClip(ClipData.newPlainText("Discount Hunter Diagnostics", report))
                  coroutineScope.launch {
                    snackbarHostState.showSnackbar(
                      message = "Sanitized diagnostics report copied",
                      duration = SnackbarDuration.Short,
                    )
                  }
                },
                onBack = { navController.popBackStack() },
              )
            }

            composable<AppRoute.GameDetails>(
              enterTransition = {
                if (motion.useExpressiveMotion) {
                  fadeIn(tween(260)) + scaleIn(initialScale = 0.92f, animationSpec = tween(260))
                } else {
                  fadeIn(tween(110))
                }
              },
              popExitTransition = {
                if (motion.useExpressiveMotion) {
                  fadeOut(tween(200)) + slideOutHorizontally(targetOffsetX = { it / 6 })
                } else {
                  fadeOut(tween(100))
                }
              },
            ) { entry ->
              val route: AppRoute.GameDetails = entry.toRoute()
              val detailsVm: GameDetailsViewModel =
                viewModel(
                  key = "details_${route.gameId}",
                  factory =
                    GameDetailsViewModel.Factory(
                      gameId = route.gameId,
                      fallbackTitle = route.fallbackTitle,
                      dealsRepository = container.dealsRepository,
                      wishlistRepository = container.wishlistRepository,
                      settingsRepository = container.userSettingsRepository,
                    ),
                )
              val detailsState by detailsVm.uiState.collectAsStateWithLifecycle()
              GameDetailsScreen(
                uiState = detailsState,
                onBack = { navController.popBackStack() },
                onToggleWishlist = detailsVm::toggleWishlist,
                onRetry = detailsVm::loadDetails,
              )
            }
          }
        }
      }

      val activeUpdateRelease = updateState.activeDialogRelease
      if (activeUpdateRelease != null) {
        UpdateAvailableDialog(
          release = activeUpdateRelease,
          currentVersion = settingsViewModel.installedVersionName,
          initialNeverShowAgain =
            AppUpdateLogic.isVersionIgnored(activeUpdateRelease, settings.ignoredUpdateVersion),
          onInstallAndUpdate = { neverShowAgain ->
            settingsViewModel.handleUpdateDialogAction(activeUpdateRelease, neverShowAgain)
            openExternalUrl(context, activeUpdateRelease.installTargetUrl)
          },
          onCancel = { neverShowAgain ->
            settingsViewModel.handleUpdateDialogAction(activeUpdateRelease, neverShowAgain)
          },
        )
      }
    }
  }

@Composable
private fun NavDestinationIcon(
  item: TopNavItem,
  selected: Boolean,
  wishlistCount: Int,
) {
  val icon = if (selected) item.selectedIcon else item.unselectedIcon
  if (item.route == AppRoute.Wishlist && wishlistCount > 0) {
    BadgedBox(
      badge = {
        Badge {
          Text(if (wishlistCount > 99) "99+" else wishlistCount.toString())
        }
      }
    ) {
      Icon(icon, contentDescription = null)
    }
  } else {
    Icon(icon, contentDescription = null)
  }
}
