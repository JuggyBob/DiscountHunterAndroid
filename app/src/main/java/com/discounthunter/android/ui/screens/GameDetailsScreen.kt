package com.discounthunter.android.ui.screens

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import com.discounthunter.android.domain.logic.DescriptionBlock
import com.discounthunter.android.domain.logic.DescriptionFormatter
import com.discounthunter.android.domain.logic.StoreUrlValidator
import com.discounthunter.android.domain.logic.SystemRequirementsParser
import com.discounthunter.android.domain.model.GameDetails
import com.discounthunter.android.domain.model.MediaScreenshot
import com.discounthunter.android.domain.model.MediaTrailer
import com.discounthunter.android.domain.model.OfferFreeType
import com.discounthunter.android.domain.model.RequirementEntry
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreOfferState
import com.discounthunter.android.ui.components.CoverPlaceholder
import com.discounthunter.android.ui.components.ExpressiveLoader
import com.discounthunter.android.ui.components.StatusPill
import com.discounthunter.android.ui.components.StoreTagChip
import com.discounthunter.android.ui.components.formatLastUpdated
import com.discounthunter.android.ui.components.openExternalUrl
import com.discounthunter.android.ui.theme.LocalIsAmoled
import com.discounthunter.android.ui.theme.LocalMotionPolicy
import com.discounthunter.android.ui.theme.LocalStorePalette
import com.discounthunter.android.ui.theme.appCardBorder
import com.discounthunter.android.ui.viewmodel.GameDetailsUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GameDetailsScreen(
  uiState: GameDetailsUiState,
  onBack: () -> Unit,
  onToggleWishlist: () -> Unit,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  val motion = LocalMotionPolicy.current
  var fullscreenScreenshotIndex by remember { mutableStateOf<Int?>(null) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets(0),
    topBar = {
      TopAppBar(
        windowInsets = WindowInsets(0),
        title = {
          val titleText =
            when (uiState) {
              is GameDetailsUiState.Ready -> uiState.details.title
              GameDetailsUiState.Loading -> "Loading…"
              is GameDetailsUiState.NotFound -> "Game Details"
            }
          Text(
            text = titleText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("details_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Navigate back",
            )
          }
        },
        actions = {
          if (uiState is GameDetailsUiState.Ready) {
            val wishlisted = uiState.details.isWishlisted
            val starScale by
              animateFloatAsState(
                targetValue = if (wishlisted) 1.15f else 1.0f,
                animationSpec =
                  if (motion.useExpressiveMotion) spring(dampingRatio = 0.45f, stiffness = 500f)
                  else tween(120),
                label = "details_star_scale",
              )
            val starTint by
              animateColorAsState(
                targetValue =
                  if (wishlisted) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "details_star_tint",
              )
            IconButton(
              onClick = onRetry,
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = "Refresh game prices and details",
              )
            }
            IconButton(
              onClick = onToggleWishlist,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("details_wishlist_star"),
            ) {
              Icon(
                imageVector = if (wishlisted) Icons.Filled.Star else Icons.Outlined.StarOutline,
                contentDescription =
                  if (wishlisted) "Remove from wishlist" else "Add to wishlist",
                tint = starTint,
                modifier = Modifier.scale(starScale),
              )
            }
          }
        },
      )
    },
  ) { innerPadding ->
    AnimatedContent(
      targetState = uiState,
      transitionSpec = {
        if (motion.useExpressiveMotion) {
          fadeIn(tween(220)) togetherWith fadeOut(tween(150))
        } else {
          fadeIn(tween(100)) togetherWith fadeOut(tween(80))
        }
      },
      contentKey = { state ->
        when (state) {
          GameDetailsUiState.Loading -> "loading"
          is GameDetailsUiState.NotFound -> "not_found"
          is GameDetailsUiState.Ready -> "ready_${state.details.gameId}"
        }
      },
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      label = "details_state_transition",
    ) { state ->
      when (state) {
        GameDetailsUiState.Loading -> {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
            ExpressiveLoader()
          }
        }

        is GameDetailsUiState.NotFound -> {
          Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(text = state.message, style = MaterialTheme.typography.titleMedium)
              Button(onClick = onRetry) { Text("Retry") }
            }
          }
        }

        is GameDetailsUiState.Ready -> {
          val details = state.details
          GameDetailsBody(
            details = details,
            onOpenScreenshot = { index -> fullscreenScreenshotIndex = index },
            onRetry = onRetry,
            modifier = Modifier.fillMaxSize(),
          )

          val viewerIndex = fullscreenScreenshotIndex
          if (viewerIndex != null && details.screenshots.isNotEmpty()) {
            FullscreenScreenshotViewer(
              screenshots = details.screenshots,
              initialIndex = viewerIndex.coerceIn(0, details.screenshots.lastIndex),
              onClose = { fullscreenScreenshotIndex = null },
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameDetailsBody(
  details: GameDetails,
  onOpenScreenshot: (Int) -> Unit,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val storePalette = LocalStorePalette.current
  val isAmoled = LocalIsAmoled.current
  val motion = LocalMotionPolicy.current

  var playingTrailerPage by remember(details.gameId) { mutableStateOf<Int?>(null) }
  var descriptionExpanded by remember(details.gameId) { mutableStateOf(false) }

  LazyColumn(
    modifier = modifier.testTag("game_details_scroll"),
    contentPadding = PaddingValues(bottom = 32.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // 1. Trailers FIRST with direct HorizontalPager swipe (no chip selector row beneath!)
    if (details.trailers.isNotEmpty()) {
      item(key = "trailers_section") {
        val trailerPagerState =
          rememberPagerState(pageCount = { details.trailers.size })

        // Pause/release ExoPlayer whenever the user swipes to another trailer page
        LaunchedEffect(trailerPagerState.currentPage) {
          if (playingTrailerPage != null && playingTrailerPage != trailerPagerState.currentPage) {
            playingTrailerPage = null
          }
        }

        val currentTrailer =
          details.trailers[trailerPagerState.currentPage.coerceIn(0, details.trailers.lastIndex)]

        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Videocam,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text =
                  if (details.trailers.size > 1) {
                    "Trailers (${trailerPagerState.currentPage + 1}/${details.trailers.size})"
                  } else {
                    "Trailer"
                  },
                style = MaterialTheme.typography.titleMedium,
              )
              if (details.trailers.size > 1) {
                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Filled.Swipe,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.size(13.dp),
                    )
                    Text(
                      text = "Swipe",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                      maxLines = 1,
                      softWrap = false,
                    )
                  }
                }
              }
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (details.trailers.size > 1) {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  repeat(details.trailers.size.coerceAtMost(7)) { idx ->
                    val active = idx == trailerPagerState.currentPage
                    Box(
                      modifier =
                        Modifier.requiredSize(if (active) 7.dp else 5.dp)
                          .clip(CircleShape)
                          .background(
                            if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline
                          )
                    )
                  }
                }
              }
              Text(
                text = "Source: ${currentTrailer.source.shortName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
              )
            }
          }

          HorizontalPager(
            state = trailerPagerState,
            pageSpacing = 12.dp,
            modifier =
              Modifier.fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.medium)
                .testTag("trailer_horizontal_pager"),
          ) { page ->
            val trailer = details.trailers[page]
            val isPlayingThisPage = playingTrailerPage == page

            Surface(
              shape = MaterialTheme.shapes.medium,
              border = appCardBorder(),
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              modifier = Modifier.fillMaxSize(),
            ) {
              if (isPlayingThisPage) {
                InAppTrailerPlayer(
                  trailer = trailer,
                  modifier = Modifier.fillMaxSize(),
                )
              } else {
                Box(
                  modifier =
                    Modifier.fillMaxSize()
                      .clickable { playingTrailerPage = page }
                      .testTag("play_trailer_button"),
                  contentAlignment = Alignment.Center,
                ) {
                  if (!trailer.thumbnailUrl.isNullOrBlank()) {
                    SubcomposeAsyncImage(
                      model = trailer.thumbnailUrl,
                      contentDescription = "${trailer.title} thumbnail",
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.fillMaxSize(),
                      loading = { CoverPlaceholder(title = trailer.title) },
                      error = { CoverPlaceholder(title = trailer.title) },
                    )
                  } else if (!details.coverUrl.isNullOrBlank()) {
                    SubcomposeAsyncImage(
                      model = details.coverUrl,
                      contentDescription = trailer.title,
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.fillMaxSize(),
                    )
                  } else {
                    CoverPlaceholder(title = trailer.title)
                  }

                  Box(
                    modifier =
                      Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.36f))
                  )

                  Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Play trailer in app",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(36.dp),
                      )
                    }
                  }

                  if (details.trailers.size > 1) {
                    Surface(
                      modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                      shape = RoundedCornerShape(8.dp),
                      color = Color.Black.copy(alpha = 0.72f),
                    ) {
                      Text(
                        text = "${page + 1} / ${details.trailers.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                      )
                    }
                  }

                  Surface(
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                  ) {
                    Text(
                      text = "Tap to play • ${trailer.title}",
                      style = MaterialTheme.typography.labelMedium,
                      color = Color.White,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    } else if (!details.coverUrl.isNullOrBlank()) {
      item(key = "hero_cover") {
        Surface(
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 16.dp)
              .aspectRatio(16f / 8.5f),
          shape = MaterialTheme.shapes.medium,
          border = appCardBorder(),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
          SubcomposeAsyncImage(
            model = details.coverUrl,
            contentDescription = "${details.title} cover",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            loading = { CoverPlaceholder(title = details.title) },
            error = { CoverPlaceholder(title = details.title) },
          )
        }
      }
    }

    // 2. Screenshots Gallery AFTER Trailer
    if (details.screenshots.isNotEmpty()) {
      item(key = "screenshots_section") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Screenshots (${details.screenshots.size})",
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = "Source: ${details.screenshots.first().source.shortName}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.testTag("details_screenshots_carousel"),
          ) {
            itemsIndexed(details.screenshots) { idx, shot ->
              Surface(
                modifier =
                  Modifier.width(240.dp)
                    .aspectRatio(16f / 9f)
                    .clip(MaterialTheme.shapes.small)
                    .clickable { onOpenScreenshot(idx) }
                    .testTag("screenshot_thumb_$idx"),
                shape = MaterialTheme.shapes.small,
                border = appCardBorder(),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
              ) {
                SubcomposeAsyncImage(
                  model = shot.thumbnailUrl,
                  contentDescription = "Screenshot ${idx + 1} of ${details.title}",
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }
          }
        }
      }
    }

    // 3. Title, Sample Banner, Loading Indicator & Primary Claim CTA
    item(key = "title_and_cta") {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (details.isSampleData) {
          StatusPill(
            text = "SAMPLE DATA — NOT LIVE PRICES",
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
          )
        }

        Text(
          text = details.title,
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onBackground,
        )

        if (!details.editionNote.isNullOrBlank()) {
          Text(
            text = details.editionNote,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
        }

        AnimatedVisibility(visible = details.isLoadingDetails) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ExpressiveLoader(size = 24.dp)
            Text(
              text = "Checking all stores for prices & metadata…",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        val best = details.bestOffer
        val bestPrice = best?.price
        val isTempFree = bestPrice?.isTemporaryFreePromotion == true

        Surface(
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(highlighted = isTempFree),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(
              modifier = Modifier.weight(1f).padding(end = 10.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = "Best Verified Price",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (best != null && bestPrice != null) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  StoreTagChip(store = best.store, colors = storePalette.forStore(best.store))
                  Text(
                    text =
                      when (bestPrice.freeType) {
                        OfferFreeType.DEMO_OR_TRIAL -> "Demo"
                        OfferFreeType.PERMANENTLY_FREE_OR_F2P -> "Free to Play"
                        OfferFreeType.FREE_WEEKEND_OR_TRIAL -> "Free Weekend"
                        OfferFreeType.TEMPORARY_GIVEAWAY -> "Free"
                        OfferFreeType.NONE -> bestPrice.formattedFinal
                      },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color =
                      if (isTempFree) MaterialTheme.colorScheme.tertiary
                      else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                  )
                }
                if (!bestPrice.formattedOriginal.isNullOrBlank() &&
                  (bestPrice.isDiscounted || isTempFree)
                ) {
                  Text(
                    text = "Was ${bestPrice.formattedOriginal} (-${bestPrice.discountPercent}%)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else {
                Text(
                  text = "No current price available",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Text(
                text = "Checked ${formatLastUpdated(details.lastUpdatedEpochMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            val claimUrl =
              best?.let {
                StoreUrlValidator.sanitizeVerifiedUrl(
                  store = it.store,
                  rawUrl = it.storePageUrl,
                  isMysteryUnannounced = it.isMysteryUnannounced,
                )
              }
            Button(
              onClick = { openExternalUrl(context, claimUrl) },
              enabled = !claimUrl.isNullOrBlank(),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
              colors =
                if (isTempFree) {
                  ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                  )
                } else {
                  ButtonDefaults.buttonColors()
                },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("details_claim_best"),
            ) {
              Icon(
                imageVector =
                  if (isTempFree) Icons.Filled.CardGiftcard
                  else Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text =
                  when {
                    claimUrl.isNullOrBlank() -> "Link unavailable"
                    isTempFree -> "Claim Free"
                    best != null -> "Open ${best.store.shortName}"
                    else -> "Unavailable"
                  },
                maxLines = 1,
                softWrap = false,
              )
            }
          }
        }
      }
    }

    // 4. Price & Availability Comparison Across Steam, Epic, GOG
    item(key = "store_availability_section") {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Store Prices & Availability",
          style = MaterialTheme.typography.titleMedium,
        )
        if (details.hasCurrencyMismatch) {
          Text(
            text = "Note: Stores returned different regional currencies; displayed prices preserve each store's original currency.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        for (store in StoreId.entries) {
          val state =
            details.storeOffers[store]
              ?: StoreOfferState.Unavailable(store, "Not checked")
          StoreAvailabilityRow(
            store = store,
            state = state,
            onOpenStorePage = { url -> openExternalUrl(context, url) },
            onRetry = onRetry,
          )
        }
      }
    }

    // 5. Metadata (Genres, Developer, Publisher, Release Date, Platforms)
    if (details.genres != null ||
      details.developers != null ||
      details.publishers != null ||
      details.releaseDate != null ||
      details.platforms != null
    ) {
      item(key = "metadata_section") {
        Surface(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "Game Information",
              style = MaterialTheme.typography.titleMedium,
            )

            details.genres?.let { sourced ->
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = "Genres (via ${sourced.source.shortName})",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  sourced.value.forEach { genre ->
                    Surface(
                      shape = RoundedCornerShape(8.dp),
                      color = MaterialTheme.colorScheme.surfaceContainerHigh,
                      border = appCardBorder(),
                    ) {
                      Text(
                        text = genre,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                      )
                    }
                  }
                }
              }
            }

            details.developers?.let {
              MetadataKeyValueRow("Developer", it.value.joinToString(", "), it.source.shortName)
            }
            details.publishers?.let {
              MetadataKeyValueRow("Publisher", it.value.joinToString(", "), it.source.shortName)
            }
            details.releaseDate?.let {
              MetadataKeyValueRow("Release Date", it.value, it.source.shortName)
            }
            details.platforms?.let {
              MetadataKeyValueRow("Platforms", it.value.joinToString(", "), it.source.shortName)
            }
          }
        }
      }
    }

    // 6. About This Game (readable formatted typography, zero OBJ; hidden completely if no readable text exists)
    val validDesc =
      details.description?.takeIf {
        com.discounthunter.android.data.repository.DealsRepository.isReadableDescription(it.value)
      }
    val formattedDesc =
      validDesc?.value?.let { DescriptionFormatter.format(it) }?.takeIf { formatted ->
        formatted.blocks.any {
          it is DescriptionBlock.Paragraph || it is DescriptionBlock.BulletList
        }
      }
    if (validDesc != null && formattedDesc != null) {
      item(key = "description_section") {
        Surface(
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 16.dp)
              .animateContentSize(
                animationSpec =
                  if (motion.useExpressiveMotion) spring(stiffness = 380f, dampingRatio = 0.85f)
                  else tween(150)
              )
              .testTag("description_section_card"),
          shape = MaterialTheme.shapes.medium,
          color =
            if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainer,
          border = appCardBorder(),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "About This Game",
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = "Source: ${validDesc.source.shortName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            val visibleBlocks =
              if (descriptionExpanded || !formattedDesc.isLong) {
                formattedDesc.blocks
              } else {
                formattedDesc.blocks.take(2)
              }

            Column(
              modifier = Modifier.widthIn(max = 620.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              if (formattedDesc.highlights.isNotEmpty()) {
                Surface(
                  shape = MaterialTheme.shapes.small,
                  color = MaterialTheme.colorScheme.surfaceContainerHigh,
                  border = appCardBorder(),
                ) {
                  Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Text(
                      text = "Highlights from ${validDesc.source.shortName}",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.primary,
                    )
                    formattedDesc.highlights.forEach { hl ->
                      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                          text = "•",
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                          text = hl,
                          style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                          color = MaterialTheme.colorScheme.onSurface,
                        )
                      }
                    }
                  }
                }
              }

              visibleBlocks.forEach { block ->
                when (block) {
                  is DescriptionBlock.Heading -> {
                    Text(
                      text = block.text,
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.padding(top = 2.dp),
                    )
                  }
                  is DescriptionBlock.Paragraph -> {
                    Text(
                      text = block.text,
                      style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                  }
                  is DescriptionBlock.BulletList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                      block.items.forEach { bullet ->
                        Row(
                          modifier = Modifier.fillMaxWidth(),
                          horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                          Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                          )
                          Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                          )
                        }
                      }
                    }
                  }
                }
              }

              if (formattedDesc.isLong) {
                TextButton(
                  onClick = { descriptionExpanded = !descriptionExpanded },
                  contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                  modifier = Modifier.testTag("description_read_more_button"),
                ) {
                  Text(if (descriptionExpanded) "Show less" else "Read more")
                  Spacer(modifier = Modifier.width(4.dp))
                  Icon(
                    imageVector =
                      if (descriptionExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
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

    // 7. System Requirements (separated Minimum & Recommended cards, zero duplicate labels)
    details.systemRequirements?.let { req ->
      val hasEntries =
        req.minimumEntries.isNotEmpty() ||
          req.recommendedEntries.isNotEmpty() ||
          !req.minimum.isNullOrBlank() ||
          !req.recommended.isNullOrBlank()
      if (hasEntries) {
        item(key = "sys_req_section") {
          val minEntries =
            remember(req) {
              req.minimumEntries.ifEmpty { SystemRequirementsParser.parseSingleGroup(req.minimum) }
            }
          val recEntries =
            remember(req) {
              req.recommendedEntries.ifEmpty { SystemRequirementsParser.parseSingleGroup(req.recommended) }
            }
          if (minEntries.isNotEmpty() || recEntries.isNotEmpty()) {
            Surface(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            shape = MaterialTheme.shapes.medium,
            color =
              if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
              else MaterialTheme.colorScheme.surfaceContainer,
            border = appCardBorder(),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Computer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text = "System Requirements",
                    style = MaterialTheme.typography.titleMedium,
                  )
                }
                Text(
                  text = "Source: ${req.source.shortName}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              if (minEntries.isNotEmpty()) {
                RequirementsTierCard(
                  tierTitle = "Minimum",
                  entries = minEntries,
                )
              }
                if (recEntries.isNotEmpty()) {
                  RequirementsTierCard(
                    tierTitle = "Recommended",
                    entries = recEntries,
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

@Composable
private fun RequirementsTierCard(
  tierTitle: String,
  entries: List<RequirementEntry>,
) {
  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    border = appCardBorder(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = tierTitle,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
      )
      entries.forEach { entry ->
        if (entry.label != null) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Text(
              text = entry.label,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(0.32f),
            )
            Text(
              text = entry.value,
              style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(0.68f),
            )
          }
        } else {
          Text(
            text = entry.value,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun MetadataKeyValueRow(label: String, value: String, sourceName: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Top,
  ) {
    Column(modifier = Modifier.weight(0.38f)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "via $sourceName",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
      )
    }
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(0.62f),
    )
  }
}

@Composable
private fun StoreAvailabilityRow(
  store: StoreId,
  state: StoreOfferState,
  onOpenStorePage: (String) -> Unit,
  onRetry: () -> Unit,
) {
  val palette = LocalStorePalette.current
  val colors = palette.forStore(store)
  val isAmoled = LocalIsAmoled.current

  Surface(
    shape = MaterialTheme.shapes.small,
    color =
      if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
      else MaterialTheme.colorScheme.surfaceContainer,
    border = appCardBorder(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        StoreTagChip(store = store, colors = colors)

        when (state) {
          is StoreOfferState.Available -> {
            val price = state.offer.price
            val isTempFree = price?.isTemporaryFreePromotion == true
            if (state.offer.isMysteryUnannounced) {
              Text(
                text = "Not announced yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else if (price != null) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text =
                    when (price.freeType) {
                      OfferFreeType.DEMO_OR_TRIAL -> "Demo"
                      OfferFreeType.PERMANENTLY_FREE_OR_F2P -> "Free to Play"
                      OfferFreeType.FREE_WEEKEND_OR_TRIAL -> "Free Weekend"
                      OfferFreeType.TEMPORARY_GIVEAWAY -> "Free"
                      OfferFreeType.NONE -> price.formattedFinal
                    },
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                  color =
                    if (isTempFree) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  softWrap = false,
                )
                if (!price.formattedOriginal.isNullOrBlank() &&
                  (price.isDiscounted || isTempFree)
                ) {
                  Text(
                    text = price.formattedOriginal,
                    style = MaterialTheme.typography.bodySmall,
                    textDecoration = TextDecoration.LineThrough,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                if (price.isDiscounted) {
                  Text(
                    text = "-${price.discountPercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            } else {
              Text(
                text = "Listed (price not returned by store)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          is StoreOfferState.Unavailable -> {
            Text(
              text = state.reason,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          is StoreOfferState.Failed -> {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "Price fetch error: ${state.message}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
              )
            }
          }

          is StoreOfferState.Loading -> {
            Text(
              text = "Checking price…",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(modifier = Modifier.width(8.dp))

      when (state) {
        is StoreOfferState.Available -> {
          val url =
            StoreUrlValidator.sanitizeVerifiedUrl(
              store = store,
              rawUrl = state.offer.storePageUrl,
              isMysteryUnannounced = state.offer.isMysteryUnannounced,
            )
          if (!url.isNullOrBlank()) {
            OutlinedButton(
              onClick = { onOpenStorePage(url) },
              border = appCardBorder(),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .testTag("open_store_${store.name.lowercase()}"),
            ) {
              Text("Open ${store.shortName}", maxLines = 1, softWrap = false)
              Spacer(modifier = Modifier.width(4.dp))
              Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
              )
            }
          } else {
            OutlinedButton(
              onClick = {},
              enabled = false,
              border = appCardBorder(),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .testTag("open_store_unavailable_${store.name.lowercase()}"),
            ) {
              Text("Link unavailable", maxLines = 1, softWrap = false)
            }
          }
        }
        is StoreOfferState.Failed -> {
          OutlinedButton(
            onClick = onRetry,
            border = appCardBorder(),
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Text("Retry", maxLines = 1, softWrap = false)
          }
        }
        else -> Unit
      }
    }
  }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun InAppTrailerPlayer(
  trailer: MediaTrailer,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val exoPlayer =
    remember(trailer.streamUrl) {
      ExoPlayer.Builder(context).build().apply {
        setMediaItem(MediaItem.fromUri(trailer.streamUrl))
        prepare()
        playWhenReady = true
      }
    }

  DisposableEffect(exoPlayer, lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        exoPlayer.pause()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      exoPlayer.release()
    }
  }

  AndroidView(
    factory = { ctx ->
      PlayerView(ctx).apply {
        player = exoPlayer
        useController = true
        controllerShowTimeoutMs = 2500
        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
        layoutParams =
          FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
          )
      }
    },
    update = { view ->
      if (view.player !== exoPlayer) {
        view.player = exoPlayer
      }
    },
    modifier = modifier.testTag("in_app_trailer_player"),
  )
}

@Composable
private fun FullscreenScreenshotViewer(
  screenshots: List<MediaScreenshot>,
  initialIndex: Int,
  onClose: () -> Unit,
) {
  val motion = LocalMotionPolicy.current
  val coroutineScope = rememberCoroutineScope()
  var visible by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { visible = true }

  val safeInitialIndex = initialIndex.coerceIn(0, (screenshots.size - 1).coerceAtLeast(0))
  val pagerState = rememberPagerState(initialPage = safeInitialIndex, pageCount = { screenshots.size })
  var isCurrentPageZoomed by remember { mutableStateOf(false) }

  LaunchedEffect(pagerState.currentPage) {
    isCurrentPageZoomed = false
  }

  Dialog(
    onDismissRequest = onClose,
    properties =
      DialogProperties(
        usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false,
      ),
  ) {
    BackHandler(onBack = onClose)

    AnimatedVisibility(
      visible = visible,
      enter =
        if (motion.useExpressiveMotion) fadeIn(tween(220)) + scaleIn(initialScale = 0.92f)
        else fadeIn(tween(120)),
      exit =
        if (motion.useExpressiveMotion) fadeOut(tween(180)) + scaleOut(targetScale = 0.94f)
        else fadeOut(tween(100)),
    ) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding()
            .testTag("fullscreen_screenshot_viewer"),
      ) {
        HorizontalPager(
          state = pagerState,
          userScrollEnabled = !isCurrentPageZoomed,
          modifier = Modifier.fillMaxSize().testTag("fullscreen_screenshot_pager"),
        ) { page ->
          val shot = screenshots[page]
          var zoomScale by remember(page) { mutableFloatStateOf(1f) }
          var panOffset by remember(page) { mutableStateOf(Offset.Zero) }

          LaunchedEffect(pagerState.currentPage) {
            if (pagerState.currentPage != page && (zoomScale != 1f || panOffset != Offset.Zero)) {
              zoomScale = 1f
              panOffset = Offset.Zero
            }
          }

          LaunchedEffect(zoomScale, pagerState.currentPage) {
            if (pagerState.currentPage == page) {
              isCurrentPageZoomed = zoomScale > 1.05f
            }
          }

          Box(
            modifier =
              Modifier.fillMaxSize()
                .pointerInput(page) {
                  detectTapGestures(
                    onDoubleTap = {
                      if (zoomScale > 1.1f) {
                        zoomScale = 1f
                        panOffset = Offset.Zero
                      } else {
                        zoomScale = 2.2f
                      }
                    }
                  )
                }
                .pointerInput(page) {
                  awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var totalPanDistance = 0f
                    var hasActivatedDragOrPinch = false
                    val touchSlop = viewConfiguration.touchSlop
                    do {
                      val event = awaitPointerEvent()
                      val canceled = event.changes.any { it.isConsumed }
                      if (!canceled) {
                        val pressedCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val isPinching = pressedCount > 1 || abs(zoomChange - 1f) > 0.01f
                        totalPanDistance += panChange.getDistance()
                        if (isPinching || (zoomScale > 1.05f && (hasActivatedDragOrPinch || totalPanDistance > touchSlop))) {
                          hasActivatedDragOrPinch = true
                          val nextScale = (zoomScale * zoomChange).coerceIn(1f, 3.5f)
                          zoomScale = nextScale
                          if (nextScale > 1.05f) {
                            val maxX = size.width * (nextScale - 1f) / 2f
                            val maxY = size.height * (nextScale - 1f) / 2f
                            panOffset =
                              Offset(
                                x = (panOffset.x + panChange.x).coerceIn(-maxX, maxX),
                                y = (panOffset.y + panChange.y).coerceIn(-maxY, maxY),
                              )
                          } else {
                            panOffset = Offset.Zero
                          }
                          event.changes.forEach { change ->
                            if (change.positionChanged()) change.consume()
                          }
                        }
                      }
                    } while (event.changes.any { it.pressed })
                  }
                },
            contentAlignment = Alignment.Center,
          ) {
            SubcomposeAsyncImage(
              model = shot.fullUrl,
              contentDescription = "Fullscreen screenshot ${page + 1}",
              contentScale = ContentScale.Fit,
              modifier =
                Modifier.fillMaxSize()
                  .graphicsLayer {
                    scaleX = zoomScale
                    scaleY = zoomScale
                    translationX = panOffset.x
                    translationY = panOffset.y
                  },
              loading = {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                  ExpressiveLoader()
                }
              },
            )
          }
        }

        Row(
          modifier =
            Modifier.fillMaxWidth()
              .align(Alignment.TopCenter)
              .background(
                Brush.verticalGradient(
                  listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                )
              )
              .padding(horizontal = 16.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "${pagerState.currentPage + 1} / ${screenshots.size}",
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
          )
          IconButton(
            onClick = onClose,
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .testTag("close_fullscreen_viewer"),
          ) {
            Icon(
              imageVector = Icons.Filled.Close,
              contentDescription = "Close fullscreen viewer",
              tint = Color.White,
            )
          }
        }

        if (screenshots.size > 1) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                  Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                  )
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = {
                val target = (pagerState.currentPage - 1).coerceAtLeast(0)
                coroutineScope.launch { pagerState.animateScrollToPage(target) }
              },
              enabled = pagerState.currentPage > 0,
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .clip(CircleShape)
                  .background(Color.Black.copy(alpha = if (pagerState.currentPage > 0) 0.55f else 0.2f))
                  .testTag("fullscreen_prev_screenshot"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Previous screenshot",
                tint = Color.White.copy(alpha = if (pagerState.currentPage > 0) 1f else 0.35f),
              )
            }

            Text(
              text =
                if (isCurrentPageZoomed) "Double-tap to reset zoom"
                else "Swipe left or right • Double-tap to zoom",
              style = MaterialTheme.typography.labelMedium,
              color = Color.White.copy(alpha = 0.85f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 10.dp),
            )

            IconButton(
              onClick = {
                val target = (pagerState.currentPage + 1).coerceAtMost(screenshots.lastIndex)
                coroutineScope.launch { pagerState.animateScrollToPage(target) }
              },
              enabled = pagerState.currentPage < screenshots.lastIndex,
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .clip(CircleShape)
                  .background(
                    Color.Black.copy(
                      alpha = if (pagerState.currentPage < screenshots.lastIndex) 0.55f else 0.2f
                    )
                  )
                  .testTag("fullscreen_next_screenshot"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Next screenshot",
                tint =
                  Color.White.copy(
                    alpha = if (pagerState.currentPage < screenshots.lastIndex) 1f else 0.35f
                  ),
              )
            }
          }
        }
      }
    }
  }
}
