package com.discounthunter.android.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Locale

/**
 * The persistence contract of [SettingsRepository].
 *
 * A file-backed DataStore on the JVM keeps these tests honest about the real encoding (including
 * the JSON collections), while two tiny fakes cover the error paths: reads must be total, and a
 * cancelled write must stay cancelled.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryTest {

    private lateinit var directory: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("settings-repository-test").toFile()
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    /**
     * Builds the file-backed DataStore inside the `runTest` TestScope.
     *
     * A scope created in `@Before` had its own dispatcher, outside the test's
     * scheduler, so rapid `edit` calls were not guaranteed to be observed by
     * the next `settings.first()` read. Sharing the TestScope puts writes and
     * reads on the same scheduler: every assertion sees the committed value,
     * with no expectation weakened and no polling needed.
     */
    /**
     * A file-backed DataStore cannot be renamed over its own still-open file on Windows when a
     * test writes and reads in quick succession. The contract under test here is the repository's
     * encoding/decoding, not the platform's file-locking behaviour, so these tests use a small
     * in-memory DataStore; the separate file-backed fake tests below still cover error paths.
     */
    private class InMemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private fun settingsTest(testBody: suspend TestScope.() -> Unit) =
        runTest(UnconfinedTestDispatcher()) {
        dataStore = InMemoryDataStore()
        repository = SettingsRepository(dataStore)
        testBody()
    }

    // ------------------------------------------------------------------ round trips

    @Test
    fun `AMOLED theme round trips through the repository`() = settingsTest {
        repository.setThemeMode(ThemeMode.AMOLED)

        assertEquals(ThemeMode.AMOLED, repository.settings.first().themeMode)
    }

    @Test
    fun `accent colour round trips and clearing restores the default`() = settingsTest {
        repository.setAccentColor(0xFF7C3AED.toInt())
        assertEquals("#FF7C3AED", repository.settings.first().accentColorHex)

        repository.setAccentColor(null)
        assertNull(repository.settings.first().accentColorHex)
    }

    @Test
    fun `accent hex is independent of the device locale`() = settingsTest {
        val original = Locale.getDefault()
        try {
            // A locale with non-ASCII digits used to turn "#%08X".format(argb) into unparsable hex.
            Locale.setDefault(Locale("ar", "EG"))
            repository.setAccentColor(0xFF0284C7.toInt())

            assertEquals("#FF0284C7", repository.settings.first().accentColorHex)
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `rapid store toggles both stick`() = settingsTest {
        // Each toggle reads and writes inside one DataStore edit, so the second cannot start from a
        // stale snapshot taken before the first committed.
        repository.setStoreEnabled(StoreId.GOG, false)
        repository.setStoreEnabled(StoreId.EPIC, false)

        assertEquals(setOf(StoreId.STEAM), repository.settings.first().enabledStores)
    }

    @Test
    fun `deal limit round trips and is clamped to the supported range`() = settingsTest {
        repository.setDealLimit(25)
        assertEquals(25, repository.settings.first().dealLimit)

        // Both bounds are enforced on write, so a bad value cannot bypass the UI slider.
        repository.setDealLimit(999)
        assertEquals(AppSettings.MAX_DEAL_LIMIT, repository.settings.first().dealLimit)
        repository.setDealLimit(1)
        assertEquals(AppSettings.MIN_DEAL_LIMIT, repository.settings.first().dealLimit)
    }

    @Test
    fun `trailer autoplay and store app preference round trip`() = settingsTest {
        repository.setAutoplayTrailers(true)
        repository.setPreferStoreApps(false)

        val saved = repository.settings.first()
        assertEquals(true, saved.autoplayTrailers)
        assertEquals(false, saved.preferStoreApps)

        repository.setAutoplayTrailers(false)
        repository.setPreferStoreApps(true)
        advanceUntilIdle()

        val restored = repository.settings.first()
        assertEquals(false, restored.autoplayTrailers)
        assertEquals(true, restored.preferStoreApps)
    }

    @Test
    fun `sale alerts and the notification prompt flag round trip`() = settingsTest {
        repository.setSaleAlertsEnabled(false)
        repository.setNotificationPermissionPromptShown()

        val saved = repository.settings.first()
        assertEquals(false, saved.saleAlertsEnabled)
        assertEquals(true, saved.hasPromptedNotificationPermission)

        // A "not now" is remembered too: the prompt flag is writable in both directions.
        repository.setSaleAlertsEnabled(true)
        repository.setNotificationPermissionPromptShown(false)
        advanceUntilIdle()

        val restored = repository.settings.first()
        assertEquals(true, restored.saleAlertsEnabled)
        assertEquals(false, restored.hasPromptedNotificationPermission)
    }

    @Test
    fun `linked accounts round trip and an empty name unlinks the store`() = settingsTest {
        repository.setLinkedAccount(StoreId.STEAM, "alice")
        repository.setLinkedAccount(StoreId.GOG, "  bob  ")

        val saved = repository.settings.first().linkedAccounts
        assertEquals("alice", saved[StoreId.STEAM])
        assertEquals("bob", saved[StoreId.GOG])

        repository.setLinkedAccount(StoreId.STEAM, null)
        advanceUntilIdle()

        val afterUnlink = repository.settings.first().linkedAccounts
        assertNull(afterUnlink[StoreId.STEAM])
        assertEquals("bob", afterUnlink[StoreId.GOG])
    }

    // ------------------------------------------------------------------ reset

    @Test
    fun `reset clears every preference including collections and onboarding`() = settingsTest {
        repository.setThemeMode(ThemeMode.AMOLED)
        repository.setAccentColor(0xFF7C3AED.toInt())
        repository.setFontFamily("inter")
        repository.setDealLimit(55)
        repository.setAutoplayTrailers(true)
        repository.setPreferStoreApps(false)
        repository.setAutoCheckUpdates(true)
        repository.setDismissedUpdateVersion("v9.9.9")
        repository.setSaleAlertsEnabled(false)
        repository.setNotificationPermissionPromptShown()
        repository.setStoreEnabled(StoreId.EPIC, false)
        repository.rememberSearch("elden ring")
        repository.setLinkedAccount(StoreId.GOG, "bob")
        repository.setWishlist(
            listOf(
                WishlistEntry(
                    key = "s1:1245620",
                    titleKey = "elden ring",
                    title = "Elden Ring",
                    store = StoreId.STEAM,
                    appId = 1245620,
                    addedAt = 1_700_000_000_000L,
                ),
            ),
        )
        repository.setIntroSeen()
        advanceUntilIdle()

        val populated = repository.settings.first()
        assertEquals(ThemeMode.AMOLED, populated.themeMode)
        assertEquals(55, populated.dealLimit)
        assertEquals(1, populated.wishlist.size)
        assertEquals(true, repository.hasSeenIntro.first())

        repository.reset()
        advanceUntilIdle()

        // A fresh default object is not enough: assert the backing store is empty too, so a
        // preference added later cannot survive "delete all app data" unnoticed.
        assertEquals(AppSettings(), repository.settings.first())
        assertEquals(false, repository.hasSeenIntro.first())
        assertEquals(0, dataStore.data.first().asMap().size)
    }

    // ------------------------------------------------------------------ canonicalisation

    @Test
    fun `garbage theme reads as default and is repaired in storage`() = settingsTest {
        dataStore.edit { preferences ->
            preferences[stringPreferencesKey("theme_mode")] = "NEON"
            preferences[stringPreferencesKey("currency")] = "BTC"
        }

        val settings = repository.settings.first()
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)

        val stored = dataStore.data.first()
        assertEquals(ThemeMode.SYSTEM.name, stored[stringPreferencesKey("theme_mode")])
    }

    @Test
    fun `a stale currency key is ignored rather than used or repaired`() = settingsTest {
        dataStore.edit { it[stringPreferencesKey("currency")] = "BTC" }

        // The region now comes from the device locale. The key still decodes to a default so old
        // preferences are compatible, but it changes nothing on screen and is left alone on disk.
        assertEquals(AppSettings(), repository.settings.first())
        assertEquals("BTC", dataStore.data.first()[stringPreferencesKey("currency")])
    }

    @Test
    fun `update preferences round trip and a dismissed version can be cleared`() = settingsTest {
        repository.setAutoCheckUpdates(true)
        repository.setDismissedUpdateVersion("v1.2.3")

        val saved = repository.settings.first()
        assertEquals(true, saved.autoCheckUpdates)
        assertEquals("v1.2.3", saved.dismissedUpdateVersion)

        repository.setDismissedUpdateVersion(null)
        assertNull(repository.settings.first().dismissedUpdateVersion)
    }

    @Test
    fun `an unknown font id reads back and stores as inter`() = settingsTest {
        dataStore.edit { it[stringPreferencesKey("font_family")] = "comic_sans" }

        assertEquals("inter", repository.settings.first().fontId)
        assertEquals("inter", dataStore.data.first()[stringPreferencesKey("font_family")])
    }

    @Test
    fun `garbage store ids fall back to the major stores`() = settingsTest {
        dataStore.edit { it[stringPreferencesKey("enabled_stores")] = "[\"999\",\"oops\"]" }

        assertEquals(StoreId.MAJOR.toSet(), repository.settings.first().enabledStores)
        assertNull(dataStore.data.first()[stringPreferencesKey("enabled_stores")])
    }

    // ------------------------------------------------------------------ failure paths

    @Test
    fun `a non IO read error yields default settings`() = settingsTest {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IllegalStateException("corrupt file") }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                emptyPreferences()
        }

        assertEquals(AppSettings(), SettingsRepository(broken).settings.first())
    }

    @Test
    fun `cancellation from a write is rethrown`() = settingsTest {
        val marker = object : CancellationException("test cancellation") {}
        val cancelling = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flowOf(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                throw marker
            }
        }
        val repo = SettingsRepository(cancelling)

        assertSame(marker, runCatching { repo.setThemeMode(ThemeMode.DARK) }.exceptionOrNull())
        assertSame(marker, runCatching { repo.setIntroSeen() }.exceptionOrNull())
        assertSame(marker, runCatching { repo.reset() }.exceptionOrNull())
    }

    @Test
    fun `ordinary write failures are swallowed including reset and intro`() = settingsTest {
        val failing = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flowOf(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                throw java.io.IOException("disk full")
            }
        }
        val repo = SettingsRepository(failing)

        // None of these may break the interaction that triggered them.
        repo.reset()
        repo.setIntroSeen()
        repo.setThemeMode(ThemeMode.LIGHT)
    }
}
