package com.discounthunter.android.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.discounthunter.android.domain.model.DiagnosticHealth
import com.discounthunter.android.domain.model.EndpointDiagnosticResult
import com.discounthunter.android.domain.model.StoreId
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

sealed interface StoreFetchResult<out T> {
  data class Success<T>(val data: T, val fetchedAtEpochMs: Long = System.currentTimeMillis()) :
    StoreFetchResult<T>

  data class RateLimited(val store: StoreId, val message: String) : StoreFetchResult<Nothing>

  data class Offline(val store: StoreId, val message: String) : StoreFetchResult<Nothing>

  data class Error(val store: StoreId, val message: String, val httpCode: Int? = null) :
    StoreFetchResult<Nothing>
}

open class NetworkHelper(private val context: Context?) {

  val client: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(12, TimeUnit.SECONDS)
      .readTimeout(18, TimeUnit.SECONDS)
      .writeTimeout(12, TimeUnit.SECONDS)
      .build()

  fun isNetworkAvailable(): Boolean {
    val ctx = context ?: return true
    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  open suspend fun getString(
    store: StoreId,
    url: String,
    headers: Map<String, String> = emptyMap(),
  ): StoreFetchResult<String> =
    withContext(Dispatchers.IO) {
      if (!isNetworkAvailable()) {
        return@withContext StoreFetchResult.Offline(store, "Device is offline")
      }
      val builder =
        Request.Builder()
          .url(url)
          .header("Accept", "application/json")
          .header("User-Agent", "DiscountHunter-Android/2.0.1")
      headers.forEach { (k, v) -> builder.header(k, v) }

      executeRequest(store, builder.build())
    }

  open suspend fun postJson(
    store: StoreId,
    url: String,
    jsonBody: String,
    headers: Map<String, String> = emptyMap(),
  ): StoreFetchResult<String> =
    withContext(Dispatchers.IO) {
      if (!isNetworkAvailable()) {
        return@withContext StoreFetchResult.Offline(store, "Device is offline")
      }
      val body = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
      val builder =
        Request.Builder()
          .url(url)
          .post(body)
          .header("Accept", "application/json")
          .header("User-Agent", "DiscountHunter-Android/2.0.1")
      headers.forEach { (k, v) -> builder.header(k, v) }

      executeRequest(store, builder.build())
    }

  suspend fun probeEndpoint(
    id: String,
    label: String,
    url: String,
    postJsonBody: String? = null,
  ): EndpointDiagnosticResult =
    withContext(Dispatchers.IO) {
      if (!isNetworkAvailable()) {
        return@withContext EndpointDiagnosticResult(
          id = id,
          label = label,
          url = url,
          health = DiagnosticHealth.FAIL,
          httpCode = null,
          latencyMs = null,
          summary = "Device appears offline",
        )
      }
      val startNs = System.nanoTime()
      try {
        val builder =
          Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "DiscountHunter-Android/2.0.1")
        if (postJsonBody != null) {
          builder.post(postJsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
        } else {
          builder.get()
        }

        client.newCall(builder.build()).execute().use { response ->
          val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
          val code = response.code
          when {
            response.isSuccessful -> {
              val bodyLen = response.body?.string()?.length ?: 0
              EndpointDiagnosticResult(
                id = id,
                label = label,
                url = url,
                health = if (bodyLen > 0) DiagnosticHealth.PASS else DiagnosticHealth.WARN,
                httpCode = code,
                latencyMs = latencyMs,
                summary =
                  if (bodyLen > 0) "Reachable (HTTP $code, ${latencyMs}ms)"
                  else "HTTP $code with empty body (${latencyMs}ms)",
              )
            }
            code == 429 ->
              EndpointDiagnosticResult(
                id = id,
                label = label,
                url = url,
                health = DiagnosticHealth.WARN,
                httpCode = code,
                latencyMs = latencyMs,
                summary = "Rate limited by storefront (HTTP 429, ${latencyMs}ms)",
              )
            code == 403 ->
              EndpointDiagnosticResult(
                id = id,
                label = label,
                url = url,
                health = DiagnosticHealth.WARN,
                httpCode = code,
                latencyMs = latencyMs,
                summary = "Blocked / challenge returned (HTTP 403, ${latencyMs}ms)",
              )
            else ->
              EndpointDiagnosticResult(
                id = id,
                label = label,
                url = url,
                health = DiagnosticHealth.FAIL,
                httpCode = code,
                latencyMs = latencyMs,
                summary = "Returned HTTP $code (${latencyMs}ms)",
              )
          }
        }
      } catch (e: IOException) {
        val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        EndpointDiagnosticResult(
          id = id,
          label = label,
          url = url,
          health = DiagnosticHealth.FAIL,
          httpCode = null,
          latencyMs = latencyMs,
          summary = "Connection failed: ${e.localizedMessage ?: "Network timeout"}",
        )
      } catch (e: Exception) {
        EndpointDiagnosticResult(
          id = id,
          label = label,
          url = url,
          health = DiagnosticHealth.FAIL,
          httpCode = null,
          latencyMs = null,
          summary = "Check error: ${e.localizedMessage ?: "Unexpected error"}",
        )
      }
    }

  private fun executeRequest(store: StoreId, request: Request): StoreFetchResult<String> {
    return try {
      client.newCall(request).execute().use { response ->
        val code = response.code
        if (code == 429) {
          return StoreFetchResult.RateLimited(
            store,
            "${store.displayName} is rate-limiting requests (HTTP 429). Please try again shortly.",
          )
        }
        if (!response.isSuccessful) {
          val reason =
            when (code) {
              403 -> "${store.displayName} blocked or denied access (HTTP 403)"
              in 500..599 -> "${store.displayName} service temporarily unavailable (HTTP $code)"
              else -> "${store.displayName} returned HTTP $code"
            }
          return StoreFetchResult.Error(store, reason, httpCode = code)
        }
        val text = response.body?.string()
        if (text.isNullOrBlank()) {
          return StoreFetchResult.Error(store, "${store.displayName} returned an empty response")
        }
        StoreFetchResult.Success(text)
      }
    } catch (e: IOException) {
      if (!isNetworkAvailable()) {
        StoreFetchResult.Offline(store, "No internet connection")
      } else {
        StoreFetchResult.Error(
          store,
          "${store.displayName} connection failed: ${e.localizedMessage ?: "Network timeout"}",
        )
      }
    } catch (e: Exception) {
      StoreFetchResult.Error(
        store,
        "${store.displayName} request error: ${e.localizedMessage ?: "Unexpected error"}",
      )
    }
  }
}

/**
 * Pure-Kotlin HTML/BBCode sanitizer that strips media/embed tags before text extraction
 * so Android Html.fromHtml never injects \uFFFC (OBJ) placeholders, and rejects raw JSON/object strings.
 */
object HtmlCleaner {

  private val hiddenBlockRegex =
    Regex(
      """<(script|style|noscript|iframe|video|audio|picture|svg|object|embed)\b[^>]*>[\s\S]*?</\1>""",
      RegexOption.IGNORE_CASE,
    )
  private val selfClosingMediaRegex =
    Regex(
      """<(img|source|video|audio|iframe|picture|svg|embed|param|track|hr)\b[^>]*/?>""",
      RegexOption.IGNORE_CASE,
    )
  private val bbCodeMediaRegex =
    Regex("""\[(?:img|video|youtube|url(?:=[^\]]*)?)\][\s\S]*?\[/(?:img|video|youtube|url)\]""", RegexOption.IGNORE_CASE)
  private val bbCodeTagRegex =
    Regex("""\[/?(?:b|i|u|s|h[1-6]|list|spoiler|quote|code|noparse|img|url)(?:=[^\]]*)?\]""", RegexOption.IGNORE_CASE)

  private val brRegex = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
  private val headingOpenRegex = Regex("""<h([1-6])\b[^>]*>""", RegexOption.IGNORE_CASE)
  private val headingCloseRegex = Regex("""</h[1-6]>""", RegexOption.IGNORE_CASE)
  private val liOpenRegex = Regex("""<li\b[^>]*>""", RegexOption.IGNORE_CASE)
  private val blockCloseRegex = Regex("""</(?:p|div|li|tr|ul|ol|blockquote|section|article|header|footer)>""", RegexOption.IGNORE_CASE)
  private val blockOpenRegex = Regex("""<(?:p|div|ul|ol|blockquote|section|article|table|tr)\b[^>]*>""", RegexOption.IGNORE_CASE)
  private val anyHtmlTagRegex = Regex("""<[^>]+>""")
  private val numericEntityRegex = Regex("""&#(x?[0-9a-fA-F]+);""")

  fun cleanHtmlToPlainText(rawHtml: String?): String? {
    if (rawHtml.isNullOrBlank()) return null
    if (looksLikeRawObjectOrJson(rawHtml)) return null

    var s =
      rawHtml
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        // Strip hidden/non-text media elements completely so no OBJ / \uFFFC ever appears
        .replace(Regex("""<!--[\s\S]*?-->"""), " ")
        .replace(hiddenBlockRegex, "\n")
        .replace(selfClosingMediaRegex, " ")
        .replace(bbCodeMediaRegex, " ")

    // Preserve structured spacing & headings cleanly
    s =
      s.replace(brRegex, "\n")
        .replace(headingOpenRegex, "\n\n")
        .replace(headingCloseRegex, "\n\n")
        .replace(liOpenRegex, "\n• ")
        .replace(blockOpenRegex, "\n")
        .replace(blockCloseRegex, "\n\n")
        .replace(Regex("""<td\b[^>]*>""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""</td>""", RegexOption.IGNORE_CASE), "  ")
        .replace(anyHtmlTagRegex, "")
        .replace(Regex("""\[[*]]"""), "\n• ")
        .replace(bbCodeTagRegex, "")

    s = decodeHtmlEntities(s)

    // Remove Object Replacement Character (\uFFFC), replacement char (\uFFFD), zero-width space, literal [OBJ]
    s =
      s.replace("\uFFFC", " ")
        .replace("\uFFFD", " ")
        .replace("\u200B", "")
        .replace("\u00A0", " ")
        .replace(Regex("""\[?OBJ\]?(?=\s|$|[.,!?:;])"""), " ")

    // Normalize line whitespace while preserving paragraph breaks
    val cleanedLines =
      s.lines().map { line ->
        line.replace(Regex("""[ \t]{2,}"""), " ").trim()
      }

    val normalized =
      cleanedLines
        .joinToString("\n")
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()

    if (normalized.isBlank() || looksLikeRawObjectOrJson(normalized)) return null
    // Guard against strings that reduce purely to punctuation or meaningless tokens
    val alphaNumericCount = normalized.count { it.isLetterOrDigit() }
    if (alphaNumericCount < 3) return null

    return normalized
  }

  fun isValidReadableDescription(text: String?): Boolean {
    if (text.isNullOrBlank()) return false
    if (looksLikeRawObjectOrJson(text)) return false
    if (text.contains('\uFFFC')) return false
    val stripped = text.trim()
    if (stripped.equals("OBJ", ignoreCase = true) || stripped.equals("[OBJ]", ignoreCase = true)) return false
    if (stripped.startsWith("http://", ignoreCase = true) ||
      stripped.startsWith("https://", ignoreCase = true)
    ) {
      if (!stripped.contains(' ')) return false
    }
    val words = stripped.split(Regex("""\s+""")).filter { word -> word.any(Char::isLetter) }
    val alphaNumericCount = stripped.count { it.isLetterOrDigit() }
    return alphaNumericCount >= 18 && words.size >= 4
  }

  private fun looksLikeRawObjectOrJson(raw: String): Boolean {
    val trimmed = raw.trim()
    if ((trimmed.startsWith("{") && trimmed.endsWith("}")) ||
      (trimmed.startsWith("[{") && trimmed.endsWith("}]"))
    ) {
      return true
    }
    if (trimmed.contains("[object Object]", ignoreCase = true)) return true
    if (Regex("""^[a-z]+(\.[a-z0-9_]+)+@[0-9a-f]+$""", RegexOption.IGNORE_CASE).matches(trimmed)) {
      return true
    }
    return false
  }

  private fun decodeHtmlEntities(input: String): String {
    var out =
      input
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&rsquo;", "’")
        .replace("&lsquo;", "‘")
        .replace("&rdquo;", "”")
        .replace("&ldquo;", "“")
        .replace("&ndash;", "–")
        .replace("&mdash;", "—")
        .replace("&hellip;", "…")
        .replace("&bull;", "•")
        .replace("&trade;", "™")
        .replace("&reg;", "®")
        .replace("&copy;", "©")

    out =
      numericEntityRegex.replace(out) { match ->
        val token = match.groupValues[1]
        val codePoint =
          if (token.startsWith("x", ignoreCase = true)) {
            token.substring(1).toIntOrNull(16)
          } else {
            token.toIntOrNull(10)
          }
        if (codePoint != null && codePoint in 32..0x10FFFF && codePoint != 0xFFFC && codePoint != 0xFFFD) {
          String(Character.toChars(codePoint))
        } else {
          " "
        }
      }
    return out
  }

  fun decodeEntities(input: String): String = decodeHtmlEntities(input)
}
