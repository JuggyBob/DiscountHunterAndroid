package com.discounthunter.android.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.discounthunter.android.MainActivity
import com.discounthunter.android.R
import com.discounthunter.android.domain.logic.DealAlertCandidate

object DealNotificationHelper {

  const val CHANNEL_ID = "discount_hunter_deal_alerts"
  const val EXTRA_GAME_ID = "extra_notification_game_id"
  const val EXTRA_GAME_TITLE = "extra_notification_game_title"

  fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      val existing = manager.getNotificationChannel(CHANNEL_ID)
      if (existing == null) {
        val channel =
          NotificationChannel(
            CHANNEL_ID,
            "Deal and Giveaway Alerts",
            NotificationManager.IMPORTANCE_DEFAULT,
          ).apply {
            description =
              "Notifies when wishlisted games go on sale or paid games become temporarily free."
          }
        manager.createNotificationChannel(channel)
      }
    }
  }

  fun hasPostPermission(context: Context): Boolean {
    val runtimeGranted =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }
    return runtimeGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
  }

  @SuppressLint("MissingPermission")
  fun postAlert(context: Context, candidate: DealAlertCandidate): Boolean {
    if (!hasPostPermission(context)) return false
    ensureChannel(context)

    val launchIntent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_GAME_ID, candidate.gameId)
        putExtra(EXTRA_GAME_TITLE, candidate.gameTitle)
      }
    val requestCode = candidate.dedupeKey.hashCode()
    val pendingIntent =
      PendingIntent.getActivity(
        context,
        requestCode,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notification =
      NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification_deal)
        .setContentTitle(candidate.title)
        .setContentText(candidate.body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(candidate.body))
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)
        .build()

    NotificationManagerCompat.from(context).notify(requestCode, notification)
    return true
  }
}
