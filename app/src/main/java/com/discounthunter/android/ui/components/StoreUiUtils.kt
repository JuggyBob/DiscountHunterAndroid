package com.discounthunter.android.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.discounthunter.android.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun openExternalUrl(context: Context, url: String?): Boolean {
  if (url.isNullOrBlank()) return false
  return try {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
    true
  } catch (_: Exception) {
    Toast.makeText(context, context.getString(R.string.error_no_browser), Toast.LENGTH_SHORT).show()
    false
  }
}

fun formatLastUpdated(epochMs: Long): String {
  val zone = ZoneId.systemDefault()
  val dt = Instant.ofEpochMilli(epochMs).atZone(zone)
  val formatter = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.getDefault())
  return dt.format(formatter)
}

fun formatLocalOfferWindow(startMs: Long?, endMs: Long?): String? {
  if (startMs == null && endMs == null) return null
  val zone = ZoneId.systemDefault()
  val fmt = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.getDefault())
  val startStr = startMs?.let { Instant.ofEpochMilli(it).atZone(zone).format(fmt) }
  val endStr = endMs?.let { Instant.ofEpochMilli(it).atZone(zone).format(fmt) }
  return when {
    startStr != null && endStr != null -> "$startStr – $endStr"
    startStr != null -> "Starts $startStr"
    else -> "Ends $endStr"
  }
}
