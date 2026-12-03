package com.discounthunter.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.discounthunter.android.R
import com.discounthunter.android.domain.logic.StoreUrlValidator
import com.discounthunter.android.domain.model.OfferFreeType
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.UnifiedGameDeal
import com.discounthunter.android.ui.theme.LocalIsAmoled
import com.discounthunter.android.ui.theme.LocalMotionPolicy
import com.discounthunter.android.ui.theme.LocalStorePalette
import com.discounthunter.android.ui.theme.appCardBorder

@Composable
fun DealCard(
  deal: UnifiedGameDeal,
  onOpenDetails: () -> Unit,
  onToggleWishlist: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val motion = LocalMotionPolicy.current
  val isAmoled = LocalIsAmoled.current
  val storePalette = LocalStorePalette.current

  val bestOffer = deal.bestAvailableOffer
  val bestStore = bestOffer?.store
  val price = bestOffer?.price
  val claimUrl =
    if (bestStore != null) {
      StoreUrlValidator.sanitizeVerifiedUrl(
        store = bestStore,
        rawUrl = bestOffer.storePageUrl,
        isMysteryUnannounced = deal.isMysteryUnannounced,
      )
    } else {
      null
    }
  val isTempFree = deal.isFreeOffer && !deal.isMysteryUnannounced
  val freeType = price?.freeType ?: OfferFreeType.NONE

  val starScale by
    animateFloatAsState(
      targetValue = if (deal.isWishlisted) 1.15f else 1.0f,
      animationSpec =
        if (motion.useExpressiveMotion) spring(dampingRatio = 0.45f, stiffness = 500f)
        else tween(durationMillis = 120),
      label = "wishlist_star_scale",
    )
  val starTint by
    animateColorAsState(
      targetValue =
        if (deal.isWishlisted) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
      animationSpec = tween(durationMillis = if (motion.useExpressiveMotion) 200 else 90),
      label = "wishlist_star_tint",
    )

  val borderStroke =
    when {
      isTempFree -> BorderStroke(1.25.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.72f))
      else -> appCardBorder()
    }

  OutlinedCard(
    modifier =
      modifier
        .fillMaxWidth()
        .testTag("deal_card_${deal.id}")
        .clip(MaterialTheme.shapes.medium)
        .clickable(onClick = onOpenDetails),
    shape = MaterialTheme.shapes.medium,
    border = borderStroke,
    colors =
      CardDefaults.outlinedCardColors(
        containerColor =
          if (isAmoled) MaterialTheme.colorScheme.surfaceContainerLow
          else MaterialTheme.colorScheme.surfaceContainer,
      ),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      // Cover image banner + overlays
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .aspectRatio(16f / 7.8f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
      ) {
        if (deal.isMysteryUnannounced) {
          Box(
            modifier =
              Modifier.fillMaxSize()
                .background(
                  Brush.linearGradient(
                    colors =
                      listOf(
                        Color(0xFF1F1F23),
                        Color(0xFF2D2B32),
                        Color(0xFF17171A),
                      )
                  )
                ),
            contentAlignment = Alignment.Center,
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Icon(
                imageVector = Icons.Filled.HelpOutline,
                contentDescription = "Mystery unannounced offer",
                tint = Color(0xFFFBBF24),
                modifier = Modifier.size(42.dp),
              )
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text = "Not announced yet",
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFFFDE68A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        } else if (!deal.coverImageUrl.isNullOrBlank()) {
          SubcomposeAsyncImage(
            model = deal.coverImageUrl,
            contentDescription = "${deal.canonicalTitle} cover image",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            loading = { CoverPlaceholder(title = deal.canonicalTitle) },
            error = { CoverPlaceholder(title = deal.canonicalTitle) },
          )
        } else {
          CoverPlaceholder(title = deal.canonicalTitle)
        }

        // Bottom subtle scrim for badge legibility
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .height(46.dp)
              .align(Alignment.BottomCenter)
              .background(
                Brush.verticalGradient(
                  colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f))
                )
              )
        )

        // Top-start status pills (Sample Data / Stale / Scheduled)
        Row(
          modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (deal.isSampleData) {
            StatusPill(
              text = "SAMPLE DATA",
              containerColor = Color(0xFF991B1B),
              contentColor = Color.White,
            )
          }
          if (deal.isStaleCache) {
            StatusPill(
              text = "CACHED",
              containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
              contentColor = MaterialTheme.colorScheme.onSurface,
            )
          }
          if (deal.isScheduledUpcoming && !deal.isMysteryUnannounced) {
            StatusPill(
              text = "UPCOMING",
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            )
          }
        }

        // Top-end wishlist star button (min 48dp touch target)
        if (onToggleWishlist != null && !deal.isMysteryUnannounced) {
          Surface(
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            IconButton(
              onClick = onToggleWishlist,
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .testTag("wishlist_star_${deal.id}"),
            ) {
              Icon(
                imageVector =
                  if (deal.isWishlisted) Icons.Filled.Star else Icons.Outlined.StarOutline,
                contentDescription =
                  if (deal.isWishlisted) stringResource(R.string.wishlist_remove_cd)
                  else stringResource(R.string.wishlist_add_cd),
                tint = starTint,
                modifier = Modifier.scale(starScale),
              )
            }
          }
        }

        // Bottom-start Discount or Free badge
        if (price != null && (isTempFree || price.isDiscounted || price.isPermanentlyFreeOrDemo)) {
          val (badgeText, bg, fg) =
            when {
              freeType == OfferFreeType.FREE_WEEKEND_OR_TRIAL ->
                Triple(
                  "FREE WEEKEND",
                  MaterialTheme.colorScheme.tertiary,
                  MaterialTheme.colorScheme.onTertiary,
                )
              isTempFree ->
                Triple(
                  "FREE",
                  MaterialTheme.colorScheme.tertiary,
                  MaterialTheme.colorScheme.onTertiary,
                )
              freeType == OfferFreeType.DEMO_OR_TRIAL ->
                Triple(
                  "DEMO",
                  MaterialTheme.colorScheme.surfaceContainerHighest,
                  MaterialTheme.colorScheme.onSurface,
                )
              freeType == OfferFreeType.PERMANENTLY_FREE_OR_F2P ->
                Triple(
                  "FREE TO PLAY",
                  MaterialTheme.colorScheme.surfaceContainerHighest,
                  MaterialTheme.colorScheme.onSurface,
                )
              else ->
                Triple(
                  "-${price.discountPercent}%",
                  MaterialTheme.colorScheme.primary,
                  MaterialTheme.colorScheme.onPrimary,
                )
            }
          StatusPill(
            text = badgeText,
            containerColor = bg,
            contentColor = fg,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
          )
        }
      }

      Column(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Title & Edition
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text(
            text = deal.canonicalTitle,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (!deal.editionNote.isNullOrBlank()) {
            Text(
              text = deal.editionNote,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        // Offer window if scheduled/timed (in user's local timezone)
        val windowLabel = formatLocalOfferWindow(deal.offerStartEpochMs, deal.offerEndEpochMs)
        if (windowLabel != null) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Schedule,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(15.dp),
            )
            Text(
              text = windowLabel,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        // Store badge + price + non-wrapping CTA button
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f).padding(end = 10.dp),
          ) {
            if (bestStore != null) {
              StoreTagChip(store = bestStore, colors = storePalette.forStore(bestStore))
            }

            Column(modifier = Modifier.weight(1f, fill = false)) {
              if (deal.isMysteryUnannounced) {
                Text(
                  text = "Unannounced",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              } else if (price != null) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = deal.bestPriceDisplay(),
                    style =
                      MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color =
                      if (isTempFree) MaterialTheme.colorScheme.tertiary
                      else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (!price.formattedOriginal.isNullOrBlank() &&
                    (price.isDiscounted || isTempFree)
                  ) {
                    Text(
                      text = price.formattedOriginal,
                      style = MaterialTheme.typography.bodySmall,
                      textDecoration = TextDecoration.LineThrough,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      softWrap = false,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                if (deal.hasCurrencyMismatch) {
                  Text(
                    text = "Currency varies by store",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              } else {
                Text(
                  text = "Price unavailable",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

          val canClaim = !claimUrl.isNullOrBlank()
          Button(
            onClick = { openExternalUrl(context, claimUrl) },
            enabled = canClaim,
            shape = MaterialTheme.shapes.small,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            colors =
              if (isTempFree) {
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.tertiary,
                  contentColor = MaterialTheme.colorScheme.onTertiary,
                )
              } else {
                ButtonDefaults.buttonColors()
              },
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("claim_deal_${deal.id}")
                .semantics {
                  contentDescription =
                    if (canClaim && bestStore != null) "Claim deal on ${bestStore.displayName}"
                    else "Store link unavailable"
                },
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
                  !canClaim -> "Unavailable"
                  deal.isMysteryUnannounced -> "View Info"
                  isTempFree -> "Claim Free"
                  freeType == OfferFreeType.PERMANENTLY_FREE_OR_F2P ||
                    freeType == OfferFreeType.DEMO_OR_TRIAL -> "Open Store"
                  else -> stringResource(R.string.action_claim_deal)
                },
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
      }
    }
  }
}

@Composable
fun StoreTagChip(
  store: StoreId,
  colors: com.discounthunter.android.ui.theme.StoreBadgeColors,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(8.dp),
    color = colors.container,
    border = BorderStroke(1.dp, colors.border),
  ) {
    Text(
      text = store.shortName,
      style = MaterialTheme.typography.labelMedium,
      color = colors.content,
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Composable
fun StatusPill(
  text: String,
  containerColor: Color,
  contentColor: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(8.dp),
    color = containerColor,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
      color = contentColor,
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Composable
fun CoverPlaceholder(title: String, modifier: Modifier = Modifier) {
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.linearGradient(
            listOf(
              MaterialTheme.colorScheme.surfaceContainerHigh,
              MaterialTheme.colorScheme.surfaceContainerHighest,
            )
          )
        ),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(16.dp),
    ) {
      Icon(
        imageVector = Icons.Filled.VideogameAsset,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier.size(34.dp),
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
