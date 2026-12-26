package com.example.gawaya.ui

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.gawaya.data.AppLanguage
import com.example.gawaya.data.AppPrefs
import com.example.gawaya.data.BackupManager
import com.example.gawaya.data.CardBarcodeFormat
import com.example.gawaya.data.CardEntity
import com.example.gawaya.data.CardType
import com.example.gawaya.data.CollectionWithCount
import com.example.gawaya.data.GawayaRepository
import com.example.gawaya.data.ImportPreview
import com.example.gawaya.data.ImportResult
import com.example.gawaya.data.ItemType
import com.example.gawaya.data.RepeatInterval
import com.example.gawaya.data.SortOrder
import com.example.gawaya.data.SavedItemEntity
import com.example.gawaya.data.SearchFilter
import com.example.gawaya.data.SearchPeriod
import com.example.gawaya.data.SmartCollection
import com.example.gawaya.data.StorageStats
import com.example.gawaya.data.ThemeMode
import com.example.gawaya.data.VaultLockDelay
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import android.net.Uri
import kotlinx.coroutines.ExperimentalCoroutinesApi

data class SmartCollectionCounts(
    val uncategorized: Int = 0,
    val lastWeek: Int = 0,
    val images: Int = 0,
    val links: Int = 0,
    val archive: Int = 0,
    val trash: Int = 0
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class GawayaViewModel(val repository: GawayaRepository) : ViewModel() {

    val prefs: StateFlow<AppPrefs> = repository.preferences.prefs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppPrefs())

    private val _vaultUnlocked = MutableStateFlow(false)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()
    private var backgroundEnteredAt: Long? = null

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedType = MutableStateFlow<ItemType?>(null)
    val selectedType: StateFlow<ItemType?> = _selectedType.asStateFlow()

    private val _selectedPeriod = MutableStateFlow(SearchPeriod.ANY)
    val selectedPeriod: StateFlow<SearchPeriod> = _selectedPeriod.asStateFlow()

    private val _selectedCollectionFilter = MutableStateFlow<Long?>(null)
    val selectedCollectionFilter: StateFlow<Long?> = _selectedCollectionFilter.asStateFlow()

    private val _includeArchivedInSearch = MutableStateFlow(true)
    val includeArchivedInSearch: StateFlow<Boolean> = _includeArchivedInSearch.asStateFlow()

    private val _filterRowExpanded = MutableStateFlow(false)
    val filterRowExpanded: StateFlow<Boolean> = _filterRowExpanded.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _searchResults = MutableStateFlow<List<SavedItemEntity>>(emptyList())
    val searchResults: StateFlow<List<SavedItemEntity>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val messages: SharedFlow<Int> = _messages.asSharedFlow()

    val mainFeed: StateFlow<List<SavedItemEntity>> = repository.mainFeed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vaultItems: StateFlow<List<SavedItemEntity>> = repository.vaultItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val collectionsWithCount: StateFlow<List<CollectionWithCount>> = _vaultUnlocked
        .flatMapLatest { unlocked -> repository.observeCollectionsWithCount(unlocked) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allCollections = repository.allCollections
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeReminderCount: StateFlow<Int> = repository.observeActiveReminderCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val activeReminders: StateFlow<List<SavedItemEntity>> = repository.activeReminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cards: StateFlow<List<CardEntity>> = repository.cards
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pendingAppOpenReminders = MutableStateFlow<List<SavedItemEntity>>(emptyList())
    val pendingAppOpenReminders: StateFlow<List<SavedItemEntity>> = _pendingAppOpenReminders.asStateFlow()

    private val _pendingLocationAlerts = MutableStateFlow<List<SavedItemEntity>>(emptyList())
    val pendingLocationAlerts: StateFlow<List<SavedItemEntity>> = _pendingLocationAlerts.asStateFlow()

    val smartCounts: StateFlow<SmartCollectionCounts> = _vaultUnlocked
        .flatMapLatest { unlocked ->
            combine(
                repository.observeSmartCount(SmartCollection.UNCATEGORIZED, unlocked),
                repository.observeSmartCount(SmartCollection.LAST_WEEK, unlocked),
                repository.observeSmartCount(SmartCollection.IMAGES, unlocked),
                repository.observeSmartCount(SmartCollection.LINKS, unlocked),
                repository.observeSmartCount(SmartCollection.ARCHIVE, unlocked),
                repository.observeSmartCount(SmartCollection.TRASH, unlocked)
            ) { values ->
                SmartCollectionCounts(
                    uncategorized = values[0],
                    lastWeek = values[1],
                    images = values[2],
                    links = values[3],
                    archive = values[4],
                    trash = values[5]
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SmartCollectionCounts())

    init {
        // Instant search with 150ms debounce off the main thread
        viewModelScope.launch {
            val baseFilter = combine(
                _searchQuery,
                _selectedType,
                _selectedPeriod,
                _selectedCollectionFilter
            ) { q, type, period, colId ->
                SearchFilter(
                    query = q,
                    type = type,
                    collectionId = colId,
                    period = period
                )
            }
            combine(
                baseFilter,
                _vaultUnlocked,
                _includeArchivedInSearch
            ) { base, unlocked, includeArch ->
                base.copy(
                    includeVault = unlocked,
                    includeArchived = includeArch
                )
            }
                .debounce(150L)
                .collect { filter ->
                    val hasFilter = filter.query.isNotBlank() ||
                        filter.type != null ||
                        filter.period != SearchPeriod.ANY ||
                        filter.collectionId != null
                    if (!hasFilter) {
                        _isSearching.value = false
                        _searchResults.value = emptyList()
                    } else {
                        _isSearching.value = true
                        _searchResults.value = repository.search(filter)
                    }
                }
        }
        refreshStorageStats()
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun setFilterType(type: ItemType?) {
        _selectedType.value = type
    }

    fun setFilterPeriod(period: SearchPeriod) {
        _selectedPeriod.value = period
    }

    fun setFilterCollection(collectionId: Long?) {
        _selectedCollectionFilter.value = collectionId
    }

    fun setIncludeArchivedInSearch(include: Boolean) {
        _includeArchivedInSearch.value = include
    }

    fun commitRecentSearch(query: String) {
        viewModelScope.launch {
            repository.preferences.addRecentSearch(query)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            repository.preferences.clearRecentSearches()
        }
    }

    fun toggleFilterRow() {
        _filterRowExpanded.update { !it }
    }

    fun clearSearchAndFilters() {
        _searchQuery.value = ""
        _selectedType.value = null
        _selectedPeriod.value = SearchPeriod.ANY
        _selectedCollectionFilter.value = null
        _filterRowExpanded.value = false
    }

    fun toggleSelection(id: Long) {
        _selectedIds.update { set ->
            if (id in set) set - id else set + id
        }
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun selectAll(ids: List<Long>) {
        _selectedIds.value = ids.toSet()
    }

    fun unlockVault() {
        _vaultUnlocked.value = true
        backgroundEnteredAt = null
    }

    fun lockVault() {
        _vaultUnlocked.value = false
        backgroundEnteredAt = null
    }

    fun onAppBackground() {
        val delay = prefs.value.vaultLockDelay
        if (_vaultUnlocked.value) {
            if (delay == VaultLockDelay.IMMEDIATE) {
                _vaultUnlocked.value = false
                backgroundEnteredAt = null
            } else {
                backgroundEnteredAt = SystemClock.elapsedRealtime()
            }
        }
    }

    fun onAppForeground() {
        val leftAt = backgroundEnteredAt
        if (_vaultUnlocked.value && leftAt != null) {
            val elapsed = SystemClock.elapsedRealtime() - leftAt
            if (shouldLockAfterBackground(elapsed, prefs.value.vaultLockDelay)) {
                _vaultUnlocked.value = false
            }
        }
        backgroundEnteredAt = null
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageStats.value = repository.getStorageStats()
        }
    }

    fun triggerRefreshSearch() {
        viewModelScope.launch {
            val hasFilter = _searchQuery.value.isNotBlank() ||
                _selectedType.value != null ||
                _selectedPeriod.value != SearchPeriod.ANY ||
                _selectedCollectionFilter.value != null
            if (hasFilter) {
                _searchResults.value = repository.search(
                    SearchFilter(
                        query = _searchQuery.value,
                        type = _selectedType.value,
                        collectionId = _selectedCollectionFilter.value,
                        period = _selectedPeriod.value,
                        includeVault = _vaultUnlocked.value,
                        includeArchived = _includeArchivedInSearch.value
                    )
                )
            }
        }
    }

    fun completeOnboarding(language: AppLanguage) {
        viewModelScope.launch {
            repository.preferences.setLanguage(language)
            repository.preferences.setOnboardingDone(true)
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { repository.preferences.setLanguage(language) }
    }

    fun setThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch { repository.preferences.setThemeMode(themeMode) }
    }

    fun setVaultLockDelay(delay: VaultLockDelay) {
        viewModelScope.launch { repository.preferences.setVaultLockDelay(delay) }
    }

    fun setBubbleEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.preferences.setBubbleEnabled(enabled) }
    }

    fun setQuickTileEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.preferences.setQuickTileEnabled(enabled) }
    }

    fun setWeeklySummaryEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.preferences.setWeeklySummaryEnabled(enabled) }
    }

    fun setAutoBackupFolder(uri: String?) {
        viewModelScope.launch {
            repository.preferences.setAutoBackupFolder(uri)
            if (uri != null) {
                repository.backupManager.runDailyAutoBackupIfNeeded(repository.preferences)
            }
        }
    }

    fun backupNow(onResult: (BackupManager.ManualBackupResult) -> Unit) {
        viewModelScope.launch {
            val result = repository.backupManager.runManualBackup(repository.preferences)
            onResult(result)
        }
    }

    fun dismissHint(key: String) {
        viewModelScope.launch { repository.preferences.dismissHint(key) }
    }

    fun createCollection(name: String) {
        viewModelScope.launch { repository.createCollection(name) }
    }

    fun deleteCollection(id: Long) {
        viewModelScope.launch { repository.deleteCollection(id) }
    }

    fun assignCollectionToSelection(collectionId: Long?) {
        val ids = _selectedIds.value.toList()
        viewModelScope.launch {
            repository.setCollectionForIds(ids, collectionId)
            clearSelection()
            triggerRefreshSearch()
        }
    }

    fun archiveSelection() {
        val ids = _selectedIds.value.toList()
        viewModelScope.launch {
            repository.setArchivedForIds(ids, true)
            clearSelection()
            triggerRefreshSearch()
        }
    }

    fun moveSelectionToVault() {
        val ids = _selectedIds.value.toList()
        viewModelScope.launch {
            repository.setVaultForIds(ids, true)
            clearSelection()
            triggerRefreshSearch()
        }
    }

    fun deleteSelectionToTrash() {
        val ids = _selectedIds.value.toList()
        viewModelScope.launch {
            repository.moveToTrash(ids)
            clearSelection()
            triggerRefreshSearch()
        }
    }

    suspend fun checkDuplicateLink(rawText: String): Long? =
        repository.findDuplicateLinkId(rawText)

    fun saveTextOrLink(
        content: String,
        title: String,
        tagsRaw: String,
        collectionId: Long?,
        isVault: Boolean,
        reminderAt: Long?,
        repeat: RepeatInterval,
        onSaved: ((Long) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val id = repository.saveTextOrLink(content, title, tagsRaw, collectionId, isVault, reminderAt, repeat)
            refreshStorageStats()
            triggerRefreshSearch()
            onSaved?.invoke(id)
        }
    }

    fun importMediaBatch(uris: List<Uri>, collectionId: Long? = null, isVault: Boolean = false) {
        viewModelScope.launch {
            uris.forEach { uri ->
                runCatching {
                    repository.saveMediaUri(uri = uri, collectionId = collectionId, isVault = isVault)
                }
            }
            refreshStorageStats()
            triggerRefreshSearch()
        }
    }

    fun updateItem(id: Long, title: String, content: String, tagsRaw: String) {
        viewModelScope.launch {
            repository.updateItemDetails(id, title, content, tagsRaw)
            triggerRefreshSearch()
        }
    }

    /** Creates the personal folder on first use, then files the item inside it. */
    fun createCollectionAndAssign(itemId: Long, name: String) {
        viewModelScope.launch {
            val collectionId = repository.createCollection(name)
            repository.setCollectionForIds(listOf(itemId), collectionId)
            triggerRefreshSearch()
        }
    }

    fun setItemCollection(id: Long, collectionId: Long?) {
        viewModelScope.launch {
            repository.setCollectionForIds(listOf(id), collectionId)
            triggerRefreshSearch()
        }
    }

    fun setItemArchived(id: Long, archived: Boolean) {
        viewModelScope.launch {
            repository.setArchivedForIds(listOf(id), archived)
            triggerRefreshSearch()
        }
    }

    fun setItemPinned(id: Long, pinned: Boolean) {
        viewModelScope.launch {
            repository.setPinnedForIds(listOf(id), pinned)
            triggerRefreshSearch()
        }
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { repository.preferences.setSortOrder(order) }
    }

    fun setItemVault(id: Long, isVault: Boolean) {
        viewModelScope.launch {
            repository.setVaultForIds(listOf(id), isVault)
            triggerRefreshSearch()
        }
    }

    fun setItemReminder(id: Long, triggerAt: Long?, repeat: RepeatInterval) {
        viewModelScope.launch {
            repository.setItemReminder(id, triggerAt, repeat)
        }
    }

    fun setItemLocationReminder(
        id: Long,
        lat: Double,
        lon: Double,
        radiusMeters: Int,
        label: String
    ) {
        viewModelScope.launch {
            repository.setLocationReminder(id, lat, lon, radiusMeters, label)
        }
    }

    fun setItemAppOpenReminder(id: Long) {
        viewModelScope.launch {
            repository.setAppOpenReminder(id)
        }
    }

    fun clearItemReminder(id: Long) {
        viewModelScope.launch {
            repository.clearItemReminder(id)
        }
    }

    fun checkSmartRemindersOnForeground(context: android.content.Context) {
        viewModelScope.launch {
            val appOpenDue = repository.consumeDueAppOpenReminders()
            if (appOpenDue.isNotEmpty()) {
                _pendingAppOpenReminders.value = appOpenDue
            }
            val locationDue = com.example.gawaya.reminders.SmartReminderHelper
                .checkForegroundLocationReminders(context.applicationContext, repository)
            if (locationDue.isNotEmpty()) {
                _pendingLocationAlerts.value = locationDue
            }
        }
    }

    fun dismissPendingAppOpenReminders() {
        _pendingAppOpenReminders.value = emptyList()
    }

    fun dismissPendingLocationAlerts() {
        _pendingLocationAlerts.value = emptyList()
    }

    fun saveVoiceTasks(tasks: List<String>, rawTranscript: String, onDone: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val ids = repository.saveVoiceTasks(tasks, rawTranscript)
            refreshStorageStats()
            triggerRefreshSearch()
            onDone(ids.size)
        }
    }

    fun saveVoiceAudioFallback(audioFile: java.io.File, onDone: (Long?) -> Unit = {}) {
        viewModelScope.launch {
            val id = runCatching { repository.saveAudioFallbackFile(audioFile) }.getOrNull()
            refreshStorageStats()
            triggerRefreshSearch()
            onDone(id)
        }
    }

    fun saveCard(
        existingId: Long = 0L,
        name: String,
        cardType: CardType,
        codeText: String,
        barcodeFormat: CardBarcodeFormat,
        frontImagePath: String?,
        backImagePath: String?,
        onDone: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val id = repository.saveCard(
                existingId = existingId,
                name = name,
                cardType = cardType,
                codeText = codeText,
                barcodeFormat = barcodeFormat,
                frontImagePath = frontImagePath,
                backImagePath = backImagePath
            )
            refreshStorageStats()
            onDone(id)
        }
    }

    fun deleteCard(cardId: Long) {
        viewModelScope.launch {
            repository.deleteCard(cardId)
            refreshStorageStats()
        }
    }

    fun moveItemToTrash(id: Long) {
        viewModelScope.launch {
            repository.moveToTrash(listOf(id))
            refreshStorageStats()
            triggerRefreshSearch()
        }
    }

    fun restoreItemFromTrash(id: Long) {
        viewModelScope.launch {
            repository.restoreFromTrash(listOf(id))
            refreshStorageStats()
        }
    }

    fun hardDeleteItem(id: Long) {
        viewModelScope.launch {
            repository.hardDelete(listOf(id))
            refreshStorageStats()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            repository.emptyTrash()
            refreshStorageStats()
        }
    }

    fun seedDebugSampleData() {
        if (!BuildConfig.DEBUG) return
        viewModelScope.launch {
            repository.seedDebugSampleData()
            refreshStorageStats()
            triggerRefreshSearch()
        }
    }

    fun eraseEverything(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.eraseEverything()
            lockVault()
            clearSearchAndFilters()
            clearSelection()
            refreshStorageStats()
            onDone()
        }
    }

    suspend fun exportBackup(uri: Uri, password: String?) {
        repository.backupManager.exportToUri(uri, password)
    }

    suspend fun isBackupEncrypted(uri: Uri): Boolean =
        repository.backupManager.peekIsEncrypted(uri)

    suspend fun previewImportBackup(uri: Uri, password: String?): ImportPreview =
        repository.previewImportBackup(uri, password)

    suspend fun importBackup(uri: Uri, password: String?): ImportResult {
        val result = repository.backupManager.importFromUri(uri, password)
        refreshStorageStats()
        triggerRefreshSearch()
        return result
    }

    companion object {
        fun shouldLockAfterBackground(elapsedMillis: Long, delay: VaultLockDelay): Boolean {
            return delay == VaultLockDelay.IMMEDIATE || elapsedMillis >= delay.millis
        }
    }

    class Factory(private val repository: GawayaRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GawayaViewModel(repository) as T
        }
    }
}
