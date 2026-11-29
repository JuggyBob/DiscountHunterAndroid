package com.discounthunter.android.data.cache

import java.security.MessageDigest
import java.util.Locale

/**
 * A cache key built from structured parts.
 *
 * Making the key a typed list of parts (rather than a free-form string) is deliberate: it forces
 * every cache entry to be named after the *identity* of the thing it holds — store, kind, the
 * store-native id, and any variant such as the country/locale that changes the payload.
 *
 * This is what stops one game's cached data from ever being served for another game. Titles are
 * never used as cache keys.
 */
data class CacheKey(val parts: List<String>) {

    init {
        require(parts.isNotEmpty() && parts.none { it.isBlank() }) {
            "Cache keys must be non-empty and fully populated; got $parts"
        }
    }

    constructor(vararg parts: String) : this(parts.toList())

    /** A stable, filesystem-safe digest. */
    val digest: String by lazy {
        // Length-prefix each part: joining raw parts with `|` let a user term containing `|` alias a
        // different key (["a|b", "c"] and ["a", "b|c"] produced the same string). With a length
        // prefix the encoding is unambiguous, so distinct part lists always hash differently.
        val encoded = parts.joinToString("|") { "${it.length}:$it" }
        val bytes = MessageDigest.getInstance("SHA-256").digest(encoded.toByteArray())
        // Locale.US, not the device default: several locales render digits with a different zero
        // code point, which would silently rename every cache file when the language changes.
        bytes.joinToString("") { "%02x".format(Locale.US, it) }
    }

    /** Human-readable form, used in logs and in the settings screen. */
    val readable: String get() = parts.joinToString("/")

    override fun toString(): String = readable
}

/**
 * The complete set of cache keys the app uses.
 *
 * Every key names a store, a payload kind and a stable store-native id. Locale-dependent payloads
 * include the country code, because Steam's prices and availability differ per region.
 */
object CacheKeys {

    // ---- Steam -------------------------------------------------------------------------
    fun steamFeatured(country: String) = CacheKey("steam", "featured", country, "v3")
    // Locale.ROOT throughout: "I".lowercase() is "i" in English but a dotless "ı" in Turkish, so
    // default-locale folding would give the same search two different cache entries (or collide
    // different terms) purely because of the device language.
    fun steamSearch(term: String, country: String) =
        CacheKey("steam", "search", term.lowercase(Locale.ROOT), country, "v2")
    fun steamAppDetails(appId: Int, country: String) = CacheKey("steam", "appdetails", appId.toString(), country, "v3")
    fun steamStorePage(appId: Int) = CacheKey("steam", "storepage", appId.toString(), "v3")

    // ---- GOG ---------------------------------------------------------------------------
    // GOG is a global storefront: it has no per-country catalogue endpoint, so these keys
    // deliberately carry no region part. Each cached payload keeps the currency GOG actually
    // quoted (the store's `finalMoney.currency`), so a stable key can never reuse a dollar
    // payload under a different currency label — we do not relabel GOG rows at all.
    fun gogCatalogue(sort: String, limit: Int, query: String?) =
        CacheKey("gog", "catalog", sort, limit.toString(), query?.lowercase(Locale.ROOT) ?: "all", "v3")

    fun gogPage(slug: String) = CacheKey("gog", "page", slug.lowercase(Locale.ROOT), "v3")
    fun gogPageTitle(slug: String) = CacheKey("gog", "pagetitle", slug.lowercase(Locale.ROOT), "v2")

    // ---- Epic --------------------------------------------------------------------------
    fun epicFreeGames(country: String) = CacheKey("epic", "freegames", country, "v3")

    // ---- GitHub -------------------------------------------------------------------------
    // The application's own release metadata, used by the in-app updater and the about screen.
    fun githubLatestRelease(owner: String, repository: String) =
        CacheKey("github", "latest-release", owner, repository, "v1")
}
