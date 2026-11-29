package com.discounthunter.android.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.discounthunter.android.R

/**
 * A plain warning that alerts will be late until exact alarms are allowed (API 31+).
 *
 * The app cannot grant this permission itself — the user has to make the decision in system
 * settings — so the warning says what happens and offers the one action that fixes it. It hides
 * itself when alerts are off or the permission is already granted, which lets a caller place it
 * unconditionally in a settings column.
 *
 * @param enabled whether deal alerts are switched on.
 * @param exactAlarmsAllowed whether the platform currently permits exact alarms.
 * @param onAllow opens the system exact-alarm settings. The caller owns the launcher so it can
 *   re-read the permission on return and re-arm the alarm when the user grants it.
 */
@Composable
fun ExactAlarmWarning(
    enabled: Boolean,
    exactAlarmsAllowed: Boolean,
    onAllow: () -> Unit,
) {
    if (!enabled || exactAlarmsAllowed) return
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = stringResource(R.string.settings_alerts_exact_alarm_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onAllow,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Text(stringResource(R.string.settings_alerts_exact_alarm_button))
            }
        }
    }
}
