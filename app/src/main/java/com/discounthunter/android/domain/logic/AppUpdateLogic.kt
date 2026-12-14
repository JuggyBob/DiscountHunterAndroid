package com.discounthunter.android.domain.logic

import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

data class AppUpdateRelease(
  val tagName: String,
  val normalizedVersion: String,
  val releaseName: String,
  val changelog: String,
  val publishedDateFormatted: String?,
  val htmlUrl: String,
  val apkDownloadUrl: String?,
  val apkFileName: String?,
  val apkSizeBytes: Long?,
) {
  val hasDirectApk: Boolean
    get() = apkDownloadUrl != null

  val installTargetUrl: String
    get() = apkDownloadUrl ?: htmlUrl
}

sealed interface AppUpdateCheckResult {
  data class UpdateAvailable(
    val release: AppUpdateRelease,
    val currentVersion: String,
  ) : AppUpdateCheckResult

  data class UpToDate(
    val currentVersion: String,
    val latestTag: String? = null,
    val note: String? = null,
  ) : AppUpdateCheckResult

  data class Error(
    val message: String,
    val isRateLimited: Boolean = false,
    val isOffline: Boolean = false,
  ) : AppUpdateCheckResult
}

object AppUpdateLogic {
  const val GITHUB_REPO_OWNER = "JuggyBob"
  const val GITHUB_REPO_NAME = "DiscountHunterAndroid"
  const val GITHUB_REPO_URL = "https://github.com/$GITHUB_REPO_OWNER/$GITHUB_REPO_NAME"
  const val GITHUB_RELEASES_URL = "$GITHUB_REPO_URL/releases"
  const val GITHUB_LATEST_RELEASE_API_URL =
    "https://api.github.com/repos/$GITHUB_REPO_OWNER/$GITHUB_REPO_NAME/releases/latest"
  const val GITHUB_RELEASES_LIST_API_URL =
    "https://api.github.com/repos/$GITHUB_REPO_OWNER/$GITHUB_REPO_NAME/releases?per_page=10"

  private data class ParsedSemVer(
    val core: List<Int>,
    val preRelease: List<String>,
  )

  fun normalizeVersion(raw: String): String {
    val trimmed = raw.trim()
    return trimmed
      .removePrefix("release-")
      .removePrefix("RELEASE-")
      .removePrefix("ver-")
      .removePrefix("VER-")
      .trimStart('v', 'V')
      .trim()
  }

  private fun parseSemVer(raw: String): ParsedSemVer? {
    val normalized = normalizeVersion(raw).substringBefore('+')
    if (normalized.isBlank()) return null

    val dashIdx = normalized.indexOf('-')
    val corePart = if (dashIdx >= 0) normalized.substring(0, dashIdx) else normalized
    val prePart =
      if (dashIdx >= 0 && dashIdx + 1 < normalized.length) {
        normalized.substring(dashIdx + 1)
      } else {
        ""
      }

    val coreSegments =
      corePart
        .split('.')
        .mapNotNull { seg ->
          val digits = seg.takeWhile(Char::isDigit)
          digits.toIntOrNull()
        }
    if (coreSegments.isEmpty()) return null

    val preSegments =
      prePart
        .split('.', '-')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    return ParsedSemVer(core = coreSegments, preRelease = preSegments)
  }

  fun compareVersions(remoteRaw: String, currentRaw: String): Int {
    val remote = parseSemVer(remoteRaw)
    val current = parseSemVer(currentRaw)
    if (remote == null || current == null) {
      return normalizeVersion(remoteRaw).compareTo(normalizeVersion(currentRaw), ignoreCase = true)
    }

    val maxCoreLen = maxOf(remote.core.size, current.core.size)
    for (i in 0 until maxCoreLen) {
      val rVal = remote.core.getOrElse(i) { 0 }
      val cVal = current.core.getOrElse(i) { 0 }
      if (rVal != cVal) return rVal.compareTo(cVal)
    }

    // Core parts equal: stable version (no prerelease) is newer than any prerelease
    if (remote.preRelease.isEmpty() && current.preRelease.isEmpty()) return 0
    if (remote.preRelease.isEmpty()) return 1
    if (current.preRelease.isEmpty()) return -1

    val maxPreLen = maxOf(remote.preRelease.size, current.preRelease.size)
    for (i in 0 until maxPreLen) {
      val rTok = remote.preRelease.getOrNull(i) ?: return -1
      val cTok = current.preRelease.getOrNull(i) ?: return 1
      val rNum = rTok.toIntOrNull()
      val cNum = cTok.toIntOrNull()
      val cmp =
        when {
          rNum != null && cNum != null -> rNum.compareTo(cNum)
          rNum != null -> -1 // Numeric identifiers always have lower precedence than non-numeric
          cNum != null -> 1
          else -> rTok.compareTo(cTok, ignoreCase = true)
        }
      if (cmp != 0) return cmp
    }
    return 0
  }

  fun isNewerVersion(remoteRaw: String, currentRaw: String): Boolean {
    return compareVersions(remoteRaw, currentRaw) > 0
  }

  fun isVersionIgnored(release: AppUpdateRelease, ignoredVersion: String?): Boolean {
    val ignored = ignoredVersion?.takeIf { it.isNotBlank() } ?: return false
    val normIgnored = normalizeVersion(ignored)
    val normRelease = normalizeVersion(release.normalizedVersion)
    if (normIgnored.equals(normRelease, ignoreCase = true)) return true
    return compareVersions(normRelease, normIgnored) == 0 && parseSemVer(normRelease) != null
  }

  fun sanitizeGitHubUrl(rawUrl: String?): String? {
    if (rawUrl.isNullOrBlank()) return null
    val trimmed = rawUrl.trim()
    if (!trimmed.startsWith("https://", ignoreCase = true)) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    val host = uri.host?.lowercase(Locale.US) ?: return null
    val isTrustedHost =
      host == "github.com" ||
        host.endsWith(".github.com") ||
        host == "githubusercontent.com" ||
        host.endsWith(".githubusercontent.com")
    return if (isTrustedHost) trimmed else null
  }

  fun formatReleaseChangelog(rawBody: String?): String {
    if (rawBody.isNullOrBlank()) {
      return "No release notes were provided for this version."
    }
    val lines =
      rawBody
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .lines()
        .map { line ->
          var cleaned = line.trim()
          cleaned = cleaned.replace(Regex("""^#{1,6}\s*"""), "")
          cleaned = cleaned.replace(Regex("""^[-*+]\s+"""), "• ")
          cleaned = cleaned.replace(Regex("""!\[([^]]*)]\([^)]+\)"""), "$1")
          cleaned = cleaned.replace(Regex("""\[([^]]+)]\(([^)]+)\)"""), "$1")
          cleaned = cleaned.replace("**", "").replace("__", "").replace("`", "")
          cleaned.trim()
        }

    val normalized =
      lines
        .joinToString("\n")
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()

    return normalized.ifBlank { "No release notes were provided for this version." }
  }

  fun formatPublishedDate(rawIsoTimestamp: String?): String? {
    if (rawIsoTimestamp.isNullOrBlank()) return null
    return runCatching {
      val instant = Instant.parse(rawIsoTimestamp.trim())
      val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
      instant.atZone(ZoneId.systemDefault()).format(formatter)
    }.getOrNull()
  }

  fun formatFileSize(bytes: Long?): String? {
    val size = bytes?.takeIf { it > 0L } ?: return null
    val mb = size / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
      String.format(Locale.US, "%.1f MB", mb)
    } else {
      val kb = (size / 1024.0).coerceAtLeast(1.0)
      String.format(Locale.US, "%.0f KB", kb)
    }
  }

  fun parseLatestReleasePayload(
    rawJson: String,
    currentVersion: String,
  ): AppUpdateCheckResult {
    val obj =
      runCatching { JSONObject(rawJson) }.getOrNull()
        ?: return AppUpdateCheckResult.Error("Received invalid update response from GitHub.")
    return parseReleaseJsonObject(obj, currentVersion)
  }

  fun parseReleasesListPayload(
    rawJson: String,
    currentVersion: String,
  ): AppUpdateCheckResult {
    val array =
      runCatching { JSONArray(rawJson) }.getOrNull()
        ?: return AppUpdateCheckResult.Error("Received invalid releases list from GitHub.")
    if (array.length() == 0) {
      return AppUpdateCheckResult.UpToDate(
        currentVersion = currentVersion,
        note = "No GitHub releases have been published yet.",
      )
    }
    for (i in 0 until array.length()) {
      val obj = array.optJSONObject(i) ?: continue
      if (obj.optBoolean("draft", false)) continue
      if (obj.optBoolean("prerelease", false)) continue
      return parseReleaseJsonObject(obj, currentVersion)
    }
    return AppUpdateCheckResult.UpToDate(
      currentVersion = currentVersion,
      note = "Only pre-release or draft builds are currently on GitHub.",
    )
  }

  fun parseReleaseJsonObject(
    obj: JSONObject,
    currentVersion: String,
  ): AppUpdateCheckResult {
    if (obj.optBoolean("draft", false)) {
      return AppUpdateCheckResult.UpToDate(
        currentVersion = currentVersion,
        note = "No public release is available yet.",
      )
    }
    val tagName = obj.optString("tag_name", "").trim()
    if (tagName.isBlank()) {
      return AppUpdateCheckResult.Error("GitHub release metadata did not contain a version tag.")
    }

    val normalizedRemote = normalizeVersion(tagName).ifBlank { tagName }
    val releaseName = obj.optString("name", "").trim().ifBlank { tagName }
    val changelog = formatReleaseChangelog(obj.optString("body", ""))
    val publishedDate = formatPublishedDate(obj.optString("published_at", ""))
    val htmlUrl = sanitizeGitHubUrl(obj.optString("html_url", "")) ?: GITHUB_RELEASES_URL

    val assets = obj.optJSONArray("assets")
    val apkAsset = selectBestApkAsset(assets)

    val release =
      AppUpdateRelease(
        tagName = tagName,
        normalizedVersion = normalizedRemote,
        releaseName = releaseName,
        changelog = changelog,
        publishedDateFormatted = publishedDate,
        htmlUrl = htmlUrl,
        apkDownloadUrl = apkAsset?.first,
        apkFileName = apkAsset?.second,
        apkSizeBytes = apkAsset?.third,
      )

    return if (isNewerVersion(normalizedRemote, currentVersion)) {
      AppUpdateCheckResult.UpdateAvailable(release = release, currentVersion = currentVersion)
    } else {
      AppUpdateCheckResult.UpToDate(
        currentVersion = currentVersion,
        latestTag = tagName,
      )
    }
  }

  private fun selectBestApkAsset(assets: JSONArray?): Triple<String, String, Long?>? {
    if (assets == null || assets.length() == 0) return null
    val candidates = mutableListOf<Triple<String, String, Long?>>()
    for (i in 0 until assets.length()) {
      val item = assets.optJSONObject(i) ?: continue
      val state = item.optString("state", "uploaded")
      if (state.isNotBlank() && !state.equals("uploaded", ignoreCase = true)) continue
      val name = item.optString("name", "").trim()
      if (!name.endsWith(".apk", ignoreCase = true)) continue
      val url = sanitizeGitHubUrl(item.optString("browser_download_url", "")) ?: continue
      val size = item.optLong("size", -1L).takeIf { it > 0L }
      candidates += Triple(url, name, size)
    }
    if (candidates.isEmpty()) return null
    // Prefer release / universal APKs over debug APKs when multiple assets exist
    return candidates.firstOrNull {
      val lower = it.second.lowercase(Locale.US)
      lower.contains("release") && !lower.contains("debug")
    }
      ?: candidates.firstOrNull { !it.second.lowercase(Locale.US).contains("debug") }
      ?: candidates.first()
  }
}
