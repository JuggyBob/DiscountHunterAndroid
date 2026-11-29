package com.discounthunter.android.data.wishlist

import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.core.text.TitleKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wishlist mutation decisions.
 *
 * The bug this pins down: the previous implementation picked the entry to drop with
 * `matches(it.key, it.titleKey)`, which is true for every saved entry, so [WishlistRepository.toggle]
 * always removed the *first* stored game — the user never got a second entry on the wishlist.
 */
class WishlistToggleDecisionTest {

    private fun entry(title: String, appId: Int?, addedAt: Long) = WishlistEntry(
        key = com.discounthunter.android.core.text.TitleKey.exact(StoreId.STEAM, appId, null, title),
        titleKey = com.discounthunter.android.core.text.TitleKey.normalize(title),
        title = title,
        store = StoreId.STEAM,
        appId = appId,
        addedAt = addedAt,
    )

    @Test
    fun `two different games can both be on the wishlist`() {
        val first = entry("Elden Ring", 1245620, 1)
        val second = entry("Hades", 1145360, 2)

        val (l1, nowSaved1) = decisionAdd(emptyList(), first)
        val (l2, nowSaved2) = decisionAdd(l1, second)

        assertTrue(nowSaved1)
        assertTrue(nowSaved2)
        assertEquals(2, l2.size)
    }

    @Test
    fun `toggling a second game does not remove the first`() {
        val first = entry("Elden Ring", 1245620, 1)
        val second = entry("Hades", 1145360, 2)

        val (l1, _) = decisionAdd(emptyList(), first)
        val (l2, _) = decisionAdd(l1, second)

        assertEquals(2, l2.size)
        assertTrue(l2.any { it.key == first.key })
        assertTrue(l2.any { it.key == second.key })
    }

    @Test
    fun `toggling the same game removes it`() {
        val first = entry("Elden Ring", 1245620, 1)
        val second = entry("Hades", 1145360, 2)

        val (l1, _) = decisionAdd(emptyList(), first)
        val (l2, _) = decisionAdd(l1, second)
        val (l3, nowSaved3) = decisionAdd(l2, second)

        assertTrue(!nowSaved3)
        assertEquals(1, l3.size)
        assertTrue(l3.any { it.key == first.key })
        assertTrue(l3.none { it.key == second.key })
    }

    @Test
    fun `removal only drops the matching game`() {
        val a = entry("Elden Ring", 1245620, 1)
        val b = entry("Hades", 1145360, 2)
        val c = entry("Doom", 379720, 3)

        val (after, removed) = removeDecisionWrapper(listOf(a, b, c), b.key, b.titleKey, b.title)
        assertTrue(removed)
        assertEquals(listOf(a, c), after)
    }

    @Test
    fun `title matching adds a game only once`() {
        // A title-only reference (no store id) falls back to the distinctive normalised title, so
        // toggling it removes the durable row rather than creating a second one. Two *durable* ids
        // from different stores no longer cross-match — their store ids are authoritative.
        val title = "Elden Ring Shadow of the Erdtree"
        val steam = WishlistEntry(
            key = TitleKey.exact(StoreId.STEAM, 1245620, null, title),
            titleKey = TitleKey.normalize(title),
            title = title,
            store = StoreId.STEAM,
            appId = 1245620,
            addedAt = 1,
        )
        val gog = WishlistEntry(
            key = TitleKey.exact(StoreId.GOG, null, null, title),
            titleKey = TitleKey.normalize(title),
            title = title,
            store = StoreId.GOG,
            addedAt = 2,
        )

        val (l1, _) = decisionAdd(emptyList(), steam)
        val (l2, nowSaved) = decisionAdd(l1, gog)

        // The second toggle is a *removal*, not an addition.
        assertEquals(0, l2.size)
        assertEquals(false, nowSaved)
    }

    @Test
    fun `a short title never cross-matches between stores`() {
        // "elden ring" is only 10 chars (< 12), so two distinct store entries must both be kept.
        val title = "Elden Ring"
        val steam = entry(title, 1245620, 1)
        val (l1, _) = decisionAdd(emptyList(), steam)
        val gog = WishlistEntry(
            key = com.discounthunter.android.core.text.TitleKey.exact(StoreId.GOG, null, "elden_ring", title),
            titleKey = com.discounthunter.android.core.text.TitleKey.normalize(title),
            title = title,
            store = StoreId.GOG,
            gogSlug = "elden_ring",
            addedAt = 2,
        )
        val (l2, nowSaved) = decisionAdd(l1, gog)
        assertEquals(2, l2.size)
        assertTrue(nowSaved)
    }

    @Test
    fun `exact key chooses the tapped row over a duplicate saved by title`() {
        // The title-only row comes first, so a title fallback would delete the wrong star and leave
        // the tapped one filled in.
        val title = "Star Wars Battlefront 2"
        val byTitle = WishlistEntry(
            key = "t${TitleKey.normalize(title)}",
            titleKey = TitleKey.normalize(title),
            title = title,
            store = StoreId.GOG,
            addedAt = 1,
        )
        val durable = entry(title, 222, 2)

        val (after, removed) = removeDecisionWrapper(
            listOf(byTitle, durable),
            durable.key,
            durable.titleKey,
            durable.title,
        )

        assertTrue(removed)
        assertEquals(listOf(byTitle), after)
    }

    @Test
    fun `removal uses the tapped title so a base game cannot drop its remaster`() {
        // The identity key deliberately drops "Remastered Deluxe", so both rows share titleKey.
        // Without the displayed title the title fallback removes whichever row comes first.
        val baseTitle = "Baldur's Gate 3"
        val deluxeTitle = "Baldur's Gate 3 Remastered Deluxe"
        val titleKey = TitleKey.normalize(baseTitle)
        assertEquals(titleKey, TitleKey.normalize(deluxeTitle))

        val base = WishlistEntry(
            key = "t$titleKey",
            titleKey = titleKey,
            title = baseTitle,
            store = StoreId.GOG,
            addedAt = 1,
        )
        val deluxe = WishlistEntry(
            key = TitleKey.exact(StoreId.STEAM, 222, null, deluxeTitle),
            titleKey = titleKey,
            title = deluxeTitle,
            store = StoreId.STEAM,
            appId = 222,
            addedAt = 2,
        )
        val current = listOf(base, deluxe)

        val (afterDeluxeTap, removedDeluxe) =
            removeDecisionWrapper(current, "", titleKey, deluxeTitle)
        assertTrue(removedDeluxe)
        assertEquals(listOf(base), afterDeluxeTap)

        val (afterBaseTap, removedBase) = removeDecisionWrapper(current, "", titleKey, baseTitle)
        assertTrue(removedBase)
        assertEquals(listOf(deluxe), afterBaseTap)
    }

    @Test
    fun `an entry with neither key is never persisted`() {
        val blank = WishlistEntry(
            key = "",
            titleKey = "",
            title = "",
            store = StoreId.STEAM,
            addedAt = 7,
        )

        val (empty, savedEmpty) = decisionAdd(emptyList(), blank)
        assertTrue(empty.isEmpty())
        assertFalse(savedEmpty)

        val current = listOf(entry("Elden Ring", 1245620, 1))
        val (unchanged, savedCurrent) = decisionAdd(current, blank)
        assertEquals(current, unchanged)
        assertFalse(savedCurrent)
    }

    // ------------------------------------------------ helpers

    /** Calls through to the pure decision function. */
    private fun decisionAdd(
        current: List<WishlistEntry>,
        entry: WishlistEntry,
    ): Pair<List<WishlistEntry>, Boolean> =
        toggleDecision(current, entry, entry.addedAt)

    private fun removeDecisionWrapper(
        current: List<WishlistEntry>,
        exactKey: String,
        titleKey: String,
        otherTitle: String,
    ): Pair<List<WishlistEntry>, Boolean> =
        removeDecision(current, exactKey, titleKey, otherTitle)

    private fun toggles(): List<Pair<List<WishlistEntry>, Boolean>> = emptyList()
}
