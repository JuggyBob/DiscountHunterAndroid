package com.discounthunter.android.data.remote.update

import com.discounthunter.android.data.remote.NetworkHelper
import com.discounthunter.android.domain.logic.AppUpdateCheckResult
import com.discounthunter.android.domain.logic.AppUpdateLogic
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

open class GitHubUpdateService(private val networkHelper: NetworkHelper) {

  open suspend fun checkLatestRelease(currentVersion: String): AppUpdateCheckResult =
    withContext(Dispatchers.IO) {
      if (!networkHelper.isNetworkAvailable()) {
        return@withContext AppUpdateCheckResult.Error(
          message = "No internet connection. Connect to check for updates.",
          isOffline = true,
        )
      }

      val latestResponse = executeGet(AppUpdateLogic.GITHUB_LATEST_RELEASE_API_URL, currentVersion)
      when (latestResponse) {
        is HttpFetch.Success ->
          AppUpdateLogic.parseLatestReleasePayload(latestResponse.body, currentVersion)

        is HttpFetch.NotFound -> {
          // /releases/latest returns 404 when no full non-prerelease release has been published yet.
          when (val listResponse = executeGet(AppUpdateLogic.GITHUB_RELEASES_LIST_API_URL, currentVersion)) {
            is HttpFetch.Success ->
              AppUpdateLogic.parseReleasesListPayload(listResponse.body, currentVersion)
            is HttpFetch.NotFound ->
              AppUpdateCheckResult.Error(
                "Could not find releases for ${AppUpdateLogic.GITHUB_REPO_OWNER}/${AppUpdateLogic.GITHUB_REPO_NAME}.",
              )
            is HttpFetch.RateLimited ->
              AppUpdateCheckResult.Error(listResponse.message, isRateLimited = true)
            is HttpFetch.Offline ->
              AppUpdateCheckResult.Error(listResponse.message, isOffline = true)
            is HttpFetch.Failure ->
              AppUpdateCheckResult.Error(listResponse.message)
          }
        }

        is HttpFetch.RateLimited ->
          AppUpdateCheckResult.Error(latestResponse.message, isRateLimited = true)

        is HttpFetch.Offline ->
          AppUpdateCheckResult.Error(latestResponse.message, isOffline = true)

        is HttpFetch.Failure ->
          AppUpdateCheckResult.Error(latestResponse.message)
      }
    }

  private fun executeGet(url: String, currentVersion: String): HttpFetch {
    val request =
      Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "DiscountHunter-Android/$currentVersion")
        .get()
        .build()

    return try {
      networkHelper.client.newCall(request).execute().use { response ->
        val code = response.code
        when {
          response.isSuccessful -> {
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) {
              HttpFetch.Failure("GitHub returned an empty update response.")
            } else {
              HttpFetch.Success(body)
            }
          }
          code == 404 -> HttpFetch.NotFound
          code == 403 || code == 429 ->
            HttpFetch.RateLimited(
              "GitHub API rate limit reached (HTTP $code). Try again shortly or open Releases in your browser.",
            )
          else -> HttpFetch.Failure("GitHub returned HTTP $code while checking for updates.")
        }
      }
    } catch (e: IOException) {
      if (!networkHelper.isNetworkAvailable()) {
        HttpFetch.Offline("No internet connection.")
      } else {
        HttpFetch.Failure("Update check failed: ${e.localizedMessage ?: "Network timeout"}")
      }
    } catch (e: Exception) {
      HttpFetch.Failure("Update check error: ${e.localizedMessage ?: "Unexpected error"}")
    }
  }

  private sealed interface HttpFetch {
    data class Success(val body: String) : HttpFetch
    data object NotFound : HttpFetch
    data class RateLimited(val message: String) : HttpFetch
    data class Offline(val message: String) : HttpFetch
    data class Failure(val message: String) : HttpFetch
  }
}
