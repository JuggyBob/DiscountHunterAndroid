package com.discounthunter.android.update

import com.discounthunter.android.diagnostics.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Downloads a release artifact, with progress and integrity checking.
 *
 * ## Why not the shared `HttpClient`
 *
 * That client is built for small JSON and HTML payloads: it caps the response at 6 MB, reads the
 * whole body into memory and reports no progress. An APK is larger than the cap and a user staring
 * at a frozen screen has no idea whether anything is happening, so this has its own streaming
 * download. It also has its own OkHttp client: the shared one carries a whole-call timeout that
 * would cut off a large APK even while bytes were still arriving steadily.
 *
 * ## Integrity
 *
 * Three independent checks, because they fail differently:
 *
 *  * **The address.** Only HTTPS URLs on GitHub's own hosts are accepted, including after
 *    redirects, so a tampered release feed cannot point the download at an arbitrary server.
 *  * **The digest.** GitHub publishes a SHA-256 for each asset. When it is present, the downloaded
 *    file must match it exactly. A mismatch is a corrupted or substituted download and the file is
 *    discarded rather than offered.
 *  * **The package itself.** `UpdateController` opens the archive and checks its package id,
 *    version code and signing certificate. This is what proves the file really is this application
 *    and not something else that happens to be named `.apk`.
 */
class ApkDownloader(
    baseClient: OkHttpClient,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    /**
     * A dedicated client derived from the shared store client.
     *
     * Connection and read timeouts are kept, but the 35 s whole-call timeout is removed: a large
     * APK can legitimately take longer than that while still making progress. The redirect guard
     * is installed here so it applies to every hop, not just the first URL.
     */
    private val client: OkHttpClient = baseClient.newBuilder()
        .callTimeout(0, TimeUnit.SECONDS)
        // A network interceptor, not an application interceptor: OkHttp follows redirects
        // *between* the two interceptor chains, so an application interceptor would see only the
        // first address and a 302 to an arbitrary host would sail straight through. The network
        // chain runs once per hop, which is what makes the host check cover every redirect.
        .addNetworkInterceptor(GitHubHostInterceptor)
        .build()

    /**
     * Downloads [asset] into [target].
     *
     * The file is written to a temporary name and moved into place only once it is complete, so an
     * interrupted download can never be mistaken for a finished one. Every return path — including
     * cancellation, an oversized body and a failed checksum — removes the temporary file.
     */
    suspend fun download(
        asset: ReleaseAsset,
        target: File,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<File> = withContext(io) {
        val temporary = File(target.parentFile, target.name + ".part")

        try {
            if (!DownloadUrlPolicy.isAllowed(asset.downloadUrl)) {
                return@withContext Result.failure(
                    IOException("The download address is not an official GitHub release URL."),
                )
            }

            val request = Request.Builder().url(asset.downloadUrl).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("The download failed (HTTP ${response.code})."),
                    )
                }
                val body = response.body ?: return@withContext Result.failure(
                    IOException("The download returned nothing."),
                )
                val total = body.contentLength().takeIf { it > 0 } ?: asset.sizeBytes
                val byteLimit = DownloadUrlPolicy.byteLimit(asset.sizeBytes)

                var read = 0L
                val digest = MessageDigest.getInstance("SHA-256")
                body.byteStream().use { input ->
                    temporary.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            // Cancellation has to interrupt a long download promptly, and the
                            // check is here rather than only at the end for that reason.
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            // `<= 0`, not `< 0`: a read that returns zero is legal for a
                            // non-blocking stream, and looping on it would spin.
                            if (count <= 0) break
                            // A lie about the asset size, or a server that never stops sending,
                            // must not be allowed to fill the disk.
                            if (read + count > byteLimit) {
                                return@withContext Result.failure(
                                    IOException("The download was larger than the published asset."),
                                )
                            }
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            read += count
                            onProgress(read, total)
                        }
                    }
                }

                // The file itself is checked, not the counter. This is the artefact that will be
                // handed to the installer, so it is the thing worth being sure about.
                if (temporary.length() == 0L) {
                    return@withContext Result.failure(IOException("The downloaded file was empty."))
                }

                val expected = asset.sha256
                if (expected != null) {
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actual.equals(expected, ignoreCase = true)) {
                        return@withContext Result.failure(
                            IOException("The download did not match the published checksum."),
                        )
                    }
                } else {
                    AppLog.i("Updates: the release published no checksum; relying on package inspection")
                }

                if (target.exists() && !target.delete()) {
                    return@withContext Result.failure(
                        IOException("The previous download could not be replaced."),
                    )
                }
                if (!temporary.renameTo(target)) {
                    return@withContext Result.failure(
                        IOException("The download could not be moved into place."),
                    )
                }
                Result.success(target)
            }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            // A cancelled download is not a failure; the temporary file still has to go.
            throw cancellation
        } catch (error: Exception) {
            AppLog.e("Updates: the download failed", error)
            Result.failure(error)
        } finally {
            // Covers the early `return@withContext` paths as well as exceptions. After a successful
            // rename the temporary file no longer exists, so this is harmless on success.
            temporary.delete()
        }
    }
}

/**
 * Where an APK may be fetched from.
 *
 * Only GitHub's own endpoints are trusted. A release entry comes from the fixed GitHub repository,
 * but the `browser_download_url` inside it is data, and OkHttp follows redirects, so both the
 * initial address and every redirect target are checked against this list.
 */
internal object DownloadUrlPolicy {

    private val ALLOWED_HOSTS = setOf(
        "github.com",
        "www.github.com",
        "api.github.com",
        "raw.githubusercontent.com",
        "objects.githubusercontent.com",
        "objects.origin.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    /** Slack for a size field that was rounded or measured slightly differently. */
    private const val SIZE_TOLERANCE_BYTES = 1024L * 1024L

    /** Hard ceiling when the asset declares no usable size. */
    private const val ABSOLUTE_MAX_BYTES = 256L * 1024L * 1024L

    fun isAllowed(url: String): Boolean = url.toHttpUrlOrNull()?.let(::isAllowed) ?: false

    fun isAllowed(url: HttpUrl): Boolean =
        url.scheme.equals("https", ignoreCase = true) &&
            url.host.lowercase() in ALLOWED_HOSTS

    /** The most bytes the streaming loop may write for an asset of [declaredSize] bytes. */
    fun byteLimit(declaredSize: Long): Long {
        val withTolerance = if (declaredSize > 0) declaredSize + SIZE_TOLERANCE_BYTES else ABSOLUTE_MAX_BYTES
        return minOf(withTolerance, ABSOLUTE_MAX_BYTES)
    }
}

/**
 * Aborts the call if any network hop would leave GitHub's hosts.
 *
 * `internal` so the redirect behaviour can be tested without a live server: the test drives this
 * interceptor with a chain whose request is a cross-host redirect target and asserts that the call
 * is aborted before `proceed`.
 */
internal object GitHubHostInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!DownloadUrlPolicy.isAllowed(request.url)) {
            throw IOException("The download redirected to an untrusted address.")
        }
        return chain.proceed(request)
    }
}
