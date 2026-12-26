package com.example.gawaya.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.gawayaDataStore: DataStore<Preferences> by preferencesDataStore(name = "gawaya_prefs")

data class AppPrefs(
    val onboardingDone: Boolean = false,
    val language: AppLanguage = AppLanguage.AR,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val bubbleEnabled: Boolean = false,
    val autoBackupFolderUri: String? = null,
    val lastAutoBackupDate: String? = null,
    val autoBackupBroken: Boolean = false,
    val sortOrder: SortOrder = SortOrder.NEWEST,
    val dismissedHints: Set<String> = emptySet(),
    val recentSearches: List<String> = emptyList(),
    val vaultLockDelay: VaultLockDelay = VaultLockDelay.THIRTY_SECONDS,
    val quickTileEnabled: Boolean = false,
    val weeklySummaryEnabled: Boolean = false
)

class GawayaPreferences(private val context: Context) {

    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BUBBLE_ENABLED = booleanPreferencesKey("bubble_enabled")
        val AUTO_BACKUP_FOLDER_URI = stringPreferencesKey("auto_backup_folder_uri")
        val LAST_AUTO_BACKUP_DATE = stringPreferencesKey("last_auto_backup_date")
        val AUTO_BACKUP_BROKEN = booleanPreferencesKey("auto_backup_broken")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val DISMISSED_HINTS = stringSetPreferencesKey("dismissed_hints")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val VAULT_LOCK_DELAY = stringPreferencesKey("vault_lock_delay")
        val QUICK_TILE_ENABLED = booleanPreferencesKey("quick_tile_enabled")
        val WEEKLY_SUMMARY_ENABLED = booleanPreferencesKey("weekly_summary_enabled")
    }

    val prefs: Flow<AppPrefs> = context.gawayaDataStore.data.map { p ->
        val recentRaw = p[Keys.RECENT_SEARCHES].orEmpty()
        val recentList = if (recentRaw.isBlank()) {
            emptyList()
        } else {
            recentRaw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        }
        AppPrefs(
            onboardingDone = p[Keys.ONBOARDING_DONE] ?: false,
            language = AppLanguage.fromCode(p[Keys.LANGUAGE] ?: AppLanguage.AR.code),
            themeMode = ThemeMode.fromString(p[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name),
            bubbleEnabled = p[Keys.BUBBLE_ENABLED] ?: false,
            autoBackupFolderUri = p[Keys.AUTO_BACKUP_FOLDER_URI],
            lastAutoBackupDate = p[Keys.LAST_AUTO_BACKUP_DATE],
            autoBackupBroken = p[Keys.AUTO_BACKUP_BROKEN] ?: false,
            sortOrder = SortOrder.fromString(p[Keys.SORT_ORDER]),
            dismissedHints = p[Keys.DISMISSED_HINTS] ?: emptySet(),
            recentSearches = recentList,
            vaultLockDelay = VaultLockDelay.fromString(p[Keys.VAULT_LOCK_DELAY] ?: VaultLockDelay.THIRTY_SECONDS.name),
            quickTileEnabled = p[Keys.QUICK_TILE_ENABLED] ?: false,
            weeklySummaryEnabled = p[Keys.WEEKLY_SUMMARY_ENABLED] ?: false
        )
    }

    suspend fun getOnce(): AppPrefs = prefs.first()

    suspend fun setOnboardingDone(done: Boolean) {
        context.gawayaDataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.gawayaDataStore.edit { it[Keys.LANGUAGE] = language.code }
        com.example.gawaya.ui.GawayaLocaleHelper.saveLanguageSync(context, language)
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        context.gawayaDataStore.edit { it[Keys.THEME_MODE] = themeMode.name }
    }

    suspend fun setBubbleEnabled(enabled: Boolean) {
        context.gawayaDataStore.edit { it[Keys.BUBBLE_ENABLED] = enabled }
    }

    suspend fun setAutoBackupFolder(uri: String?) {
        context.gawayaDataStore.edit {
            if (uri == null) it.remove(Keys.AUTO_BACKUP_FOLDER_URI)
            else it[Keys.AUTO_BACKUP_FOLDER_URI] = uri
            // A freshly picked folder clears the "access lost" warning.
            if (uri != null) it[Keys.AUTO_BACKUP_BROKEN] = false
        }
    }

    /**
     * True when the configured backup folder can no longer be written (permission revoked,
     * folder deleted, or SD card removed) so Settings can say so instead of showing a stale date.
     */
    suspend fun setAutoBackupBroken(broken: Boolean) {
        context.gawayaDataStore.edit { it[Keys.AUTO_BACKUP_BROKEN] = broken }
    }

    suspend fun setSortOrder(order: SortOrder) {
        context.gawayaDataStore.edit { it[Keys.SORT_ORDER] = order.name }
    }

    suspend fun setLastAutoBackupDate(dateIso: String?) {
        context.gawayaDataStore.edit {
            if (dateIso == null) it.remove(Keys.LAST_AUTO_BACKUP_DATE)
            else it[Keys.LAST_AUTO_BACKUP_DATE] = dateIso
        }
    }

    suspend fun dismissHint(hintKey: String) {
        context.gawayaDataStore.edit { p ->
            val current = p[Keys.DISMISSED_HINTS] ?: emptySet()
            p[Keys.DISMISSED_HINTS] = current + hintKey
        }
    }

    suspend fun addRecentSearch(query: String) {
        val clean = query.replace('\n', ' ').trim()
        if (clean.length < 2) return
        context.gawayaDataStore.edit { p ->
            val current = p[Keys.RECENT_SEARCHES]
                .orEmpty()
                .split('\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals(clean, ignoreCase = true) }
            val updated = (listOf(clean) + current).take(8)
            p[Keys.RECENT_SEARCHES] = updated.joinToString("\n")
        }
    }

    suspend fun clearRecentSearches() {
        context.gawayaDataStore.edit { p ->
            p.remove(Keys.RECENT_SEARCHES)
        }
    }

    suspend fun setVaultLockDelay(delay: VaultLockDelay) {
        context.gawayaDataStore.edit { it[Keys.VAULT_LOCK_DELAY] = delay.name }
    }

    suspend fun setQuickTileEnabled(enabled: Boolean) {
        context.gawayaDataStore.edit { it[Keys.QUICK_TILE_ENABLED] = enabled }
    }

    suspend fun setWeeklySummaryEnabled(enabled: Boolean) {
        context.gawayaDataStore.edit { it[Keys.WEEKLY_SUMMARY_ENABLED] = enabled }
    }

    suspend fun clearAllForErase() {
        context.gawayaDataStore.edit { p ->
            p.remove(Keys.AUTO_BACKUP_FOLDER_URI)
            p.remove(Keys.LAST_AUTO_BACKUP_DATE)
            p.remove(Keys.BUBBLE_ENABLED)
            p.remove(Keys.DISMISSED_HINTS)
            p.remove(Keys.RECENT_SEARCHES)
            p.remove(Keys.VAULT_LOCK_DELAY)
            p.remove(Keys.QUICK_TILE_ENABLED)
            p.remove(Keys.WEEKLY_SUMMARY_ENABLED)
        }
    }
}
