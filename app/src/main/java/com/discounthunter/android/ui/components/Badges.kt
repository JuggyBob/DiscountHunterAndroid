package com.discounthunter.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.discounthunter.android.R
import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.FxRates
import com.discounthunter.android.core.model.PriceFormat
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.ui.theme.LocalExtraColors
import com.discounthunter.android.ui.theme.isDarkTheme
import com.discounthunter.android.ui.theme.storePalette

/** A small rounded label. The app's main way of tagging a card at a glance. */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    emphasised: Boolean = false,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (emphasised) MaterialTheme.colorScheme.primary else container)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (emphasised) MaterialTheme.colorScheme.onPrimary else content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The store badge, coloured with the storefront's own brand palette. */
@Composable
fun StoreBadge(
    store: StoreId,
    modifier: Modifier = Modifier,
    short: Boolean = false,
) {
    val palette = storePalette(store, isDarkTheme)
    Pill(
        text = if (short) store.shortName else store.displayName,
        modifier = modifier,
        container = palette.container,
        content = palette.content,
    )
}

/**
 * The discount badge — the single most-scanned element on a deal card.
 *
 * Free games read `FREE` rather than `-100%`, because "free" is the actual fact and it is easier
 * to act on at a glance.
 */
@Composable
fun DiscountBadge(
    deal: Deal,
    modifier: Modifier = Modifier,
) {
    if (deal.isFree) {
        Pill(
            text = "FREE",
            modifier = modifier,
            container = MaterialTheme.colorScheme.primary,
            content = MaterialTheme.colorScheme.onPrimary,
            emphasised = true,
        )
    } else {
        Pill(
            text = deal.savingsLabel,
            modifier = modifier,
            container = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            content = MaterialTheme.colorScheme.primary,
        )
    }
}

/** A "scheduled / upcoming" marker for Epic giveaways that have not started yet. */
@Composable
fun UpcomingBadge(modifier: Modifier = Modifier) {
    Pill(
        text = "UPCOMING",
        modifier = modifier,
        container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f),
        content = MaterialTheme.colorScheme.tertiary,
    )
}

/** A "saved" marker, shown on any card whose game is on the wishlist. */
@Composable
fun WishlistBadge(modifier: Modifier = Modifier) {
    Pill(
        text = "SAVED",
        modifier = modifier,
        container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f),
        content = MaterialTheme.colorScheme.secondary,
    )
}

/**
 * The price line: sale price, with the original struck through beside it when it is meaningfully
 * higher. The original price is hidden for free games, where there is nothing to compare against.
 */
@Composable
fun PriceLine(
    salePrice: Double,
    originalPrice: Double,
    currencySymbol: String,
    isFree: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    /**
     * The currency the store actually quoted these prices in, when it said.
     *
     * Blank means the store did not report a code; it is never replaced with [chosenCode].
     */
    currencyCode: String = "",
    /** Rates are no longer used; kept so existing call sites compile. */
    fx: FxRates? = null,
    /** The user's chosen region, as an ISO code. Never substituted for [currencyCode]. */
    chosenCode: String = "USD",
    /** True when the caller knows no price was quoted. */
    unavailable: Boolean = false,
) {
    val muted = LocalExtraColors.current.mutedPrice
    val priceUnknown = unavailable || !PriceFormat.isKnownPrice(salePrice)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = if (priceUnknown) {
                stringResource(R.string.price_unavailable)
            } else {
                PriceFormat.priceWith(salePrice, chosenCode, currencyCode, fx)
            },
            modifier = Modifier.alignByBaseline(),
            style = if (compact) {
                MaterialTheme.typography.titleSmall
            } else {
                MaterialTheme.typography.titleMedium
            },
            color = if (isFree) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        if (!priceUnknown && !isFree && originalPrice > salePrice + Deal.PRICE_EPSILON) {
            Text(
                text = PriceFormat.priceWith(originalPrice, chosenCode, currencyCode, fx),
                modifier = Modifier.alignByBaseline(),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                textDecoration = TextDecoration.LineThrough,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * A compact "best price" line used on search results and wishlist rows.
 *
 * [storeName] is nullable because the wishlist row already shows the store it was saved from as a
 * badge directly above this line. Printing the store again is only informative when the best deal
 * came from somewhere *else*, so the caller passes null to suppress the duplicate.
 */
@Composable
fun BestPriceLabel(
    price: Double,
    storeName: String? = null,
    currencySymbol: String,
    isFree: Boolean,
    modifier: Modifier = Modifier,
    /** The currency the store actually quoted [price] in; blank means it did not say. */
    currencyCode: String? = null,
    /** The user's chosen region, as an ISO code. Never used to relabel a foreign amount. */
    chosenCode: String = "USD",
    fx: FxRates? = null,
    /** True when no store quoted a usable price. */
    unavailable: Boolean = false,
) {
    val priceUnknown = unavailable || !PriceFormat.isKnownPrice(price)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = when {
                priceUnknown -> stringResource(R.string.best_price_unavailable)
                isFree -> "Best: FREE"
                else -> "Best: " + PriceFormat.priceWith(
                    price, chosenCode, currencyCode.orEmpty(), fx,
                )
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        if (!storeName.isNullOrBlank()) {
            Text(
                text = " · $storeName",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A thin circular progress ring used on a card that is still loading. */
@Composable
fun InlineSpinner(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 16.dp) {
    androidx.compose.material3.CircularProgressIndicator(
        modifier = modifier.size(size),
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.primary,
    )
}

