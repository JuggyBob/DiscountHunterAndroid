package com.discounthunter.android.update

import com.discounthunter.android.core.text.Json
import com.discounthunter.android.data.cache.CacheKeys
import com.discounthunter.android.data.cache.PayloadCache
import com.discounthunter.android.data.net.Outcome
import com.discounthunter.android.diagnostics.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads the official release metadata from GitHub.
 *
 * ## The repository is fixed, and that is deliberate
 *
 * The updater points at the project's own repository, named in [REPOSITORY]. It is not configured
 * at runtime and cannot be redirected, because a release check that could be pointed somewhere else
 * would be a way to serve an arbitrary "update" to a user. The value is asserted against the
 * repository the build came from in the tests, so a rename cannot silently leave the app checking
 * a repository that does not exist.
 *
 * ## No credentials
 *
 * The Releases API is public and unauthenticated for a public repository, and that is how this
 * calls it. A personal access token would work too, but embedding one in an application would put
 * it in every user's device, where it can be extracted. The requests are therefore rate limited
 * like any other anonymous client, which is why the result is cached.
 */
class GitHubReleaseService(
    private val network: com.discounthunter.android.data.net.HttpClient,
    private val cache: PayloadCache,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** A cached body together with the time this service fetched it. */
    private data class Cached(val storedAt: Long, val body: String)

    /**
     * Fetches the latest published stable release.
     *
     * [allowCache] is the difference between the two entry points: an automatic check may use a
     * fresh cached copy and skip the network, while a manual "Check for updates" must actually ask
     * GitHub. It does **not** disable the offline fallback — when the network fails, a stale copy is
     * still better than an error and still what the About screen should show.
     *
     * The cache is read with the long [FALLBACK_CACHE_TTL_MILLIS], not the 30-minute freshness TTL.
     * `PayloadCache.read` deletes an entry whose TTL has expired, so reading with the short TTL
     * would destroy the only copy available for a later offline fallback. Freshness is decided from
     * the timestamp stored *inside* the payload instead.
     */
    suspend fun latest(allowCache: Boolean = true): Outcome<ReleaseInfo> {
        val key = CacheKeys.githubLatestRelease(OWNER, REPOSITORY)
        val cached = cache.read(key, FALLBACK_CACHE_TTL_MILLIS)?.let(::unwrapCached)
        val fresh = cached != null &&
            cached.storedAt > 0L &&
            clock() - cached.storedAt <= CACHE_TTL_MILLIS

        if (allowCache && fresh) {
            val parsed = cached?.body?.let(::parse)
            if (parsed != null) return Outcome.Success(parsed)
        }

        return when (val result = network.getJson(API_URL)) {
            is Outcome.Failure -> {
                // A cached copy is better than an error, but it must be labelled as a cached copy.
                val fallback = cached?.body?.let(::parse)
                if (fallback != null) {
                    AppLog.i("Updates: the network failed, using the cached release metadata")
                    Outcome.Success(fallback)
                } else {
                    AppLog.w("Updates: the release check failed and nothing was cached")
                    result
                }
            }
            is Outcome.Success -> {
                val body = result.value.toString()
                val parsed = parse(body)
                if (parsed == null) {
                    Outcome.Failure(
                        Outcome.Reason.MALFORMED,
                        "The release information could not be read.",
                    )
                } else {
                    cache.write(key, storedAtEnvelope + body)
                    Outcome.Success(parsed)
                }
            }
        }
    }

    /** Prefix written ahead of cached bodies so freshness survives a process restart. */
    private val storedAtEnvelope: String get() = "${clock()}\n"

    /** Splits the timestamp prefix from a cached body; a bare body from an older build is stale. */
    private fun unwrapCached(text: String): Cached {
        val newline = text.indexOf('\n')
        if (newline <= 0) return Cached(0L, text)
        val storedAt = text.take(newline).toLongOrNull()
        return if (storedAt != null && storedAt > 0L) {
            Cached(storedAt, text.substring(newline + 1))
        } else {
            Cached(0L, text)
        }
    }

    /**
     * Parses the JSON body of the latest-release endpoint.
     *
     * Null when the body is not the shape expected, so the caller can tell "no release" from
     * "something we do not understand".
     */
    fun parse(body: String): ReleaseInfo? {
        val root = Json.parse(body) as? kotlinx.serialization.json.JsonObject ?: return null

        val tag = Json.str(root, "tag_name")
        if (tag.isBlank()) return null

        val assets = Json.arr(root, "assets").orEmpty().mapNotNull { element ->
            val obj = element as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            val name = Json.str(obj, "name")
            val url = Json.str(obj, "browser_download_url")
            if (name.isBlank() || url.isBlank()) return@mapNotNull null
            ReleaseAsset(
                name = name,
                downloadUrl = url,
                sizeBytes = Json.dbl(obj, "size").toLong(),
                contentType = Json.str(obj, "content_type"),
                digest = Json.str(obj, "digest").ifBlank { null },
            )
        }

        return ReleaseInfo(
            name = Json.str(root, "name").ifBlank { tag },
            tagName = tag,
            version = AppVersion.parse(tag),
            body = Json.str(root, "body"),
            publishedAt = Json.str(root, "published_at"),
            htmlUrl = Json.str(root, "html_url"),
            assets = assets,
            prerelease = Json.bool(root, "prerelease"),
            draft = Json.bool(root, "draft"),
        )
    }

    companion object {
        /** The owner and name of this project's repository, as verified against the git remote. */
        const val OWNER = "JuggyBob"
        const val REPOSITORY = "DiscountHunterAndroid"

        /**
         * The public latest-release endpoint.
         *
         * `/releases/latest` returns the most recent *published, non-draft, non-prerelease*
         * release, which is exactly the stable release the updater should offer.
         */
        const val API_URL = "https://api.github.com/repos/$OWNER/$REPOSITORY/releases/latest"

        /**
         * How long release metadata is considered fresh.
         *
         * Long, because the latest release does not change often and the endpoint is rate limited
         * for anonymous callers.
         */
        const val CACHE_TTL_MILLIS = 30 * 60 * 1000L

        /**
         * How old a cached release may be and still be used when the network is unavailable.
         *
         * Much longer than the freshness TTL: an offline device should still be able to show the
         * release metadata it last saw, even if that was days ago. It is a fallback only — it never
         * makes a stale copy count as fresh for the early return.
         */
        const val FALLBACK_CACHE_TTL_MILLIS = 7 * 24 * 60 * 60 * 1000L
    }
}
