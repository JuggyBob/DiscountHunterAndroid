package com.discounthunter.android.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.discounthunter.android.core.model.StoreId
import com.discounthunter.android.core.model.WishlistEntry
import com.discounthunter.android.ui.theme.AppFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.util.Locale

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "discount_hunter_settings",
)

/**
 * Reads and writes [AppSettings].
 *
 * Exposed as a [Flow] so a change made on the Settings screen immediately reaches the deal feed
 * (store toggles) and the search screen (recent searches) without any manual plumbing. The region
 * is no longer part of this flow: it comes from the device locale, so a stale `currency` key is
 * persisted and decoded for compatibility but ignored by every screen.
 *
 * Reads are total: a corrupt preferences file yields defaults instead of an exception, because
 * settings are a convenience and must never stop the app from starting.
 */
class SettingsRepository(
    // Injectable so the read/write contract can be tested on the JVM; production code uses the
    // Context constructor below, which is the one the object graph calls.
    private val dataStore: DataStore<Preferences>,
) {
    constructor(context: Context) : this(context.applicationContext.settingsDataStore)

    val settings: Flow<AppSettings> = dataStore.data
        // Garbage written by an older build (or by hand) is repaired in place. Reads still produce a
        // canonical value on this emission even if the best-effort repair write fails.
        .onEach { preferences -> canonicalize(preferences) }
        // Reads are total: a corrupt file, a conversion error or any other upstream failure yields
        // defaults instead of taking the app down. `catch` sits after `map` so a throwing converter
        // is covered too. Cancellation is rethrown by Flow.catch, as it must be.
        .map { preferences -> runCatching { preferences.toSettings() }.getOrDefault(AppSettings()) }
        .catch { emit(AppSettings()) }

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[KEY_THEME] = mode.name }

    /**
     * Writes the legacy region key.
     *
     * Kept because the Settings screen still offers the picker and because old preferences must keep
     * decoding. Nothing in the app uses this value any more: the region comes from the device.
     */
    suspend fun setCurrency(currency: CurrencyCode) = edit { it[KEY_CURRENCY] = currency.code }

    /** Stores an ARGB accent as `#AARRGGBB`; null removes it and restores the built-in green. */
    suspend fun setAccentColor(argb: Int?) = edit { preferences ->
        if (argb == null) {
            preferences.remove(KEY_ACCENT)
        } else {
            // `String.format` would use the device locale's digits in locales such as ar-EG, so the
            // persisted colour could not be parsed on the next launch. Build the hex explicitly.
            preferences[KEY_ACCENT] =
                "#" + argb.toUInt().toString(16).uppercase(Locale.ROOT).padStart(8, '0')
        }
    }

    /** Selects one of the bundled font ids; `jetbrains_mono` is JetBrains Mono. */
    suspend fun setFontFamily(id: String) = edit { it[KEY_FONT] = id }

    suspend fun setEnabledStores(stores: Set<StoreId>) = edit { preferences ->
        // Never persist an empty selection: the user would see an unexplained empty feed.
        val safe = stores.ifEmpty { StoreId.MAJOR.toSet() }
        preferences[KEY_STORES] = encodeStrings(safe.map { it.id.toString() })
    }

    /**
     * Flips one store without a read-modify-write race.
     *
     * Both the read of the current selection and the write happen inside a single DataStore edit,
     * so two rapid toggles cannot each start from the same stale snapshot and lose one another.
     */
    suspend fun setStoreEnabled(store: StoreId, enabled: Boolean) = edit { preferences ->
        val current = decodeSearches(preferences[KEY_STORES])
            .mapNotNull { it.toIntOrNull() }
            .mapNotNull { StoreId.fromId(it) }
            .toSet()
            .takeIf { it.isNotEmpty() } ?: StoreId.MAJOR.toSet()
        val updated = if (enabled) current + store else current - store
        preferences[KEY_STORES] =
            encodeStrings(updated.ifEmpty { StoreId.MAJOR.toSet() }.map { it.id.toString() })
    }

    suspend fun setDealLimit(limit: Int) = edit { preferences ->
        preferences[KEY_DEAL_LIMIT] = limit.coerceIn(AppSettings.MIN_DEAL_LIMIT, AppSettings.MAX_DEAL_LIMIT)
    }

    suspend fun setAutoplayTrailers(enabled: Boolean) = edit { it[KEY_AUTOPLAY] = enabled }

    suspend fun setPreferStoreApps(enabled: Boolean) = edit { it[KEY_STORE_APPS] = enabled }

    /** Turns launch-time update checks on or off. */
    suspend fun setAutoCheckUpdates(enabled: Boolean) = edit { it[KEY_AUTO_CHECK_UPDATES] = enabled }

    /**
     * Remembers the release tag whose update prompt was dismissed.
     *
     * A blank tag clears the marker, so the same version can prompt again only if it is explicitly
     * un-dismissed; `reset()` clears it along with every other preference.
     */
    suspend fun setDismissedUpdateVersion(tag: String?) = edit { preferences ->
        val clean = tag?.trim().orEmpty()
        if (clean.isEmpty()) {
            // Store an explicit blank rather than removing the key: DataStore reads are
            // snapshot-based and a blank value round-trips as `null` deterministically.
            preferences[KEY_DISMISSED_UPDATE_VERSION] = ""
        } else {
            preferences[KEY_DISMISSED_UPDATE_VERSION] = clean
        }
    }

    /** Turns the background sale and free-game announcements on or off. */
    suspend fun setSaleAlertsEnabled(enabled: Boolean) = edit { it[KEY_SALE_ALERTS] = enabled }

    /**
     * Remembers that the notification-permission explanation has been shown.
     *
     * Stored even when the user declines, so the app asks once and then respects the answer. The
     * Settings screen always offers a way back, so this is not a dead end.
     */
    suspend fun setNotificationPermissionPromptShown(shown: Boolean = true) =
        edit { it[KEY_NOTIFICATION_PROMPT] = shown }

    suspend fun rememberSearch(query: String) = edit { preferences ->
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@edit
        val existing = decodeSearches(preferences[KEY_SEARCHES])
        val updated = existing.filterNot { it.equals(trimmed, ignoreCase = true) }
        preferences[KEY_SEARCHES] = encodeStrings((listOf(trimmed) + updated).take(AppSettings.MAX_RECENT_SEARCHES))
    }

    suspend fun setLinkedAccount(store: StoreId, account: String?) = edit { preferences ->
        val current = LinkedHashMap(decodeAccounts(preferences[KEY_ACCOUNTS]))
        val clean = account?.trim()?.take(64).orEmpty()
        if (clean.isEmpty()) current.remove(store) else current[store] = clean
        preferences[KEY_ACCOUNTS] = encodeAccounts(current)
    }

    suspend fun setWishlist(entries: List<WishlistEntry>) = edit { preferences ->
        preferences[KEY_WISHLIST] = encodeWishlist(entries)
    }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        try {
            dataStore.edit(block)
        } catch (error: CancellationException) {
            // Cancellation is control flow, not a failed write. Swallowing it would keep work
            // running after its scope has been cancelled.
            throw error
        } catch (_: Exception) {
            // Failing to persist a preference must never break the interaction that caused it.
        }
    }

    /**
     * Rewrites stored enum ids that no longer decode to a canonical default.
     *
     * Reading already normalises these values; doing the write as well means a bad value written by
     * an older build is fixed once instead of being carried in the preferences file forever. The
     * write goes through [edit], so a failed repair never breaks the screen showing the settings.
     */
    private suspend fun canonicalize(preferences: Preferences) {
        val theme = preferences[KEY_THEME]
        val font = preferences[KEY_FONT]
        val stores = preferences[KEY_STORES]

        val badTheme = theme != null && ThemeMode.entries.none { it.name == theme }
        // The legacy currency key is deliberately left alone: no screen reads it, so repairing it
        // would only churn storage. It still decodes to a default when AppSettings is built.
        val canonicalFont = font?.let { AppFont.fromId(it).id } ?: "inter"
        val badFont = font != null && font != canonicalFont

        val validStores = decodeSearches(stores)
            .mapNotNull { it.toIntOrNull() }
            .mapNotNull { StoreId.fromId(it) }
            .distinct()
            .map { it.id.toString() }
        val badStores = stores != null && stores != encodeStrings(validStores)

        if (!badTheme && !badFont && !badStores) return
        edit { mutable ->
            if (badTheme) mutable[KEY_THEME] = ThemeMode.SYSTEM.name
            if (badFont) mutable[KEY_FONT] = canonicalFont
            if (badStores) {
                // With no valid stores left, removing the key restores the MAJOR default.
                if (validStores.isEmpty()) mutable.remove(KEY_STORES)
                else mutable[KEY_STORES] = encodeStrings(validStores)
            }
        }
    }

    private fun Preferences.toSettings(): AppSettings {
        val stores = decodeSearches(this[KEY_STORES]).mapNotNull { it.toIntOrNull() }.mapNotNull { StoreId.fromId(it) }.toSet()
        return AppSettings(
            themeMode = this[KEY_THEME]?.let { name ->
                runCatching { ThemeMode.valueOf(name) }.getOrNull()
            } ?: ThemeMode.SYSTEM,
            // Decoded for compatibility only; no screen uses this value any more.
            currency = this[KEY_CURRENCY]?.let { code ->
                CurrencyCode.entries.firstOrNull { it.code == code }
            } ?: CurrencyCode.USD,
            accentColorHex = this[KEY_ACCENT]?.takeIf { it.isNotBlank() },
            // fromId normalises blank, unknown and legacy ids to the bundled default face.
            fontId = AppFont.fromId(this[KEY_FONT]).id,
            enabledStores = stores.takeIf { it.isNotEmpty() } ?: StoreId.MAJOR.toSet(),
            dealLimit = (this[KEY_DEAL_LIMIT] ?: AppSettings.DEFAULT_DEAL_LIMIT)
                .coerceIn(AppSettings.MIN_DEAL_LIMIT, AppSettings.MAX_DEAL_LIMIT),
            autoplayTrailers = this[KEY_AUTOPLAY] ?: false,
            preferStoreApps = this[KEY_STORE_APPS] ?: true,
            autoCheckUpdates = this[KEY_AUTO_CHECK_UPDATES] ?: false,
            dismissedUpdateVersion = this[KEY_DISMISSED_UPDATE_VERSION]?.takeIf { it.isNotBlank() },
            saleAlertsEnabled = this[KEY_SALE_ALERTS] ?: true,
            hasPromptedNotificationPermission = this[KEY_NOTIFICATION_PROMPT] ?: false,
            recentSearches = decodeSearches(this[KEY_SEARCHES]),
            linkedAccounts = decodeAccounts(this[KEY_ACCOUNTS]),
            wishlist = decodeWishlist(this[KEY_WISHLIST]),
        )
    }

    // ------------------------------------------------------------------ encoding
    //
    // Collections are stored as compact JSON strings rather than as DataStore string sets, so the
    // order is preserved (recent searches are ordered) and entries stay compact.

    private fun encodeStrings(values: List<String>): String =
        JsonArray(values.map { JsonPrimitive(it) }).toString()

    private fun decodeSearches(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            Json.parseToJsonElement(raw).let { it as? JsonArray }.orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.content }
                .filter { it.isNotBlank() }
                .take(AppSettings.MAX_RECENT_SEARCHES)
        }.getOrDefault(emptyList())
    }

    private fun encodeAccounts(accounts: Map<StoreId, String>): String =
        JsonArray(
            accounts.map { (store, name) -> JsonPrimitive("${store.id}:$name") },
        ).toString()

    private fun decodeAccounts(raw: String?): Map<StoreId, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val array = Json.parseToJsonElement(raw) as? JsonArray ?: return emptyMap()
            array.mapNotNull { element ->
                val text = (element as? JsonPrimitive)?.content ?: return@mapNotNull null
                val separator = text.indexOf(':')
                if (separator <= 0) return@mapNotNull null
                val store = StoreId.fromId(text.substring(0, separator).toIntOrNull() ?: -1)
                val name = text.substring(separator + 1).trim()
                if (store == null || name.isEmpty()) null else store to name
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun encodeWishlist(entries: List<WishlistEntry>): String =
        JsonArray(
            entries.map { entry ->
                JsonObject(
                    mapOf(
                        "k" to JsonPrimitive(entry.key),
                        "t" to JsonPrimitive(entry.titleKey),
                        "n" to JsonPrimitive(entry.title),
                        "s" to JsonPrimitive(entry.store.id),
                        "a" to (entry.appId?.let { JsonPrimitive(it) } ?: JsonPrimitive(null as String?)),
                        "g" to JsonPrimitive(entry.gogSlug),
                        "i" to JsonPrimitive(entry.thumbUrl),
                        "u" to JsonPrimitive(entry.url),
                        "d" to JsonPrimitive(entry.addedAt),
                    ),
                )
            },
        ).toString()

    private fun decodeWishlist(raw: String?): List<WishlistEntryRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = Json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
            array.mapNotNull { element ->
                val json = element as? JsonObject ?: return@mapNotNull null
                val title = json.string("n")
                val key = json.string("k")
                val titleKey = json.string("t")
                // An entry with neither key cannot be matched, so it is dropped rather than kept.
                if (key.isBlank() && titleKey.isBlank()) return@mapNotNull null
                WishlistEntryRecord(
                    key = key,
                    titleKey = titleKey.ifBlank { com.discounthunter.android.core.text.TitleKey.normalize(title) },
                    title = title.ifBlank { "Unknown title" },
                    storeId = json.int("s") ?: return@mapNotNull null,
                    appId = json.int("a"),
                    gogSlug = json.string("g"),
                    thumbUrl = json.string("i"),
                    url = json.string("u"),
                    addedAt = json.long("d") ?: 0L,
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun JsonObject.string(key: String): String =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.content.toIntOrNull() }

    /**
     * Reads an epoch-millis value.
     *
     * [int] cannot be used for these: epoch millis are around 1.7e12, well past `Int.MAX_VALUE`, so
     * `intOrNull` returns null and every stored timestamp silently became 0 — which is why
     * "Added today" never appeared on a restored wishlist and the newest-first sort degenerated to a
     * no-op.
     */
    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.let {
            it.longOrNull ?: it.content.toLongOrNull() ?: it.content.toIntOrNull()?.toLong()
        }

    private companion object {
        val KEY_THEME = stringPreferencesKey("theme_mode")
        val KEY_CURRENCY = stringPreferencesKey("currency")
        val KEY_ACCENT = stringPreferencesKey("accent_color")
        val KEY_FONT = stringPreferencesKey("font_family")
        val KEY_STORES = stringPreferencesKey("enabled_stores")
        val KEY_DEAL_LIMIT = intPreferencesKey("deal_limit")
        val KEY_AUTOPLAY = booleanPreferencesKey("autoplay_trailers")
        val KEY_STORE_APPS = booleanPreferencesKey("prefer_store_apps")
        val KEY_AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val KEY_DISMISSED_UPDATE_VERSION = stringPreferencesKey("dismissed_update_version")
        val KEY_SALE_ALERTS = booleanPreferencesKey("sale_alerts_enabled")
        val KEY_NOTIFICATION_PROMPT = booleanPreferencesKey("notification_permission_prompted")
        val KEY_SEARCHES = stringPreferencesKey("recent_searches")
        val KEY_ACCOUNTS = stringPreferencesKey("linked_accounts")
        val KEY_WISHLIST = stringPreferencesKey("wishlist")
        val KEY_ONBOARDED = booleanPreferencesKey("onboarding_complete")
    }

    /** True once the user has been through the intro pages. */
    val hasSeenIntro: Flow<Boolean> =
        dataStore.data.map { it[KEY_ONBOARDED] ?: false }
            .catch { emit(false) }

    suspend fun setIntroSeen() = edit { it[KEY_ONBOARDED] = true }

    /**
     * Wipes every stored preference: settings, recent searches, linked account names and the
     * wishlist.
     *
     * `clear()` rather than resetting key by key, so a preference added later cannot survive a
     * "delete all data" by being forgotten here. Callers that also need the caches and snapshots
     * gone go through [com.discounthunter.android.di.AppContainer.deleteAllData], because this
     * class cannot see them.
     */
    suspend fun reset() = edit { it.clear() }
}

/** Domain model -> persisted record. */
fun WishlistEntry.toRecord(): WishlistEntryRecord = WishlistEntryRecord(
    key = key,
    titleKey = titleKey,
    title = title,
    storeId = store.id,
    appId = appId,
    gogSlug = gogSlug,
    thumbUrl = thumbUrl,
    url = url,
    addedAt = addedAt,
)

/** Persisted record -> domain model. Unknown store ids fall back to Steam, the majority store. */
fun WishlistEntryRecord.toEntry(): WishlistEntry = WishlistEntry(
    key = key,
    titleKey = titleKey,
    title = title,
    store = StoreId.fromId(storeId) ?: StoreId.STEAM,
    appId = appId,
    gogSlug = gogSlug,
    thumbUrl = thumbUrl,
    url = url,
    addedAt = addedAt,
)
