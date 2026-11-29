package com.discounthunter.android.data.wishlist

import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.core.text.TextTools
import com.discounthunter.android.core.text.TitleKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wishlist matching.
 *
 * The desktop build compared title keys by *prefix*, so saving "Portal 2" also lit up "Portal" and
 * vice versa — the same "wrong game" family of defect as the screenshot bug, in the wishlist. These
 * tests pin the stricter rules the Android build uses.
 */
class WishlistKeyTest {

    private fun entry(
        title: String,
        store: StoreId = StoreId.STEAM,
        appId: Int? = 1245620,
        gogSlug: String = "",
        thumbUrl: String = "",
        url: String = "https://store.steampowered.com/app/1245620/",
        addedAt: Long = 1_700_000_000_000L,
    ) = WishlistEntry(
        key = keyFor(title, store, appId, gogSlug),
        titleKey = titleKeyFor(title),
        title = title,
        store = store,
        appId = appId,
        gogSlug = gogSlug,
        thumbUrl = thumbUrl,
        url = url,
        addedAt = addedAt,
    )

    private fun keyFor(title: String, store: StoreId, appId: Int?, gogSlug: String) =
        com.discounthunter.android.core.text.TitleKey.exact(store, appId, gogSlug, title)

    private fun titleKeyFor(title: String) =
        com.discounthunter.android.core.text.TitleKey.normalize(title)

    // ---------------------------------------------------------------- exact keys

    @Test
    fun `the same store id always matches, whatever the title`() {
        // The store id is the identity. A store that renames a game must still match the saved entry.
        val original = entry("Elden Ring", appId = 1245620)
        val renamed = entry("ELDEN RING (Renamed)", appId = 1245620)

        assertEquals(original.key, renamed.key)
    }

    @Test
    fun `a different store id is a different game`() {
        val a = entry("Elden Ring", appId = 1245620)
        val b = entry("Elden Ring", appId = 2415780)

        assertTrue(a.key != b.key)
    }

    @Test
    fun `the same game on two stores does not share an exact key`() {
        // Exact keys are per-store by design; the title key is what crosses stores.
        val steam = entry("Elden Ring", StoreId.STEAM, appId = 1245620)
        val gog = entry("Elden Ring", StoreId.GOG, appId = null, gogSlug = "elden_ring")

        assertTrue(steam.key != gog.key)
        assertEquals(steam.titleKey, gog.titleKey)
    }

    @Test
    fun `an app id beats a slug beats a title`() {
        assertEquals(
            "s1:a1245620",
            com.discounthunter.android.core.text.TitleKey.exact(StoreId.STEAM, 1245620, "slug", "Elden Ring"),
        )
        assertEquals(
            "s7:gelden_ring",
            com.discounthunter.android.core.text.TitleKey.exact(StoreId.GOG, null, "elden_ring", "Elden Ring"),
        )
        assertEquals(
            "teldenring",
            com.discounthunter.android.core.text.TitleKey.exact(StoreId.STEAM, null, null, "Elden Ring"),
        )
        assertEquals("", com.discounthunter.android.core.text.TitleKey.exact(StoreId.STEAM, null, null, ""))
    }

    @Test
    fun `key shapes are unambiguous`() {
        // The prefixes exist so a title key can never be mistaken for an app id or a slug.
        assertTrue(com.discounthunter.android.core.text.TitleKey.exact(StoreId.STEAM, 1, null, "x").startsWith("s1:a"))
        assertTrue(com.discounthunter.android.core.text.TitleKey.exact(StoreId.GOG, null, "x", "x").startsWith("s7:g"))
        assertTrue(com.discounthunter.android.core.text.TitleKey.exact(StoreId.STEAM, null, null, "X").startsWith("t"))
    }

    @Test
    fun `a slug with a path prefix is cleaned`() {
        // GOG slugs appear as `en/<slug>`; only the last segment identifies the product.
        assertEquals(
            "s7:ggoldenearena",
            com.discounthunter.android.core.text.TitleKey.exact(StoreId.GOG, null, "en/goldenearena", "x"),
        )
    }

    @Test
    fun `a numeric steam slug is treated as an app id`() {
        // The generic identity hands Steam's app id over in the slug slot; it must still be keyed
        // as an app id so it can never collide with a GOG slug that happens to be the same digits.
        assertEquals(
            "s1:a1245620",
            com.discounthunter.android.core.text.TitleKey.exact(StoreId.STEAM, null, "1245620", "Elden Ring"),
        )
        // A GOG slug that looks numeric keeps the slug form: it is not an app id there.
        assertEquals(
            "s7:g12345",
            com.discounthunter.android.core.text.TitleKey.exact(StoreId.GOG, null, "12345", "x"),
        )
    }

    // ---------------------------------------------------------------- title keys

    @Test
    fun `the same title normalises to the same key across stores`() {
        assertEquals(
            titleKeyFor("Elden Ring"),
            titleKeyFor("  elden ring  "),
        )
        assertEquals(
            titleKeyFor("Baldur's Gate 3"),
            titleKeyFor("Baldurs Gate 3"),
        )
    }

    @Test
    fun `an edition qualifier does not change the title key`() {
        assertEquals(titleKeyFor("Elden Ring"), titleKeyFor("Elden Ring (Deluxe Edition)"))
    }

    @Test
    fun `a different title produces a different key`() {
        assertTrue(titleKeyFor("Elden Ring") != titleKeyFor("Metal Eden"))
    }

    // ---------------------------------------------------------------- prefix safety

    /**
     * The behaviour the desktop build got wrong.
     *
     * It matched title keys by *prefix*. "portal2" does start with "portal", so saving one of those
     * games lit up the other — two different products following each other. The keys are therefore
     * compared for equality only, which is why these two must produce genuinely different keys.
     */
    @Test
    fun `a prefix title produces a different key from its sequel`() {
        val portal = titleKeyFor("Portal")
        val portalTwo = titleKeyFor("Portal 2")

        assertTrue(portal != portalTwo)
        // Note the prefix relationship the desktop matcher relied on — and which no longer matters,
        // because matching is equality-based.
        assertTrue("portal2 does start with portal, which is exactly the trap", portalTwo.startsWith(portal))
    }

    @Test
    fun `short titles are never title matched`() {
        // Below the distinctive-length floor, only the exact key can match.
        val short = titleKeyFor("Hades")
        assertTrue(short.length < WishlistRepository.DISTINCTIVE_LENGTH)
        assertTrue(short != titleKeyFor("Hades II"))
    }

    @Test
    fun `long titles only match exactly`() {
        val a = titleKeyFor("Baldur's Gate 3")
        val b = titleKeyFor("Baldur's Gate 2")

        assertTrue(a.length >= WishlistRepository.DISTINCTIVE_LENGTH)
        assertTrue(a != b)
    }

    @Test
    fun `an edition qualifier yields the same key as the base game`() {
        // Deliberate: these name the same product, so following one should flag the other.
        assertEquals(titleKeyFor("Baldur's Gate 3"), titleKeyFor("Baldur's Gate 3 Remastered Deluxe"))
    }

    // ------------------------------------------------------------ same-game identity

    @Test
    fun `two durable ids never cross match on a colliding title`() {
        // The two store titles squash to the same 20-character key. That key is too weak to decide
        // identity once both sides already publish their own store id.
        val a = entry("Star Wars Battlefront 2", appId = 111)
        val b = entry("Star Wars Battlefront II", appId = 222)

        assertEquals(titleKeyFor("Star Wars Battlefront 2"), titleKeyFor("Star Wars Battlefront II"))
        assertTrue(a.titleKey.length >= WishlistRepository.DISTINCTIVE_LENGTH)
        assertFalse(representsSame(a, b.key, b.titleKey))
        assertFalse(representsSame(b, a.key, a.titleKey))
        assertTrue(representsSame(a, a.key, a.titleKey))
    }

    @Test
    fun `a title only key still falls back to a distinctive title`() {
        val title = "Elden Ring Shadow of the Erdtree"
        val durable = entry(title, appId = 1245620)
        val titleOnly = durable.copy(key = "t${titleKeyFor(title)}", store = StoreId.GOG, appId = null)

        assertTrue(representsSame(durable, titleOnly.key, titleOnly.titleKey))
        assertTrue(representsSame(titleOnly, durable.key, durable.titleKey))
    }

    @Test
    fun `id-less entries still need a distinctive title`() {
        // With no id on either side the length guard is the only protection left. A blank key is
        // what sends matching through the title path; an identical title-only key matches exactly.
        val short = entry("Hades", appId = null)
        val distinctive = entry("Elden Ring Shadow of the Erdtree", appId = null)

        assertTrue(short.key.startsWith("t"))
        assertFalse(representsSame(short, "", short.titleKey))
        assertTrue(representsSame(distinctive, "", distinctive.titleKey))
    }

    @Test
    fun `a durable save and an id-less query agree on short titles`() {
        // matches() always rejects a short title; representsSame used to allow it whenever one
        // side had a durable id. A row and its star must agree, so both directions reject it.
        val durable = entry("Hades", appId = 1245620)
        val idLess = durable.copy(key = "t${titleKeyFor("Hades")}", appId = null)

        assertFalse(representsSame(durable, idLess.key, idLess.titleKey))
        assertFalse(representsSame(idLess, durable.key, durable.titleKey))
    }

    @Test
    fun `an all caps word made of roman letters is not folded`() {
        // "MIX" is technically 1009, but as a title it is the word "mix". Folding it used to make
        // the uppercase and mixed-case spellings of one game produce different title keys.
        assertEquals(listOf("mix"), TextTools.coreWords("MIX"))
        assertEquals(listOf("civil"), TextTools.coreWords("CIVIL"))
        assertEquals("mix", TitleKey.normalize("MIX"))
        assertEquals(TitleKey.normalize("Mix"), TitleKey.normalize("MIX"))
        // Genuine sequence numerals still fold.
        assertEquals(listOf("resident", "evil", "4"), TextTools.coreWords("Resident Evil IV"))
        assertEquals(listOf("resident", "evil", "9"), TextTools.coreWords("Resident Evil IX"))
        assertEquals(listOf("resident", "evil", "14"), TextTools.coreWords("Resident Evil XIV"))
    }

    // ---------------------------------------------------------------- slugs from URLs

    @Test
    fun `slugs are extracted from store urls`() {
        assertEquals(
            "elden_ring",
            com.discounthunter.android.core.text.TitleKey.slugFromUrl(
                "https://www.gog.com/en/game/elden_ring?utm=1",
            ),
        )
        assertEquals("", com.discounthunter.android.core.text.TitleKey.slugFromUrl("https://www.gog.com/"))
        assertEquals("", com.discounthunter.android.core.text.TitleKey.slugFromUrl(null))
        assertEquals(
            "",
            com.discounthunter.android.core.text.TitleKey.slugFromUrl("https://example.com/file.html"),
        )
    }

    @Test
    fun `a trailing slash and a query string do not hide the slug`() {
        assertEquals(
            "jotun",
            com.discounthunter.android.core.text.TitleKey.slugFromUrl(
                "https://store.epicgames.com/en-US/p/jotun/?utm_source=deal",
            ),
        )
    }

    // ---------------------------------------------------------------- entry factories

    @Test
    fun `an entry built from a deal carries its identity`() {
        val deal = com.discounthunter.android.core.model.Deal(
            id = "steam_1245620",
            title = "Elden Ring",
            thumbUrl = "https://cdn.steamstatic.com/header.jpg",
            salePrice = 39.99,
            normalPrice = 59.99,
            savingsPercent = 33.0,
            store = StoreId.STEAM,
            identity = com.discounthunter.android.core.model.GameIdentity.steam(1245620),
            storeUrl = "https://store.steampowered.com/app/1245620/",
        )

        val saved = WishlistEntry.fromDeal(deal, 1_700_000_000_000L)

        assertEquals("s1:a1245620", saved.key)
        assertEquals("eldenring", saved.titleKey)
        assertEquals(1245620, saved.appId)
        assertEquals(StoreId.STEAM, saved.store)
        assertEquals(1_700_000_000_000L, saved.addedAt)
    }

    @Test
    fun `an entry built from a reference is openable again`() {
        val reference = com.discounthunter.android.core.model.GameReference(
            identity = requireNotNull(com.discounthunter.android.core.model.GameIdentity.gog("elden_ring")),
            title = "Elden Ring",
        )

        val saved = WishlistEntry.fromReference(reference, 1L)

        assertEquals("s7:gelden_ring", saved.key)
        assertEquals("elden_ring", saved.gogSlug)
        assertEquals(StoreId.GOG, saved.store)
        assertEquals("https://www.gog.com/en/game/elden_ring", saved.url)
    }

    @Test
    fun `a blank title still yields a usable key`() {
        val blank = titleKeyFor("")
        assertEquals("", blank)
        // An entry with neither key cannot be matched, and must be dropped rather than kept.
        assertTrue(blank.isEmpty())
    }
}
