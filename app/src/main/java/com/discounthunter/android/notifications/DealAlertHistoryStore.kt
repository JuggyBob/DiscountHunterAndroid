package com.discounthunter.android.notifications

import android.content.Context
import org.json.JSONArray

/**
 * Bounded deduplication store for deal & giveaway notifications so the same offer window
 * does not repeatedly alert the user across background WorkManager cycles.
 */
class DealAlertHistoryStore(context: Context) {

  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun getSeenKeys(): Set<String> {
    val raw = prefs.getString(KEY_SENT_ALERTS, null) ?: return emptySet()
    return runCatching {
      val arr = JSONArray(raw)
      buildSet {
        for (i in 0 until arr.length()) {
          val v = arr.optString(i)
          if (v.isNotBlank()) add(v)
        }
      }
    }.getOrDefault(emptySet())
  }

  fun markKeysSent(newKeys: Collection<String>) {
    if (newKeys.isEmpty()) return
    val ordered = mutableListOf<String>()
    val existingRaw = prefs.getString(KEY_SENT_ALERTS, null)
    if (!existingRaw.isNullOrBlank()) {
      runCatching {
        val arr = JSONArray(existingRaw)
        for (i in 0 until arr.length()) {
          val v = arr.optString(i)
          if (v.isNotBlank()) ordered += v
        }
      }
    }
    for (key in newKeys) {
      if (key.isNotBlank() && key !in ordered) {
        ordered += key
      }
    }
    val trimmed =
      if (ordered.size > MAX_STORED_KEYS) {
        ordered.takeLast(MAX_STORED_KEYS)
      } else {
        ordered
      }
    val out = JSONArray()
    trimmed.forEach { out.put(it) }
    prefs.edit().putString(KEY_SENT_ALERTS, out.toString()).apply()
  }

  companion object {
    private const val PREFS_NAME = "discount_hunter_deal_alert_history"
    private const val KEY_SENT_ALERTS = "sent_alert_keys"
    private const val MAX_STORED_KEYS = 300
  }
}
