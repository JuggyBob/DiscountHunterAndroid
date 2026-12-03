package com.discounthunter.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.discounthunter.android.data.local.AccentPreset
import com.discounthunter.android.data.local.AppThemeMode
import com.discounthunter.android.data.local.UserSettings
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.ui.components.ColorWheelPickerDialog
import com.discounthunter.android.ui.theme.LocalIsAmoled
import com.discounthunter.android.ui.theme.LocalMotionPolicy
import com.discounthunter.android.ui.theme.LocalStorePalette
import com.discounthunter.android.ui.theme.appCardBorder
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

private const val ONBOARDING_PAGE_COUNT = 4

private data class OnboardingFeatureItem(
  val icon: ImageVector,
  val iconTint: Color,
  val title: String,
  val description: String,
)

@Composable
fun OnboardingScreen(
  settings: UserSettings,
  onSelectTheme: (AppThemeMode) -> Unit,
  onSelectAccentPreset: (AccentPreset) -> Unit,
  onConfirmCustomAccent: (Long) -> Unit,
  onCompleteOnboarding: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val pagerState = rememberPagerState(pageCount = { ONBOARDING_PAGE_COUNT })
  val coroutineScope = rememberCoroutineScope()
  val motion = LocalMotionPolicy.current
  val isAmoled = LocalIsAmoled.current
  val storePalette = LocalStorePalette.current
  var showColorWheel by remember { mutableStateOf(false) }

  BackHandler(enabled = pagerState.currentPage > 0) {
    val target = (pagerState.currentPage - 1).coerceAtLeast(0)
    coroutineScope.launch {
      if (motion.useExpressiveMotion) pagerState.animateScrollToPage(target)
      else pagerState.scrollToPage(target)
    }
  }

  val targetAmbientColor =
    when (pagerState.currentPage) {
      0 -> MaterialTheme.colorScheme.primary
      1 -> storePalette.epic.border
      2 -> storePalette.gog.border
      else -> MaterialTheme.colorScheme.primary
    }
  val ambientColor by
    animateColorAsState(
      targetValue = targetAmbientColor,
      animationSpec = tween(durationMillis = if (motion.useExpressiveMotion) 420 else 120),
      label = "onboarding_ambient_color",
    )

  Scaffold(
    modifier = modifier.fillMaxSize().testTag("onboarding_screen"),
    contentWindowInsets = WindowInsets.safeDrawing,
    containerColor = MaterialTheme.colorScheme.background,
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.verticalGradient(
              colors =
                if (isAmoled) {
                  listOf(
                    ambientColor.copy(alpha = 0.08f),
                    Color.Black,
                    Color.Black,
                  )
                } else {
                  listOf(
                    ambientColor.copy(alpha = 0.10f),
                    MaterialTheme.colorScheme.background,
                    MaterialTheme.colorScheme.background,
                  )
                }
            )
          )
          .padding(innerPadding)
    ) {
      Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        // Top Header with brand badge & Skip button
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .widthIn(max = 640.dp)
              .padding(horizontal = 20.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            shape = CircleShape,
            color =
              if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
              else MaterialTheme.colorScheme.surfaceContainer,
            border = appCardBorder(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.LocalOffer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Discount Hunter",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }

          AnimatedVisibility(
            visible = pagerState.currentPage < ONBOARDING_PAGE_COUNT - 1,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
          ) {
            TextButton(
              onClick = onCompleteOnboarding,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("onboarding_skip_button"),
            ) {
              Text("Skip", maxLines = 1, softWrap = false)
            }
          }
        }

        // Sliding horizontal pages
        HorizontalPager(
          state = pagerState,
          modifier = Modifier.weight(1f).fillMaxWidth().testTag("onboarding_pager"),
        ) { page ->
          val pageOffset =
            ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
          val absOffset = pageOffset.absoluteValue

          when (page) {
            0 ->
              OnboardingFeaturePage(
                pageOffset = pageOffset,
                absOffset = absOffset,
                useExpressiveMotion = motion.useExpressiveMotion,
                hero = {
                  StoreDealsHeroGraphic(
                    pageOffset = pageOffset,
                    useExpressiveMotion = motion.useExpressiveMotion,
                  )
                },
                eyebrow = "TRUSTWORTHY DEAL TRACKER",
                title = "All Your PC Game Deals",
                subtitle =
                  "Compare real discounts and temporary freebies across Steam, Epic Games Store, and GOG in one place.",
                features =
                  listOf(
                    OnboardingFeatureItem(
                      icon = Icons.Filled.Storefront,
                      iconTint = storePalette.steam.border,
                      title = "Three Storefronts, Clear Sources",
                      description =
                        "Every price is tagged with its exact store, currency, and official store link.",
                    ),
                    OnboardingFeatureItem(
                      icon = Icons.Filled.Tune,
                      iconTint = storePalette.epic.border,
                      title = "Real Discounts & Giveaways Only",
                      description =
                        "Excludes permanent free-to-play titles and demos, with store, Free Only, and sort filters.",
                    ),
                    OnboardingFeatureItem(
                      icon = Icons.Filled.VerifiedUser,
                      iconTint = storePalette.gog.border,
                      title = "Honest Store Status",
                      description =
                        "No fake live prices—missing or rate-limited store feeds are always reported clearly.",
                    ),
                  ),
              )

            1 ->
              OnboardingFeaturePage(
                pageOffset = pageOffset,
                absOffset = absOffset,
                useExpressiveMotion = motion.useExpressiveMotion,
                hero = {
                  CalendarAndMediaHeroGraphic(
                    pageOffset = pageOffset,
                    useExpressiveMotion = motion.useExpressiveMotion,
                  )
                },
                eyebrow = "CALENDAR & RICH DETAILS",
                title = "Schedules, Trailers & Specs",
                subtitle =
                  "Check upcoming free giveaways, watch trailers inside the app, and inspect PC requirements before buying.",
                features =
                  listOf(
                    OnboardingFeatureItem(
                      icon = Icons.Filled.CalendarMonth,
                      iconTint = storePalette.epic.border,
                      title = "Interactive Giveaway Calendar",
                      description =
                        "Browse today's active promotions and upcoming Epic free game dates at a glance.",
                    ),
                    OnboardingFeatureItem(
                      icon = Icons.Filled.PlayCircle,
                      iconTint = MaterialTheme.colorScheme.primary,
                      title = "In-App Trailer Carousel",
                      description =
                        "Swipe between trailers and screenshots with playback controls right inside the game page.",
                    ),
                    OnboardingFeatureItem(
                      icon = Icons.Filled.Memory,
                      iconTint = storePalette.gog.border,
                      title = "Readable Overviews & PC Specs",
                      description =
                        "Clean game descriptions plus structured Minimum and Recommended hardware specs.",
                    ),
                  ),
              )

            2 ->
              OnboardingFeaturePage(
                pageOffset = pageOffset,
                absOffset = absOffset,
                useExpressiveMotion = motion.useExpressiveMotion,
                hero = {
                  SearchAndWishlistHeroGraphic(
                    pageOffset = pageOffset,
                    useExpressiveMotion = motion.useExpressiveMotion,
                  )
                },
                eyebrow = "SEARCH, WISHLIST & ALERTS",
                title = "Find & Pin Favorites",
                subtitle =
                  "Search across all three stores concurrently and keep your saved games pinned right at the top.",
                features =
                  listOf(
                    OnboardingFeatureItem(
                      icon = Icons.Filled.Search,
                      iconTint = storePalette.steam.border,
                      title = "Concurrent 3-Store Search",
                      description =
                        "Ranks exact and close matches first across Steam, Epic, and GOG with filter & sort chips.",
                    ),
                    OnboardingFeatureItem(
                      icon = Icons.Filled.Bookmark,
                      iconTint = storePalette.epic.border,
                      title = "Pinned Persistent Wishlist",
                      description =
                        "Star games to pin them above everything else in Deals and Search, saved across restarts.",
                    ),
                    OnboardingFeatureItem(
                      icon = Icons.Filled.NotificationsActive,
                      iconTint = storePalette.gog.border,
                      title = "Optional Giveaway Alerts",
                      description =
                        "Turn on opt-in alerts in Settings to get notified about wishlisted sales and freebies.",
                    ),
                  ),
              )

            else ->
              OnboardingAppearancePage(
                settings = settings,
                pageOffset = pageOffset,
                absOffset = absOffset,
                useExpressiveMotion = motion.useExpressiveMotion,
                onSelectTheme = onSelectTheme,
                onSelectAccentPreset = onSelectAccentPreset,
                onOpenCustomColorWheel = { showColorWheel = true },
              )
          }
        }

        // Bottom Controls: Animated Pill Indicators + Back / Next / Get Started
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .widthIn(max = 640.dp)
              .padding(horizontal = 20.dp, vertical = 16.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          OnboardingPageIndicators(
            pageCount = ONBOARDING_PAGE_COUNT,
            currentPage = pagerState.currentPage,
            useExpressiveMotion = motion.useExpressiveMotion,
            onSelectPage = { target ->
              coroutineScope.launch {
                if (motion.useExpressiveMotion) pagerState.animateScrollToPage(target)
                else pagerState.scrollToPage(target)
              }
            },
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            AnimatedVisibility(
              visible = pagerState.currentPage > 0,
              enter =
                if (motion.useExpressiveMotion) {
                  fadeIn(tween(200)) + slideInHorizontally(initialOffsetX = { -it / 3 })
                } else {
                  fadeIn(tween(100))
                },
              exit =
                if (motion.useExpressiveMotion) {
                  fadeOut(tween(160)) + slideOutHorizontally(targetOffsetX = { -it / 3 })
                } else {
                  fadeOut(tween(90))
                },
            ) {
              OutlinedButton(
                onClick = {
                  val target = (pagerState.currentPage - 1).coerceAtLeast(0)
                  coroutineScope.launch {
                    if (motion.useExpressiveMotion) pagerState.animateScrollToPage(target)
                    else pagerState.scrollToPage(target)
                  }
                },
                border = appCardBorder(),
                modifier =
                  Modifier.height(52.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("onboarding_back_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Back", maxLines = 1, softWrap = false)
              }
            }

            val isLastPage = pagerState.currentPage == ONBOARDING_PAGE_COUNT - 1
            Button(
              onClick = {
                if (isLastPage) {
                  onCompleteOnboarding()
                } else {
                  val target = (pagerState.currentPage + 1).coerceAtMost(ONBOARDING_PAGE_COUNT - 1)
                  coroutineScope.launch {
                    if (motion.useExpressiveMotion) pagerState.animateScrollToPage(target)
                    else pagerState.scrollToPage(target)
                  }
                }
              },
              modifier =
                Modifier.weight(1f)
                  .height(52.dp)
                  .minimumInteractiveComponentSize()
                  .testTag(
                    if (isLastPage) "onboarding_get_started_button" else "onboarding_next_button"
                  ),
            ) {
              AnimatedContent(
                targetState = isLastPage,
                transitionSpec = {
                  if (motion.useExpressiveMotion) {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.94f)).togetherWith(
                      fadeOut(tween(130))
                    )
                  } else {
                    fadeIn(tween(90)).togetherWith(fadeOut(tween(80)))
                  }
                },
                label = "onboarding_cta_content",
              ) { last ->
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    text = if (last) "Get Started" else "Next",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    softWrap = false,
                  )
                  Icon(
                    imageVector =
                      if (last) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showColorWheel) {
    ColorWheelPickerDialog(
      initialColor = Color(settings.customAccentArgb),
      onDismiss = { showColorWheel = false },
      onConfirm = { argb ->
        onConfirmCustomAccent(argb)
        showColorWheel = false
      },
    )
  }
}

@Composable
private fun OnboardingFeaturePage(
  pageOffset: Float,
  absOffset: Float,
  useExpressiveMotion: Boolean,
  hero: @Composable () -> Unit,
  eyebrow: String,
  title: String,
  subtitle: String,
  features: List<OnboardingFeatureItem>,
) {
  val isAmoled = LocalIsAmoled.current
  val scrollState = rememberScrollState()

  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(scrollState)
        .padding(horizontal = 20.dp, vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .widthIn(max = 560.dp)
          .graphicsLayer {
            if (useExpressiveMotion) {
              val scale = 1f - (absOffset * 0.08f)
              scaleX = scale
              scaleY = scale
              alpha = (1f - absOffset * 0.35f).coerceIn(0.4f, 1f)
              translationX = pageOffset * -28f
            }
          },
      contentAlignment = Alignment.Center,
    ) {
      hero()
    }

    Column(
      modifier =
        Modifier.fillMaxWidth()
          .widthIn(max = 560.dp)
          .graphicsLayer {
            if (useExpressiveMotion) {
              alpha = (1f - absOffset * 0.45f).coerceIn(0.3f, 1f)
              translationX = pageOffset * 18f
            }
          },
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = eyebrow,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
      )
      Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }

    Column(
      modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      features.forEachIndexed { index, item ->
        Surface(
          modifier =
            Modifier.fillMaxWidth().graphicsLayer {
              if (useExpressiveMotion) {
                translationX = pageOffset * (24f + index * 16f)
                alpha = (1f - absOffset * 0.3f).coerceIn(0.45f, 1f)
              }
            },
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Surface(
              shape = MaterialTheme.shapes.small,
              color = item.iconTint.copy(alpha = 0.16f),
              border = BorderStroke(1.dp, item.iconTint.copy(alpha = 0.45f)),
              modifier = Modifier.size(42.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = item.icon,
                  contentDescription = null,
                  tint = item.iconTint,
                  modifier = Modifier.size(22.dp),
                )
              }
            }
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = item.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OnboardingAppearancePage(
  settings: UserSettings,
  pageOffset: Float,
  absOffset: Float,
  useExpressiveMotion: Boolean,
  onSelectTheme: (AppThemeMode) -> Unit,
  onSelectAccentPreset: (AccentPreset) -> Unit,
  onOpenCustomColorWheel: () -> Unit,
) {
  val isAmoled = LocalIsAmoled.current
  val storePalette = LocalStorePalette.current
  val scrollState = rememberScrollState()

  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(scrollState)
        .padding(horizontal = 20.dp, vertical = 8.dp)
        .graphicsLayer {
          if (useExpressiveMotion) {
            alpha = (1f - absOffset * 0.35f).coerceIn(0.45f, 1f)
            translationX = pageOffset * 20f
          }
        },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "PERSONALIZE YOUR SETUP",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
      )
      Text(
        text = "Choose Your Look",
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
      )
      Text(
        text =
          "Pick a theme and accent color right now—changes apply immediately and can be adjusted anytime in Settings.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }

    // Immediate Live Deal Card Preview reflecting Theme + Accent selection
    Surface(
      modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp).testTag("onboarding_live_preview"),
      shape = MaterialTheme.shapes.large,
      color =
        if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
        else MaterialTheme.colorScheme.surfaceContainer,
      border = appCardBorder(highlighted = true),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Star,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = "Live Preview • ${settings.themeMode.displayName}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
          ) {
            Text(
              text = "-75%",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "Storefront Comparison",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              StoreMiniPill(store = StoreId.STEAM, palette = storePalette)
              StoreMiniPill(store = StoreId.EPIC, palette = storePalette)
              StoreMiniPill(store = StoreId.GOG, palette = storePalette)
            }
          }
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primary,
          ) {
            Text(
              text = "FREE",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onPrimary,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
      }
    }

    // Theme 2x2 Grid (reuses ThemeModePreviewCard for consistent Light #969696, Dark, AMOLED, System styling)
    Column(
      modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.DarkMode,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = "Theme",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onBackground,
        )
      }

      val themeRows = remember { AppThemeMode.entries.chunked(2) }
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        themeRows.forEach { rowModes ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            rowModes.forEach { mode ->
              ThemeModePreviewCard(
                mode = mode,
                selected = settings.themeMode == mode,
                accent = settings.effectiveAccentColor,
                onClick = { onSelectTheme(mode) },
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }

    // Accent Color Selector + Custom Color Wheel
    Surface(
      modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
      shape = MaterialTheme.shapes.medium,
      color =
        if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
        else MaterialTheme.colorScheme.surfaceContainer,
      border = appCardBorder(),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.ColorLens,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "Accent Color",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          Text(
            text = settings.accentPreset.displayName,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
          )
        }

        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          contentPadding = PaddingValues(horizontal = 2.dp),
          modifier = Modifier.fillMaxWidth().testTag("onboarding_accent_row"),
        ) {
          items(AccentPreset.entries) { preset ->
            val isCustom = preset == AccentPreset.CUSTOM
            val isSelected = settings.accentPreset == preset
            val swatchColor =
              if (isCustom) Color(settings.customAccentArgb) else Color(preset.colorArgb)

            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(6.dp),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .clip(MaterialTheme.shapes.small)
                  .clickable(role = Role.Button) {
                    if (isCustom) onOpenCustomColorWheel() else onSelectAccentPreset(preset)
                  }
                  .padding(6.dp)
                  .testTag("onboarding_accent_${preset.name.lowercase()}"),
            ) {
              Box(
                modifier =
                  Modifier.size(46.dp)
                    .clip(CircleShape)
                    .then(
                      if (isCustom) {
                        Modifier.background(
                          Brush.sweepGradient(
                            listOf(
                              Color.Red,
                              Color.Yellow,
                              Color.Green,
                              Color.Cyan,
                              Color.Blue,
                              Color.Magenta,
                              Color.Red,
                            )
                          )
                        )
                      } else {
                        Modifier.background(swatchColor)
                      }
                    )
                    .border(
                      width = if (isSelected) 3.dp else 1.dp,
                      color =
                        if (isSelected) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.outlineVariant,
                      shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
              ) {
                if (isSelected) {
                  Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "${preset.displayName} selected",
                    tint = Color.White,
                    modifier =
                      Modifier.size(22.dp)
                        .background(Color.Black.copy(alpha = 0.52f), CircleShape)
                        .padding(3.dp),
                  )
                }
              }
              Text(
                text = preset.displayName,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
                color =
                  if (isSelected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StoreDealsHeroGraphic(
  pageOffset: Float,
  useExpressiveMotion: Boolean,
) {
  val isAmoled = LocalIsAmoled.current
  val storePalette = LocalStorePalette.current

  Surface(
    modifier = Modifier.fillMaxWidth().height(180.dp),
    shape = MaterialTheme.shapes.extraLarge,
    color =
      if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
      else MaterialTheme.colorScheme.surfaceContainer,
    border = appCardBorder(),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.radialGradient(
              colors =
                listOf(
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                  Color.Transparent,
                )
            )
          )
          .padding(18.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier.graphicsLayer {
              if (useExpressiveMotion) translationX = pageOffset * -42f
            },
        ) {
          HeroIconBadge(
            icon = Icons.Filled.LocalOffer,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
            size = 58.dp,
          )
          HeroIconBadge(
            icon = Icons.Filled.CardGiftcard,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f),
            size = 64.dp,
          )
          HeroIconBadge(
            icon = Icons.Filled.Storefront,
            containerColor = storePalette.steam.container,
            contentColor = storePalette.steam.content,
            borderColor = storePalette.steam.border,
            size = 58.dp,
          )
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier.graphicsLayer {
              if (useExpressiveMotion) translationX = pageOffset * 26f
            },
        ) {
          StoreMiniPill(store = StoreId.STEAM, palette = storePalette)
          StoreMiniPill(store = StoreId.EPIC, palette = storePalette)
          StoreMiniPill(store = StoreId.GOG, palette = storePalette)
        }
      }
    }
  }
}

@Composable
private fun CalendarAndMediaHeroGraphic(
  pageOffset: Float,
  useExpressiveMotion: Boolean,
) {
  val isAmoled = LocalIsAmoled.current
  val storePalette = LocalStorePalette.current

  Surface(
    modifier = Modifier.fillMaxWidth().height(180.dp),
    shape = MaterialTheme.shapes.extraLarge,
    color =
      if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
      else MaterialTheme.colorScheme.surfaceContainer,
    border = appCardBorder(),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.radialGradient(
              colors =
                listOf(
                  storePalette.epic.border.copy(alpha = 0.18f),
                  Color.Transparent,
                )
            )
          )
          .padding(18.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier.graphicsLayer {
              if (useExpressiveMotion) translationX = pageOffset * -36f
            },
        ) {
          HeroIconBadge(
            icon = Icons.Filled.CalendarMonth,
            containerColor = storePalette.epic.container,
            contentColor = storePalette.epic.content,
            borderColor = storePalette.epic.border,
            size = 62.dp,
          )
          HeroIconBadge(
            icon = Icons.Filled.PlayCircle,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
            size = 64.dp,
          )
          HeroIconBadge(
            icon = Icons.Filled.Memory,
            containerColor = storePalette.gog.container,
            contentColor = storePalette.gog.content,
            borderColor = storePalette.gog.border,
            size = 62.dp,
          )
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier.graphicsLayer {
              if (useExpressiveMotion) translationX = pageOffset * 28f
            },
        ) {
          HeroTagPill(text = "Today", highlighted = true)
          HeroTagPill(text = "Upcoming", highlighted = false)
          HeroTagPill(text = "Trailers", highlighted = false)
          HeroTagPill(text = "PC Specs", highlighted = false)
        }
      }
    }
  }
}

@Composable
private fun SearchAndWishlistHeroGraphic(
  pageOffset: Float,
  useExpressiveMotion: Boolean,
) {
  val isAmoled = LocalIsAmoled.current
  val storePalette = LocalStorePalette.current

  Surface(
    modifier = Modifier.fillMaxWidth().height(180.dp),
    shape = MaterialTheme.shapes.extraLarge,
    color =
      if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
      else MaterialTheme.colorScheme.surfaceContainer,
    border = appCardBorder(),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.radialGradient(
              colors =
                listOf(
                  storePalette.gog.border.copy(alpha = 0.18f),
                  Color.Transparent,
                )
            )
          )
          .padding(18.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier.graphicsLayer {
              if (useExpressiveMotion) translationX = pageOffset * -40f
            },
        ) {
          HeroIconBadge(
            icon = Icons.Filled.Search,
            containerColor = storePalette.steam.container,
            contentColor = storePalette.steam.content,
            borderColor = storePalette.steam.border,
            size = 58.dp,
          )
          HeroIconBadge(
            icon = Icons.Filled.Star,
            containerColor = storePalette.epic.container,
            contentColor = storePalette.epic.content,
            borderColor = storePalette.epic.border,
            size = 64.dp,
          )
          HeroIconBadge(
            icon = Icons.Filled.NotificationsActive,
            containerColor = storePalette.gog.container,
            contentColor = storePalette.gog.content,
            borderColor = storePalette.gog.border,
            size = 58.dp,
          )
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier.graphicsLayer {
              if (useExpressiveMotion) translationX = pageOffset * 24f
            },
        ) {
          HeroTagPill(text = "Pinned Wishlist", highlighted = true)
          HeroTagPill(text = "3-Store Search", highlighted = false)
          HeroTagPill(text = "Alerts", highlighted = false)
        }
      }
    }
  }
}

@Composable
private fun HeroIconBadge(
  icon: ImageVector,
  containerColor: Color,
  contentColor: Color,
  borderColor: Color,
  size: androidx.compose.ui.unit.Dp,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = containerColor,
    border = BorderStroke(1.dp, borderColor),
    modifier = Modifier.size(size),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = contentColor,
        modifier = Modifier.size(size * 0.46f),
      )
    }
  }
}

@Composable
private fun StoreMiniPill(
  store: StoreId,
  palette: com.discounthunter.android.ui.theme.StorePalette,
) {
  val colors = palette.forStore(store)
  Surface(
    shape = RoundedCornerShape(999.dp),
    color = colors.container,
    border = BorderStroke(1.dp, colors.border),
  ) {
    Text(
      text = store.shortName,
      style = MaterialTheme.typography.labelSmall,
      color = colors.content,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun HeroTagPill(
  text: String,
  highlighted: Boolean,
) {
  Surface(
    shape = RoundedCornerShape(999.dp),
    color =
      if (highlighted) MaterialTheme.colorScheme.primaryContainer
      else MaterialTheme.colorScheme.surfaceContainerHigh,
    border = appCardBorder(highlighted = highlighted),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color =
        if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant,
      fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun OnboardingPageIndicators(
  pageCount: Int,
  currentPage: Int,
  useExpressiveMotion: Boolean,
  onSelectPage: (Int) -> Unit,
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.testTag("onboarding_page_indicators"),
  ) {
    repeat(pageCount) { index ->
      val selected = index == currentPage
      val width by
        animateDpAsState(
          targetValue = if (selected) 28.dp else 8.dp,
          animationSpec =
            if (useExpressiveMotion) {
              spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
              )
            } else {
              tween(120, easing = FastOutSlowInEasing)
            },
          label = "onboarding_dot_width_$index",
        )
      val color by
        animateColorAsState(
          targetValue =
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant,
          animationSpec = tween(if (useExpressiveMotion) 220 else 100),
          label = "onboarding_dot_color_$index",
        )

      Box(
        modifier =
          Modifier.height(24.dp)
            .clip(CircleShape)
            .clickable(
              onClickLabel = "Go to onboarding step ${index + 1}",
              role = Role.Tab,
              onClick = { onSelectPage(index) },
            )
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier =
            Modifier.width(width)
              .height(8.dp)
              .clip(CircleShape)
              .background(color)
        )
      }
    }
  }
}
