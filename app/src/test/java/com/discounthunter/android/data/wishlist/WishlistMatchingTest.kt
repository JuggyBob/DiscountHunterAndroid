package com.discounthunter.android.data.wishlist

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.core.text.TitleKey
import com.discounthunter.android.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The title fallback is store-aware.
 *
 * `representsSame` already refused to cross two durable ids on the same store, but `matches` used
 * to look only at the title key — so a *different* game on the same store with a colliding
 * qualifier-stripped title lit up the saved star. These tests pin the rebuilt index.
 */
class WishlistMatchingTest {

    private class MemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private suspend fun TestScope.repository(entries: List<WishlistEntry>): WishlistRepository {
        val settings = SettingsRepository(MemoryDataStore())
        settings.setWishlist(entries)
        val repository = WishlistRepository(settings, this)
        repository.loadOnce()
        return repository
    }

    private fun entry(
        title: String,
        store: StoreId,
        appId: Int? = null,
        gogSlug: String = "",
    ) = WishlistEntry(
        key = TitleKey.exact(store, appId, gogSlug, title),
        titleKey = TitleKey.normalize(title),
        title = title,
        store = store,
        appId = appId,
        gogSlug = gogSlug,
        addedAt = 1L,
    )

    @Test
    fun `a different same-store long-title game is not marked saved`() = runTest {
        val title = "Star Wars Battlefront 2"
        val collision = "Star Wars Battlefront II"
        val saved = entry(title, StoreId.STEAM, appId = 111)
        val repository = repository(listOf(saved))

        assertEquals(saved.titleKey, TitleKey.normalize(collision))
        assertTrue(saved.titleKey.length >= WishlistRepository.DISTINCTIVE_LENGTH)
        assertFalse("two ids on one store are two different games", repository.matches("s1:a222", saved.titleKey))
        assertTrue("the game's own id still matches", repository.matches(saved.key, saved.titleKey))
        assertTrue(
            "a different store may still cross the title bridge",
            repository.matches("s7:ganother_game", saved.titleKey),
        )
    }

    @Test
    fun `a title match honours the edition spelling guard when a title is supplied`() = runTest {
        val saved = entry("Baldur's Gate 3", StoreId.STEAM, appId = 111)
        val repository = repository(listOf(saved))
        val remastered = "Baldur's Gate 3 Remastered Deluxe"

        assertEquals(saved.titleKey, TitleKey.normalize(remastered))
        assertFalse(repository.matches("s7:gdeluxe", saved.titleKey, remastered))
        assertTrue(repository.matches("s7:gdeluxe", saved.titleKey, saved.title))
    }

    @Test
    fun `a blank query key still crosses the title bridge`() = runTest {
        // Title-only callers (a search row with no id) have no store to conflict with the save.
        val saved = entry("Elden Ring Shadow of the Erdtree", StoreId.STEAM, appId = 111)
        val repository = repository(listOf(saved))

        assertTrue(repository.matches("", saved.titleKey))
        assertTrue(repository.matches("t${saved.titleKey}", saved.titleKey))
    }
}
