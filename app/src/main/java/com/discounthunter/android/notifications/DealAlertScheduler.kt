package com.discounthunter.android.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object DealAlertScheduler {

  private const val UNIQUE_WORK_NAME = "discount_hunter_deal_alerts_periodic"

  fun syncSchedule(context: Context, enabled: Boolean) {
    val workManager = WorkManager.getInstance(context.applicationContext)
    if (!enabled) {
      workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
      return
    }

    val constraints =
      Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    val request =
      PeriodicWorkRequestBuilder<DealAlertWorker>(6, TimeUnit.HOURS)
        .setConstraints(constraints)
        .build()

    workManager.enqueueUniquePeriodicWork(
      UNIQUE_WORK_NAME,
      ExistingPeriodicWorkPolicy.UPDATE,
      request,
    )
  }
}
