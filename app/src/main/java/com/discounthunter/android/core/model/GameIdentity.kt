package com.discounthunter.android.core.model

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A game's *stable* identity: the pair (store, id-in-that-store) that the storefront itself
 * publishes.
 *
 * This is the backbone of the app's media-correctness guarantees. Screenshots and trailers are
 * never attached to a game by title alone — every media item carries the [GameIdentity] of the
 * app that published it, and the detail assembler only keeps media whose owner is one of the
 * identities it has positively accepted for the opened game.
 *
 * `id` is the store-native identifier: a Steam app id, a GOG slug, an Epic page slug.
 */
data class GameIdentity(val store: StoreId, val id: String) {

    /** A stable, URL-safe cache/navigation key, e.g. `steam:1245620`. */
    val key: String get() = "${store.name.lowercase()}:${id.lowercase()}"

    val isUsable: Boolean get() = id.isNotBlank()

    companion object {
        /** Used only when a source publishes no id at all; carries no media of its own. */
        val NONE: GameIdentity = GameIdentity(StoreId.STEAM, "")

        fun steam(appId: Int): GameIdentity? =
            if (appId > 0) GameIdentity(StoreId.STEAM, appId.toString()) else null

        fun gog(slug: String): GameIdentity? =
            slug.trim().trim('/').substringAfterLast('/')
                .takeIf { it.isNotBlank() }
                ?.let { GameIdentity(StoreId.GOG, it) }

        fun epic(slug: String): GameIdentity? =
            slug.trim().trim('/').substringAfterLast('/')
                .takeIf { it.isNotBlank() }
                ?.let { GameIdentity(StoreId.EPIC, it) }

        /**
         * Builds the identity a URL points at, e.g.
         * `https://store.steampowered.com/app/1245620/` -> `steam:1245620`.
         */
        fun fromUrl(url: String): GameIdentity? {
            // Parse instead of searching for substrings: `store.steampowered.com.evil.com/app/1`
            // and `evil.com/?next=https://store.steampowered.com/app/1` both *contain* the old
            // needle and used to be accepted as Steam identities. A parsed host is unambiguous.
            val parsed = url.trim().toHttpUrlOrNull() ?: return null
            val segments = parsed.pathSegments
            return when (parsed.host.lowercase()) {
                "store.steampowered.com" -> segments.after("app")?.toIntOrNull()?.let(::steam)
                "www.gog.com", "gog.com" -> segments.after("game")?.let(::gog)
                "store.epicgames.com" -> segments.after("p")?.let(::epic)
                else -> null
            }
        }

        /** The segment following [marker] in a parsed path, or null when it is absent. */
        private fun List<String>.after(marker: String): String? {
            val index = indexOf(marker)
            return if (index >= 0 && index + 1 < size) this[index + 1] else null
        }

        /**
         * Parses a route argument of the form `steam:1245620`.
         *
         * The separator is required. Without this check a malformed argument such as a bare
         * `"steam"` parsed as store `STEAM` with the id `"steam"`, which is not an id any store
         * publishes — the detail page then loaded a game that does not exist and rendered an empty
         * shell instead of reporting that the link could not be resolved. A link that cannot be
         * understood must resolve to nothing, not to a plausible-looking fiction.
         */
        fun parse(raw: String?): GameIdentity? {
            val value = raw?.trim().orEmpty()
            if (value.isEmpty() || ':' !in value) return null
            val store = runCatching { StoreId.valueOf(value.substringBefore(':').trim().uppercase()) }
                .getOrNull() ?: return null
            return GameIdentity(store, value.substringAfter(':').trim()).takeIf { it.isUsable }
        }
    }
}
