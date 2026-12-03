package com.discounthunter.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.discounthunter.android.R
import com.discounthunter.android.domain.model.UnifiedGameDeal
import com.discounthunter.android.ui.components.DealCard
import com.discounthunter.android.ui.components.ExpressiveLoader
import com.discounthunter.android.ui.theme.LocalIsAmoled
import com.discounthunter.android.ui.theme.LocalMotionPolicy
import com.discounthunter.android.ui.theme.appCardBorder
import com.discounthunter.android.ui.viewmodel.WishlistUiState

@Composable
fun WishlistScreen(
  uiState: WishlistUiState,
  onRemoveSingle: (UnifiedGameDeal) -> Unit,
  onRemoveAll: (Boolean) -> Unit,
  onRefreshPrices: () -> Unit,
  onOpenDetails: (UnifiedGameDeal) -> Unit,
  modifier: Modifier = Modifier,
) {
  val motion = LocalMotionPolicy.current
  val isAmoled = LocalIsAmoled.current

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val useTwoColumns = maxWidth >= 760.dp

    Column(modifier = Modifier.fillMaxSize()) {
      // Stable single-line Header bar that never jumps or wraps "Remove all" onto a new line
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
          Text(
            text = "Wishlist",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
          )
          Text(
            text =
              if (uiState.items.isEmpty()) "Saved games stay here across restarts"
              else "${uiState.items.size} saved ${if (uiState.items.size == 1) "game" else "games"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          androidx.compose.animation.AnimatedVisibility(
            visible = uiState.items.isNotEmpty(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)) + shrinkHorizontally(),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              if (uiState.isRefreshingPrices) {
                ExpressiveLoader(size = 28.dp, modifier = Modifier.padding(end = 8.dp))
              } else {
                IconButton(
                  onClick = onRefreshPrices,
                  enabled = !uiState.isClearingAll,
                  modifier =
                    Modifier.minimumInteractiveComponentSize().testTag("wishlist_refresh_button"),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh wishlist prices",
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
              }

              TextButton(
                onClick = { onRemoveAll(motion.useExpressiveMotion) },
                enabled = !uiState.isClearingAll,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                colors =
                  ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                  ),
                modifier =
                  Modifier.minimumInteractiveComponentSize().testTag("wishlist_remove_all"),
              ) {
                Icon(
                  imageVector = Icons.Filled.DeleteSweep,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = stringResource(R.string.action_remove_all),
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
          }
        }
      }

      AnimatedContent(
        targetState = uiState.items.isEmpty(),
        transitionSpec = {
          if (motion.useExpressiveMotion) {
            fadeIn(tween(240)) togetherWith fadeOut(tween(180))
          } else {
            fadeIn(tween(100)) togetherWith fadeOut(tween(90))
          }
        },
        modifier = Modifier.fillMaxSize(),
        label = "wishlist_empty_or_list",
      ) { isEmpty ->
        if (isEmpty) {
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
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Image(
                  painter = painterResource(id = R.drawable.img_empty_vault),
                  contentDescription = "Empty wishlist vault illustration",
                  contentScale = ContentScale.Crop,
                  modifier =
                    Modifier.fillMaxWidth()
                      .height(160.dp)
                      .clip(MaterialTheme.shapes.medium),
                )
                Text(
                  text = "Your wishlist is empty",
                  style = MaterialTheme.typography.titleLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                  textAlign = TextAlign.Center,
                )
                Text(
                  text =
                    "Tap the star on any deal or search result to track it here. Games remain in your wishlist even when an offer expires.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
              }
            }
          }
        } else {
          LazyVerticalGrid(
            columns = GridCells.Fixed(if (useTwoColumns) 2 else 1),
            modifier = Modifier.fillMaxSize().testTag("wishlist_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            items(uiState.items, key = { it.id }) { deal ->
              val visible = deal.id !in uiState.clearingRevealIds
              Box(
                modifier =
                  Modifier.fillMaxWidth()
                    .animateItem(
                      fadeInSpec = tween(if (motion.useExpressiveMotion) 200 else 100),
                      fadeOutSpec = tween(if (motion.useExpressiveMotion) 180 else 90),
                      placementSpec =
                        if (motion.useExpressiveMotion) spring(stiffness = 380f, dampingRatio = 0.8f)
                        else tween(140),
                    ),
                contentAlignment = Alignment.Center,
              ) {
                androidx.compose.animation.AnimatedVisibility(
                  visible = visible,
                  exit =
                    if (motion.useExpressiveMotion) {
                      slideOutHorizontally(targetOffsetX = { it / 2 }) +
                        fadeOut(tween(240)) +
                        shrinkVertically(tween(240))
                    } else {
                      fadeOut(tween(120))
                    },
                ) {
                  DealCard(
                    deal = deal,
                    onOpenDetails = { onOpenDetails(deal) },
                    onToggleWishlist = { onRemoveSingle(deal) },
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
