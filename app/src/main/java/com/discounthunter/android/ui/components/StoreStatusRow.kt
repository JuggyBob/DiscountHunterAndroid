package com.discounthunter.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.discounthunter.android.domain.model.StoreId
import com.discounthunter.android.domain.model.StoreSyncStatus
import com.discounthunter.android.ui.theme.LocalStorePalette

@Composable
fun StoreStatusRow(
  storeStatuses: Map<StoreId, StoreSyncStatus>,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalStorePalette.current
  Row(
    modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    for (store in StoreId.entries) {
      val status = storeStatuses[store] ?: StoreSyncStatus.Idle
      val storeColors = palette.forStore(store)

      val (icon, label, isProblem) =
        when (status) {
          StoreSyncStatus.Idle -> Triple(Icons.Filled.HourglassTop, "${store.shortName}: Ready", false)
          StoreSyncStatus.Loading -> Triple(Icons.Filled.HourglassTop, "${store.shortName}: Syncing…", false)
          is StoreSyncStatus.Loaded ->
            Triple(Icons.Filled.CheckCircle, "${store.shortName}: ${status.offerCount}", false)
          is StoreSyncStatus.Partial ->
            Triple(Icons.Filled.WarningAmber, "${store.shortName}: ${status.offerCount} (Partial)", true)
          is StoreSyncStatus.Stale ->
            Triple(Icons.Filled.History, "${store.shortName}: Cached (${status.offerCount})", true)
          is StoreSyncStatus.Offline -> Triple(Icons.Filled.CloudOff, "${store.shortName}: Offline", true)
          is StoreSyncStatus.RateLimited ->
            Triple(Icons.Filled.ErrorOutline, "${store.shortName}: Rate limit", true)
          is StoreSyncStatus.Error ->
            Triple(Icons.Filled.ErrorOutline, "${store.shortName}: Error (Retry)", true)
        }

      Surface(
        shape = RoundedCornerShape(10.dp),
        color =
          if (isProblem) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
          else storeColors.container.copy(alpha = 0.65f),
        border =
          BorderStroke(
            1.dp,
            if (isProblem) MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
            else storeColors.border.copy(alpha = 0.7f),
          ),
        modifier =
          Modifier.then(
            if (isProblem) Modifier.clickable(onClick = onRetry) else Modifier
          ),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint =
              if (isProblem) MaterialTheme.colorScheme.onErrorContainer
              else storeColors.content,
            modifier = Modifier.size(14.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            softWrap = false,
            color =
              if (isProblem) MaterialTheme.colorScheme.onErrorContainer
              else storeColors.content,
          )
          if (isProblem) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
              imageVector = Icons.Filled.Refresh,
              contentDescription = "Retry ${store.displayName}",
              tint = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.size(13.dp),
            )
          }
        }
      }
    }
  }
}
