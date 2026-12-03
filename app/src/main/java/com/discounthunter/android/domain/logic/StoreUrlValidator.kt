package com.discounthunter.android.domain.logic

import com.discounthunter.android.domain.model.StoreId
import java.net.URI

/**
 * Validates that outbound store links point to real game, package, or bundle pages
 * and never silently redirect to a generic storefront homepage.
 */
object StoreUrlValidator {
  private val steamProductRegex = Regex("""^/(app|sub|bundle)/\d+(/.*)?$""", RegexOption.IGNORE_CASE)
  private val epicProductRegex =
    Regex("""^/(?:[a-z]{2}(?:-[a-zA-Z]{2,4})?/)?(?:p|bundles)/[^/]+(/.*)?$""", RegexOption.IGNORE_CASE)
  private val epicFreeGamesRegex =
    Regex("""^/(?:[a-z]{2}(?:-[a-zA-Z]{2,4})?/)?free-games/?$""", RegexOption.IGNORE_CASE)
  private val gogGameRegex =
    Regex("""^/(?:[a-z]{2}(?:-[a-zA-Z]{2,4})?/)?game/[^/]+(/.*)?$""", RegexOption.IGNORE_CASE)

  fun sanitizeVerifiedUrl(
    store: StoreId,
    rawUrl: String?,
    isMysteryUnannounced: Boolean = false,
  ): String? {
    if (rawUrl.isNullOrBlank()) return null
    val trimmed = rawUrl.trim().replace("http://", "https://")
    if (!trimmed.startsWith("https://", ignoreCase = true)) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    val path = uri.path?.takeIf { it.isNotBlank() } ?: return null

    return when (store) {
      StoreId.STEAM -> {
        if (host != "store.steampowered.com" && host != "steampowered.com") return null
        if (!steamProductRegex.matches(path)) return null
        trimmed
      }
      StoreId.EPIC -> {
        if (host != "store.epicgames.com" && host != "www.epicgames.com") return null
        if (isMysteryUnannounced && epicFreeGamesRegex.matches(path)) return trimmed
        if (!epicProductRegex.matches(path)) return null
        val slug = path.trimEnd('/').substringAfterLast('/').lowercase()
        if (slug.isBlank() || slug == "null" || slug == "home" || slug == "[]" || slug == "free-games") {
          return null
        }
        trimmed
      }
      StoreId.GOG -> {
        if (host != "www.gog.com" && host != "gog.com") return null
        if (!gogGameRegex.matches(path)) return null
        val slug = path.trimEnd('/').substringAfterLast('/').lowercase()
        if (slug.isBlank() || slug == "null") return null
        trimmed
      }
    }
  }
}
