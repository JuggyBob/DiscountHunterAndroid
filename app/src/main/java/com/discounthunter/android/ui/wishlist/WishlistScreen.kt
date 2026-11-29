package com.discounthunter.android.ui.wishlist

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.discounthunter.android.R
import com.discounthunter.android.core.model.Deal
import com.discounthunter.android.core.model.GameReference
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.ui.components.ArtworkShape
import com.discounthunter.android.ui.components.BestPriceLabel
import com.discounthunter.android.ui.components.EmptyState
import com.discounthunter.android.ui.components.NetworkArtwork
import com.discounthunter.android.ui.components.Pill
import com.discounthunter.android.ui.components.StoreBadge
import com.discounthunter.android.ui.theme.Motion
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * The wishlist.
 *
 * Each row cross-references the live feed: anything currently discounted is badged and shows its
 * best price. The "Get deal" action always prefers the live offer over the stored store page,
 * matching what the user sees on the front page.
 *
 * ## Why removals are animated here and not in the repository
 *
 * Both this screen and the repository know when an entry goes away, but only the screen knows when
 * the user is looking. A removal that is applied the instant the star is tapped makes the next row
 * jump up under the finger before anything has visibly happened, so the screen holds the row on
 * screen, plays the "poof", and only then tells the repository. See [PoofOut].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WishlistScreen(
    viewModel: WishlistViewModel,
    onOpenGame: (GameReference) -> Unit,
    onGetDeal: (Deal) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }

    // Rows currently playing their poof, each mapped to the entry as it was when the star was
    // tapped. A single `String?` made two taps inside the ~400 ms animation cancel each other: the
    // second replaced the first, whose removal then never ran. Now every row owns its own
    // animation, and the captured `addedAt` lets us tell a still-saved entry from a re-added one.
    val exiting = remember { mutableStateMapOf<String, WishlistEntry>() }
    // The whole list playing its poof after "clear all".
    var clearingAll by remember { mutableStateOf(false) }
    // No local scope: a navigate-away cancels `rememberCoroutineScope`, which used to cancel the
    // repository write mid-poof and restore the star. The ViewModel owns the removal write now.

    // The row being removed deliberately stays in the list: filtering it out here would take it out
    // of composition before `PoofOut` ever ran, and the animation would have nothing to animate.
    // It leaves the list when the repository drops it, which happens in `onFinished`.
    val rows = state.rows

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.wishlist_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = state.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (state.rows.isNotEmpty()) {
                        IconButton(onClick = { confirmClear = true }) {
                            Icon(
                                Icons.Outlined.DeleteSweep,
                                contentDescription = stringResource(R.string.wishlist_clear_all),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        if (state.isEmpty) {
            EmptyState(
                title = "Nothing saved yet",
                message = "Tap the star on any game to follow it. Saved games float to the top of " +
                    "the Deals tab, and this page tells you the moment one goes on sale.",
                icon = Icons.Outlined.StarOutline,
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }

        // Clearing everything is the same gesture applied to the whole list: swell, beat, collapse.
        // The repository is only told to clear once the animation has finished, so the empty state
        // replaces an already-collapsed list rather than cutting straight to it.
        val pop = remember { Animatable(1f) }
        LaunchedEffect(clearingAll) {
            if (!clearingAll) return@LaunchedEffect
            pop.snapTo(1f)
            pop.animateTo(1.05f, tween(130, easing = Motion.Emphasised))
            delay(70)
            pop.animateTo(0f, tween(260, easing = Motion.Accelerate))
            viewModel.clearAll()
            clearingAll = false
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .graphicsLayer {
                    val p = pop.value
                    scaleX = p
                    scaleY = p
                    alpha = (p * 1.4f).coerceIn(0f, 1f)
                },
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items = rows, key = { rowKey(it) }) { row ->
                val key = rowKey(row)
                val tapped = exiting[key]
                val isExiting = tapped != null &&
                    tapped.key == row.entry.key &&
                    tapped.addedAt == row.entry.addedAt

                PoofOut(
                    visible = !isExiting,
                    onFinished = {
                        // Only now is the row allowed to actually leave. Removing it the instant
                        // the star was tapped made the next row jump up under the finger before
                        // anything had visibly happened — the animation had nothing to animate.
                        val entry = tapped
                        if (entry == null || !isExiting) return@PoofOut

                        // The game may have been re-added while the animation played. Comparing the
                        // captured addedAt (and key) prevents deleting that fresh row instead.
                        val current = state.rows.firstOrNull { rowKey(it) == key }
                        if (current != null &&
                            current.entry.key == entry.key &&
                            current.entry.addedAt == entry.addedAt
                        ) {
                            // Fire-and-forget: the ViewModel starts a non-cancellable write in its
                            // own scope, so leaving this screen can no longer lose the removal.
                            viewModel.removeAfterPoof(entry)
                            // Clear the marker as soon as the animation is over, not after the
                            // write: a re-add with the same key must be visible immediately.
                            exiting.remove(key)
                        } else {
                            exiting.remove(key)
                        }
                    },
                ) {
                    WishlistRowCard(
                        // `animateItem` moves rows that change position, which is what makes a
                        // newly starred game rise to the top rather than teleport there.
                        modifier = Modifier.fillMaxWidth().animateItem(),
                        row = row,
                        currencySymbol = state.currencySymbol,
                        currencyCode = state.currencyCode,
                        fx = state.fxRates,
                        onOpenDetails = { row.reference?.let(onOpenGame) },
                        onGetDeal = {
                            // The feed offer wins unchanged (saved-store first). With only a
                            // detail quote, follow the quote's store/URL — otherwise a GOG price
                            // would open the Steam page the game was originally saved from.
                            val target = row.dealToOpen
                            if (target != null) {
                                onGetDeal(target)
                            } else {
                                row.reference?.let(onOpenGame)
                            }
                        },
                        // Records the row *and* the exact entry being removed; see `onFinished`.
                        onRemove = { exiting[key] = row.entry },
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear the wishlist?") },
            text = { Text("All ${state.rows.size} saved games will be removed from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        // Play the poof, then clear — see `clearingAll` above.
                        clearingAll = true
                        confirmClear = false
                    },
                ) { Text("Clear all") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            },
        )
    }
}

/** The stable key of a row, used both by the lazy list and by the removal animation. */
private fun rowKey(row: WishlistRow): String = row.entry.key.ifBlank { row.entry.titleKey }

private val addedDaysRegex = Regex("^Added (\\d+) days? ago$")
private val addedMonthsRegex = Regex("^Added (\\d+) months? ago$")

/**
 * Localise the English label produced by `WishlistViewModel.addedLabel` without editing that owner.
 * The view model still hands us a plain string, so the only safe approach is to recognise its four
 * known shapes and swap in the resource text; a fallback date we do not recognise is passed through
 * untouched rather than guessed at.
 */
internal fun localiseAddedLabel(
    addedLabel: String,
    addedToday: String,
    addedYesterday: String,
    daysFmt: String,
    monthsFmt: String,
): String {
    if (addedLabel.isEmpty()) return ""
    if (addedLabel == "Added today") return addedToday
    if (addedLabel == "Added yesterday") return addedYesterday
    addedDaysRegex.matchEntire(addedLabel)?.let { match ->
        return String.format(Locale.ROOT, daysFmt, match.groupValues[1].toInt())
    }
    addedMonthsRegex.matchEntire(addedLabel)?.let { match ->
        return String.format(Locale.ROOT, monthsFmt, match.groupValues[1].toInt())
    }
    return addedLabel
}

/**
 * The neutral sale tag is local to this screen until a shared `not_on_sale` resource exists; the
 * row owns the tag, so no other screen needs this literal.
 */
internal const val NOT_ON_SALE_LABEL = "Not on sale"

/** Text of the wishlist row's sale tag. Pure so it can be unit-tested without Compose. */
internal fun saleTagLabel(isOnSale: Boolean): String = if (isOnSale) "ON SALE" else NOT_ON_SALE_LABEL

/**
 * Holds a row on screen while it plays its "poof", then lets the caller remove it.
 *
 * The shape is deliberate: a small swell, a beat, then a collapse to nothing. Collapsing straight
 * away reads as a glitch, and swelling without ever shrinking reads as a stuck press. The beat of
 * nothing is what makes the swell register as an event rather than the first half of a bounce.
 */
@Composable
private fun PoofOut(visible: Boolean, onFinished: () -> Unit, content: @Composable () -> Unit) {
    val progress = remember { Animatable(1f) }

    LaunchedEffect(visible) {
        if (visible) {
            // A cancelled/re-added row must never stay stuck at zero opacity.
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(1f)
        progress.animateTo(1.06f, tween(110, easing = Motion.Emphasised))
        delay(60)
        progress.animateTo(0f, tween(220, easing = Motion.Accelerate))
        onFinished()
    }

    Box(
        modifier = Modifier.graphicsLayer {
            val p = progress.value
            scaleX = p
            scaleY = p
            // Fades a little faster than it shrinks, so the row dissolves as it collapses rather
            // than hanging around as a shrinking thumbnail.
            alpha = (p * 1.4f).coerceIn(0f, 1f)
        },
    ) { content() }
}

/**
 * One saved game in a true 50/50 split. The artwork fills the whole left half (16:9); the right
 * column gives every fact its own line — title, saved date, store/sale tags, best price, then the
 * two actions — so no two facts have to compete for a truncated line.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WishlistRowCard(
    row: WishlistRow,
    currencySymbol: String,
    currencyCode: String,
    fx: com.discounthunter.android.core.model.FxRates?,
    onOpenDetails: () -> Unit,
    onGetDeal: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onOpenDetails),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            NetworkArtwork(
                candidates = listOf(row.entry.thumbUrl),
                contentDescription = null,
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(16f / 9f),
                shape = ArtworkShape,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = row.entry.title.ifBlank { "Unknown title" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // The saved date is the only subtitle now: "On sale now" moved into the tag row.
                Text(
                    text = localiseAddedLabel(
                        addedLabel = row.addedLabel,
                        addedToday = stringResource(R.string.added_today),
                        addedYesterday = stringResource(R.string.added_yesterday),
                        daysFmt = stringResource(R.string.added_days_ago),
                        monthsFmt = stringResource(R.string.added_months_ago),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // The badge follows the live deal's store, so the tag and the price below it
                    // always describe the same shop.
                    StoreBadge(store = row.shownStore, short = true)
                    Pill(
                        text = saleTagLabel(row.isOnSale),
                        container = if (row.isOnSale) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        content = if (row.isOnSale) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                val live = row.liveDeal
                val quote = row.priceQuote
                BestPriceLabel(
                    price = quote?.price ?: 0.0,
                    storeName = null,
                    currencySymbol = currencySymbol,
                    isFree = quote?.isFree == true,
                    currencyCode = quote?.currencyCode,
                    chosenCode = currencyCode,
                    fx = fx,
                    // Always render the line. With no quote the placeholder keeps this row the
                    // same height instead of collapsing the moment a sale ends.
                    unavailable = quote == null,
                )
                // The star stays the remove action (with its poof), immediately LEFT of the deal
                // button in a right-aligned bottom row.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "Remove ${row.entry.title} from your wishlist",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    FilledTonalButton(
                        onClick = onGetDeal,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = if (live?.isFree == true) {
                                stringResource(R.string.claim_free)
                            } else {
                                stringResource(R.string.deal_get_deal)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}