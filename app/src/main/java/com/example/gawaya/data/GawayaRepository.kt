package com.example.gawaya.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import com.example.R
import com.example.gawaya.reminders.ReminderScheduler
import com.example.gawaya.reminders.SmartReminderHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

class GawayaRepository(
    private val context: Context,
    private val db: GawayaDatabase,
    val preferences: GawayaPreferences,
    val mediaStorage: MediaStorage,
    private val ocrHelper: OcrHelper
) {
    private val itemDao = db.savedItemDao()
    private val collectionDao = db.collectionDao()
    private val cardDao = db.cardDao()
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val backupManager = BackupManager(context, itemDao, collectionDao, mediaStorage)

    val mainFeed: Flow<List<SavedItemEntity>> = itemDao.observeMainFeed()
    val vaultItems: Flow<List<SavedItemEntity>> = itemDao.observeVaultItems()
    val trashItems: Flow<List<SavedItemEntity>> = itemDao.observeTrashItems()
    val allCollections: Flow<List<CollectionEntity>> = collectionDao.observeAll()
    val cards: Flow<List<CardEntity>> = cardDao.observeAll()
    val activeReminders: Flow<List<SavedItemEntity>> = itemDao.observeItemsWithAnyReminder()

    fun observeCollectionsWithCount(includeVault: Boolean): Flow<List<CollectionWithCount>> =
        collectionDao.observeCollectionsWithCount(includeVault)

    fun observeArchived(includeVault: Boolean): Flow<List<SavedItemEntity>> =
        itemDao.observeArchivedItems(includeVault)

    fun observeSmartCollection(smart: SmartCollection, includeVault: Boolean): Flow<List<SavedItemEntity>> {
        val weekAgo = System.currentTimeMillis() - (7L * 24 * 60 * 60 * 1000)
        return when (smart) {
            SmartCollection.UNCATEGORIZED -> itemDao.observeUncategorized(includeVault)
            SmartCollection.LAST_WEEK -> itemDao.observeSince(weekAgo, includeVault)
            SmartCollection.IMAGES -> itemDao.observeByType(ItemType.IMAGE.name, includeVault)
            SmartCollection.LINKS -> itemDao.observeByType(ItemType.LINK.name, includeVault)
            SmartCollection.ARCHIVE -> itemDao.observeArchivedItems(includeVault)
            SmartCollection.TRASH -> itemDao.observeTrashItems()
        }
    }

    fun observeSmartCount(smart: SmartCollection, includeVault: Boolean): Flow<Int> {
        val weekAgo = System.currentTimeMillis() - (7L * 24 * 60 * 60 * 1000)
        return when (smart) {
            SmartCollection.UNCATEGORIZED -> itemDao.observeUncategorizedCount(includeVault)
            SmartCollection.LAST_WEEK -> itemDao.observeSinceCount(weekAgo, includeVault)
            SmartCollection.IMAGES -> itemDao.observeTypeCount(ItemType.IMAGE.name, includeVault)
            SmartCollection.LINKS -> itemDao.observeTypeCount(ItemType.LINK.name, includeVault)
            SmartCollection.ARCHIVE -> itemDao.observeArchiveCount(includeVault)
            SmartCollection.TRASH -> itemDao.observeTrashCount()
        }
    }

    fun observeByCollection(collectionId: Long, includeVault: Boolean): Flow<List<SavedItemEntity>> =
        itemDao.observeByCollection(collectionId, includeVault)

    fun observeItem(id: Long): Flow<SavedItemEntity?> = itemDao.observeById(id)

    suspend fun getItemOnce(id: Long): SavedItemEntity? = withContext(Dispatchers.IO) {
        itemDao.getById(id)
    }

    fun observeActiveReminderCount(): Flow<Int> = itemDao.observeActiveReminderCount(System.currentTimeMillis())

    suspend fun countSavedSince(sinceMillis: Long): Int = withContext(Dispatchers.IO) {
        itemDao.observeSinceCount(sinceMillis, includeVault = false).first()
    }

    /**
     * Performs ultra-fast search entirely off the main thread.
     * Uses FTS4 prefix match first and merges substring fallback matches for partial Arabic words.
     */
    suspend fun search(filter: SearchFilter): List<SavedItemEntity> = withContext(Dispatchers.IO) {
        val sinceMillis = filter.period.millisBack?.let { System.currentTimeMillis() - it }
        val typeStr = filter.type?.name
        val normQuery = ArabicNormalizer.normalize(filter.query)

        if (normQuery.isEmpty()) {
            return@withContext itemDao.filterWithoutQuery(
                includeVault = filter.includeVault,
                includeArchived = filter.includeArchived,
                type = typeStr,
                collectionId = filter.collectionId,
                sinceMillis = sinceMillis
            )
        }

        val ftsQuery = ArabicNormalizer.toFtsQuery(normQuery)
        val ftsResults = if (ftsQuery.isNotEmpty()) {
            try {
                itemDao.searchFts(
                    ftsQuery = ftsQuery,
                    includeVault = filter.includeVault,
                    includeArchived = filter.includeArchived,
                    type = typeStr,
                    collectionId = filter.collectionId,
                    sinceMillis = sinceMillis
                )
            } catch (_: Throwable) {
                emptyList()
            }
        } else {
            emptyList()
        }

        val subResults = itemDao.searchSubstring(
            normQuery = normQuery,
            includeVault = filter.includeVault,
            includeArchived = filter.includeArchived,
            type = typeStr,
            collectionId = filter.collectionId,
            sinceMillis = sinceMillis
        )

        val tokenResults = if (normQuery.contains(' ')) {
            val tokens = normQuery.split(' ').filter { it.isNotEmpty() }.distinct()
            if (tokens.size >= 2) {
                var candidates: List<SavedItemEntity>? = null
                for (tok in tokens) {
                    val tokHits = itemDao.searchSubstring(
                        normQuery = tok,
                        includeVault = filter.includeVault,
                        includeArchived = filter.includeArchived,
                        type = typeStr,
                        collectionId = filter.collectionId,
                        sinceMillis = sinceMillis
                    )
                    candidates = if (candidates == null) {
                        tokHits
                    } else {
                        val hitIds = tokHits.mapTo(HashSet()) { it.id }
                        candidates.filter { it.id in hitIds }
                    }
                    if (candidates.isEmpty()) break
                }
                candidates.orEmpty()
            } else emptyList()
        } else emptyList()

        if (subResults.isEmpty() && tokenResults.isEmpty()) return@withContext ftsResults
        val seen = LinkedHashMap<Long, SavedItemEntity>(ftsResults.size + subResults.size + tokenResults.size)
        ftsResults.forEach { seen[it.id] = it }
        subResults.forEach { seen.putIfAbsent(it.id, it) }
        tokenResults.forEach { seen.putIfAbsent(it.id, it) }
        seen.values.toList()
    }

    suspend fun findDuplicateLinkId(rawText: String): Long? = withContext(Dispatchers.IO) {
        val extractedUrl = ArabicNormalizer.extractFirstUrl(rawText.trim()) ?: return@withContext null
        val hash = ArabicNormalizer.computeItemHash(ItemType.LINK.name, extractedUrl, null)
        itemDao.findActiveByHash(hash)?.id
    }

    suspend fun previewImportBackup(uri: Uri, password: String?): ImportPreview =
        backupManager.previewImportFromUri(uri, password)

    suspend fun saveTextOrLink(
        rawText: String,
        title: String = "",
        tagsRaw: String = "",
        collectionId: Long? = null,
        isVault: Boolean = false,
        reminderAt: Long? = null,
        reminderRepeat: RepeatInterval = RepeatInterval.NONE
    ): Long = withContext(Dispatchers.IO) {
        val trimmed = rawText.trim()
        val extractedUrl = ArabicNormalizer.extractFirstUrl(trimmed)
        val isLink = extractedUrl != null && (trimmed.length <= extractedUrl.length + 12 || trimmed.startsWith("http", true))
        val type = if (isLink) ItemType.LINK else ItemType.NOTE
        val domain = if (extractedUrl != null) ArabicNormalizer.extractDomain(extractedUrl) else ""
        val localized = com.example.gawaya.ui.createLocalizedContext(context, preferences.getOnce().language)
        val cleanTitle = title.trim().ifBlank {
            ArabicNormalizer.generateAutoTitle(
                type = type,
                content = trimmed,
                url = extractedUrl,
                domain = domain,
                fileName = "",
                fallbackLabel = localized.getString(R.string.type_note)
            )
        }
        val cleanTags = ArabicNormalizer.parseTags(tagsRaw).joinToString(", ")
        val now = System.currentTimeMillis()
        val hash = ArabicNormalizer.computeItemHash(type.name, if (isLink && extractedUrl != null) extractedUrl else trimmed, null)

        val entity = SavedItemEntity(
            type = type.name,
            title = cleanTitle,
            content = trimmed,
            url = extractedUrl,
            domain = domain,
            tags = cleanTags,
            collectionId = collectionId,
            isVault = isVault,
            reminderAt = reminderAt,
            reminderRepeat = reminderRepeat.name,
            contentHash = hash,
            createdAt = now,
            updatedAt = now,
            titleNorm = ArabicNormalizer.normalize(cleanTitle),
            contentNorm = ArabicNormalizer.normalize(trimmed),
            fileNameNorm = "",
            domainNorm = ArabicNormalizer.normalize(domain),
            tagsNorm = ArabicNormalizer.normalize(cleanTags),
            ocrTextNorm = ""
        )
        val id = itemDao.insert(entity)
        if (reminderAt != null && reminderAt > now) {
            ReminderScheduler.schedule(context, id, reminderAt, cleanTitle, trimmed, reminderRepeat)
        }
        id
    }

    suspend fun saveMediaUri(
        uri: Uri,
        title: String = "",
        noteContent: String = "",
        tagsRaw: String = "",
        collectionId: Long? = null,
        isVault: Boolean = false,
        reminderAt: Long? = null,
        reminderRepeat: RepeatInterval = RepeatInterval.NONE
    ): Long = withContext(Dispatchers.IO) {
        val stored = mediaStorage.importFromUri(uri)
        val itemType = mediaStorage.inferItemTypeFromMime(stored.mimeType)
        val localized = com.example.gawaya.ui.createLocalizedContext(context, preferences.getOnce().language)
        val cleanTitle = title.trim().ifBlank {
            ArabicNormalizer.generateAutoTitle(
                type = itemType,
                content = noteContent,
                url = null,
                domain = "",
                fileName = stored.originalFileName,
                fallbackLabel = localized.getString(
                    when (itemType) {
                        ItemType.IMAGE -> R.string.type_image
                        ItemType.VIDEO -> R.string.type_video
                        ItemType.FILE -> R.string.type_file
                        ItemType.LINK -> R.string.type_link
                        ItemType.NOTE -> R.string.type_note
                    }
                )
            )
        }
        val cleanTags = ArabicNormalizer.parseTags(tagsRaw).joinToString(", ")
        val now = System.currentTimeMillis()
        val hash = ArabicNormalizer.computeItemHash(itemType.name, noteContent, stored.sha256)

        val entity = SavedItemEntity(
            type = itemType.name,
            title = cleanTitle,
            content = noteContent.trim(),
            fileName = stored.originalFileName,
            mediaPath = stored.storedName,
            mimeType = stored.mimeType,
            mediaSizeBytes = stored.sizeBytes,
            tags = cleanTags,
            collectionId = collectionId,
            isVault = isVault,
            reminderAt = reminderAt,
            reminderRepeat = reminderRepeat.name,
            contentHash = hash,
            createdAt = now,
            updatedAt = now,
            titleNorm = ArabicNormalizer.normalize(cleanTitle),
            contentNorm = ArabicNormalizer.normalize(noteContent),
            fileNameNorm = ArabicNormalizer.normalize(stored.originalFileName),
            domainNorm = "",
            tagsNorm = ArabicNormalizer.normalize(cleanTags),
            ocrTextNorm = ""
        )
        val id = itemDao.insert(entity)

        if (reminderAt != null && reminderAt > now) {
            ReminderScheduler.schedule(context, id, reminderAt, cleanTitle, noteContent, reminderRepeat)
        }

        // Run on-device OCR asynchronously right after saving so UI never waits
        if (itemType == ItemType.IMAGE) {
            val file = mediaStorage.getFile(stored.storedName)
            if (file != null) {
                bgScope.launch {
                    val extracted = ocrHelper.extractText(file)
                    if (extracted.isNotBlank()) {
                        itemDao.updateOcr(
                            id = id,
                            ocrText = extracted,
                            ocrTextNorm = ArabicNormalizer.normalize(extracted),
                            updatedAt = System.currentTimeMillis()
                        )
                    }
                }
            }
        }
        id
    }

    suspend fun saveCameraFile(
        file: File,
        title: String = "",
        collectionId: Long? = null,
        isVault: Boolean = false
    ): Long = withContext(Dispatchers.IO) {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val id = saveMediaUri(uri = uri, title = title, collectionId = collectionId, isVault = isVault)
        file.delete()
        id
    }

    suspend fun updateItemDetails(
        itemId: Long,
        title: String,
        content: String,
        tagsRaw: String
    ) = withContext(Dispatchers.IO) {
        val existing = itemDao.getById(itemId) ?: return@withContext
        val cleanTags = ArabicNormalizer.parseTags(tagsRaw).joinToString(", ")
        val url = ArabicNormalizer.extractFirstUrl(content) ?: existing.url
        val domain = if (existing.type == ItemType.LINK.name) ArabicNormalizer.extractDomain(url) else existing.domain
        val cleanTitle = title.trim().ifBlank { existing.title }
        itemDao.update(
            existing.copy(
                title = cleanTitle,
                content = content.trim(),
                url = url,
                domain = domain,
                tags = cleanTags,
                updatedAt = System.currentTimeMillis(),
                titleNorm = ArabicNormalizer.normalize(cleanTitle),
                contentNorm = ArabicNormalizer.normalize(content),
                domainNorm = ArabicNormalizer.normalize(domain),
                tagsNorm = ArabicNormalizer.normalize(cleanTags)
            )
        )
    }

    suspend fun createCollection(name: String): Long = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext -1L
        val norm = ArabicNormalizer.normalize(clean)
        val existing = collectionDao.findByNameNorm(norm)
        if (existing != null) return@withContext existing.id
        collectionDao.insert(CollectionEntity(name = clean, nameNorm = norm))
    }

    suspend fun deleteCollection(collectionId: Long) = withContext(Dispatchers.IO) {
        itemDao.clearCollection(collectionId)
        collectionDao.deleteById(collectionId)
    }

    suspend fun setCollectionForIds(ids: List<Long>, collectionId: Long?) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        itemDao.setCollectionForIds(ids, collectionId, System.currentTimeMillis())
    }

    suspend fun setArchivedForIds(ids: List<Long>, archived: Boolean) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        itemDao.setArchivedForIds(ids, archived, System.currentTimeMillis())
    }

    suspend fun setVaultForIds(ids: List<Long>, isVault: Boolean) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        itemDao.setVaultForIds(ids, isVault, System.currentTimeMillis())
    }

    suspend fun setPinnedForIds(ids: List<Long>, pinned: Boolean) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        itemDao.setPinnedForIds(ids, pinned, System.currentTimeMillis())
    }

    suspend fun moveToTrash(ids: List<Long>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        ids.forEach {
            ReminderScheduler.cancel(context, it)
            SmartReminderHelper.cancelGeofence(context, it)
        }
        itemDao.softDeleteIds(ids, System.currentTimeMillis())
    }

    suspend fun restoreFromTrash(ids: List<Long>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        itemDao.restoreIds(ids, System.currentTimeMillis())
    }

    suspend fun hardDelete(ids: List<Long>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        ids.forEach { id ->
            val item = itemDao.getById(id)
            mediaStorage.deleteFile(item?.mediaPath)
            ReminderScheduler.cancel(context, id)
            SmartReminderHelper.cancelGeofence(context, id)
        }
        itemDao.hardDeleteIds(ids)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        val trash = itemDao.getAllTrashOnce()
        trash.forEach { item ->
            mediaStorage.deleteFile(item.mediaPath)
            ReminderScheduler.cancel(context, item.id)
            SmartReminderHelper.cancelGeofence(context, item.id)
        }
        itemDao.emptyTrash()
    }

    suspend fun purgeExpiredTrash() = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - (30L * 24 * 60 * 60 * 1000)
        val expired = itemDao.getExpiredTrash(cutoff)
        if (expired.isEmpty()) return@withContext
        expired.forEach { item ->
            mediaStorage.deleteFile(item.mediaPath)
            ReminderScheduler.cancel(context, item.id)
            SmartReminderHelper.cancelGeofence(context, item.id)
        }
        itemDao.hardDeleteIds(expired.map { it.id })
    }

    suspend fun setItemReminder(itemId: Long, triggerAtMillis: Long?, repeat: RepeatInterval) =
        withContext(Dispatchers.IO) {
            val item = itemDao.getById(itemId) ?: return@withContext
            SmartReminderHelper.cancelGeofence(context, itemId)
            itemDao.setReminder(itemId, triggerAtMillis, repeat.name, System.currentTimeMillis())
            if (triggerAtMillis != null && triggerAtMillis > System.currentTimeMillis()) {
                ReminderScheduler.schedule(context, itemId, triggerAtMillis, item.title, item.content, repeat)
            } else {
                ReminderScheduler.cancel(context, itemId)
            }
        }

    suspend fun setLocationReminder(
        itemId: Long,
        lat: Double,
        lon: Double,
        radiusMeters: Int,
        label: String
    ) = withContext(Dispatchers.IO) {
        if (itemDao.getById(itemId) == null) return@withContext
        ReminderScheduler.cancel(context, itemId)
        val safeRadius = radiusMeters.coerceIn(25, 10_000)
        itemDao.setLocationReminder(
            id = itemId,
            lat = lat,
            lon = lon,
            radiusMeters = safeRadius,
            label = label.trim(),
            now = System.currentTimeMillis()
        )
        SmartReminderHelper.registerGeofence(context, itemId, lat, lon, safeRadius)
    }

    suspend fun setAppOpenReminder(itemId: Long) = withContext(Dispatchers.IO) {
        if (itemDao.getById(itemId) == null) return@withContext
        ReminderScheduler.cancel(context, itemId)
        SmartReminderHelper.cancelGeofence(context, itemId)
        itemDao.setAppOpenReminder(itemId, System.currentTimeMillis())
    }

    suspend fun clearItemReminder(itemId: Long) = withContext(Dispatchers.IO) {
        ReminderScheduler.cancel(context, itemId)
        SmartReminderHelper.cancelGeofence(context, itemId)
        itemDao.clearAllReminderFields(itemId, System.currentTimeMillis())
    }

    suspend fun markReminderTriggered(itemId: Long, triggered: Boolean) = withContext(Dispatchers.IO) {
        itemDao.markReminderTriggered(itemId, triggered, System.currentTimeMillis())
    }

    suspend fun consumeDueAppOpenReminders(): List<SavedItemEntity> = withContext(Dispatchers.IO) {
        val due = itemDao.getActiveAppOpenReminders()
        val now = System.currentTimeMillis()
        due.forEach { itemDao.markReminderTriggered(it.id, true, now) }
        due
    }

    suspend fun checkAndTriggerLocationReminders(
        currentLat: Double,
        currentLon: Double
    ): List<SavedItemEntity> = withContext(Dispatchers.IO) {
        val active = itemDao.getActiveLocationReminders()
        val now = System.currentTimeMillis()
        val triggered = ArrayList<SavedItemEntity>()
        for (item in active) {
            val tLat = item.reminderLat ?: continue
            val tLon = item.reminderLon ?: continue
            val radius = item.reminderRadiusMeters ?: SmartReminderHelper.DEFAULT_RADIUS_METERS
            if (SmartReminderHelper.isInsideGeofence(currentLat, currentLon, tLat, tLon, radius)) {
                itemDao.markReminderTriggered(item.id, true, now)
                triggered.add(item.copy(reminderTriggered = true))
            }
        }
        triggered
    }

    suspend fun updateReminderOnly(itemId: Long, triggerAtMillis: Long?, repeat: RepeatInterval) =
        withContext(Dispatchers.IO) {
            itemDao.setReminder(itemId, triggerAtMillis, repeat.name, System.currentTimeMillis())
        }

    suspend fun rescheduleAllReminders() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val items = itemDao.getItemsWithReminders()
        for (item in items) {
            val trigger = item.reminderAt ?: continue
            val repeat = RepeatInterval.fromString(item.reminderRepeat)
            val next = if (trigger > now) trigger else ReminderScheduler.computeNextTriggerMillis(trigger, repeat, now)
            if (next != null) {
                itemDao.setReminder(item.id, next, repeat.name, now)
                ReminderScheduler.schedule(context, item.id, next, item.title, item.content, repeat)
            }
        }
        val locationItems = itemDao.getActiveLocationReminders()
        for (item in locationItems) {
            val lat = item.reminderLat ?: continue
            val lon = item.reminderLon ?: continue
            val radius = item.reminderRadiusMeters ?: SmartReminderHelper.DEFAULT_RADIUS_METERS
            SmartReminderHelper.registerGeofence(context, item.id, lat, lon, radius)
        }
    }

    // --- Voice Notes → Tasks ---

    suspend fun saveVoiceTasks(
        tasks: List<String>,
        rawTranscript: String,
        collectionId: Long? = null
    ): List<Long> = withContext(Dispatchers.IO) {
        val localized = com.example.gawaya.ui.createLocalizedContext(context, preferences.getOnce().language)
        val voiceTag = localized.getString(R.string.voice_note_tag)
        val ids = ArrayList<Long>(tasks.size)
        val now = System.currentTimeMillis()
        tasks.forEachIndexed { idx, taskText ->
            val clean = taskText.trim()
            if (clean.isNotEmpty()) {
                val content = if (rawTranscript.isNotBlank() && tasks.size > 1) {
                    clean
                } else {
                    clean.ifBlank { rawTranscript.trim() }
                }
                val hash = ArabicNormalizer.computeItemHash(
                    ItemType.NOTE.name,
                    "$content|voice|$now|$idx",
                    null
                )
                val title = clean.take(64)
                val entity = SavedItemEntity(
                    type = ItemType.NOTE.name,
                    title = title,
                    content = content,
                    tags = voiceTag,
                    collectionId = collectionId,
                    contentHash = hash,
                    createdAt = now - idx,
                    updatedAt = now - idx,
                    titleNorm = ArabicNormalizer.normalize(title),
                    contentNorm = ArabicNormalizer.normalize(content),
                    tagsNorm = ArabicNormalizer.normalize(voiceTag)
                )
                ids.add(itemDao.insert(entity))
            }
        }
        ids
    }

    suspend fun saveAudioFallbackFile(
        audioFile: File,
        noteText: String = "",
        collectionId: Long? = null
    ): Long = withContext(Dispatchers.IO) {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            audioFile
        )
        val localized = com.example.gawaya.ui.createLocalizedContext(context, preferences.getOnce().language)
        val fallbackTitle = localized.getString(R.string.voice_audio_fallback_title)
        val voiceTag = localized.getString(R.string.voice_note_tag)
        val body = noteText.ifBlank { localized.getString(R.string.voice_audio_fallback_body) }
        val id = saveMediaUri(
            uri = uri,
            title = fallbackTitle,
            noteContent = body,
            tagsRaw = voiceTag,
            collectionId = collectionId
        )
        audioFile.delete()
        id
    }

    // --- Card Wallet CRUD ---

    suspend fun saveCard(
        existingId: Long = 0L,
        name: String,
        cardType: CardType,
        codeText: String,
        barcodeFormat: CardBarcodeFormat,
        frontImagePath: String?,
        backImagePath: String?
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (existingId > 0L) {
            val prev = cardDao.getById(existingId)
            if (prev != null) {
                if (prev.frontImagePath != null && prev.frontImagePath != frontImagePath) {
                    mediaStorage.deleteFile(prev.frontImagePath)
                }
                if (prev.backImagePath != null && prev.backImagePath != backImagePath) {
                    mediaStorage.deleteFile(prev.backImagePath)
                }
                cardDao.update(
                    prev.copy(
                        name = name.trim(),
                        cardType = cardType.name,
                        codeText = codeText.trim(),
                        barcodeFormat = barcodeFormat.name,
                        frontImagePath = frontImagePath,
                        backImagePath = backImagePath,
                        updatedAt = now
                    )
                )
                return@withContext existingId
            }
        }
        cardDao.insert(
            CardEntity(
                name = name.trim(),
                cardType = cardType.name,
                codeText = codeText.trim(),
                barcodeFormat = barcodeFormat.name,
                frontImagePath = frontImagePath,
                backImagePath = backImagePath,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun importCardImage(uri: Uri): String = withContext(Dispatchers.IO) {
        mediaStorage.importFromUri(uri).storedName
    }

    suspend fun deleteCard(cardId: Long) = withContext(Dispatchers.IO) {
        val card = cardDao.getById(cardId)
        if (card != null) {
            mediaStorage.deleteFile(card.frontImagePath)
            mediaStorage.deleteFile(card.backImagePath)
            cardDao.deleteById(cardId)
        }
    }

    suspend fun eraseEverything() = withContext(Dispatchers.IO) {
        itemDao.getItemsWithReminders().forEach { ReminderScheduler.cancel(context, it.id) }
        itemDao.getActiveLocationReminders().forEach { SmartReminderHelper.cancelGeofence(context, it.id) }
        com.example.gawaya.reminders.WeeklySummaryScheduler.cancel(context)
        itemDao.deleteAll()
        collectionDao.deleteAll()
        cardDao.deleteAll()
        mediaStorage.clearAll()
        preferences.clearAllForErase()
        com.example.gawaya.tile.GawayaTileService.requestTileRefresh(context)
    }

    suspend fun getStorageStats(): StorageStats = mediaStorage.calculateStorageStats()

    /**
     * Inserts 5 varied sample items (2 notes, 2 links, 1 offline image with thumbnail & OCR text)
     * strictly for debug builds to help preview every screen without typing manually.
     */
    suspend fun seedDebugSampleData() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val uniqueSuffix = UUID.randomUUID().toString().take(8)

        val readingColId = createCollection("قراءة ومراجع").takeIf { it > 0L }

        val note1Title = "خطة القراءة والأفكار"
        val note1Content = "قراءة فصل واحد كل يوم قبل النوم، وتدوين أهم الأفكار في جوايا."
        val note1Tags = "قراءة, أفكار"
        itemDao.insert(
            SavedItemEntity(
                type = ItemType.NOTE.name,
                title = note1Title,
                content = note1Content,
                tags = note1Tags,
                collectionId = readingColId,
                contentHash = ArabicNormalizer.sha256("seed_note1_${now}_$uniqueSuffix".toByteArray()),
                createdAt = now - 60_000L,
                updatedAt = now - 60_000L,
                titleNorm = ArabicNormalizer.normalize(note1Title),
                contentNorm = ArabicNormalizer.normalize(note1Content),
                tagsNorm = ArabicNormalizer.normalize(note1Tags)
            )
        )

        val note2Title = "مقاضي البيت الأسبوعية"
        val note2Content = "قهوة عربية، تمر، لبن، خبز بلدي، وزيت زيتون."
        val note2Tags = "البيت, مشتريات"
        itemDao.insert(
            SavedItemEntity(
                type = ItemType.NOTE.name,
                title = note2Title,
                content = note2Content,
                tags = note2Tags,
                contentHash = ArabicNormalizer.sha256("seed_note2_${now}_$uniqueSuffix".toByteArray()),
                createdAt = now - 120_000L,
                updatedAt = now - 120_000L,
                titleNorm = ArabicNormalizer.normalize(note2Title),
                contentNorm = ArabicNormalizer.normalize(note2Content),
                tagsNorm = ArabicNormalizer.normalize(note2Tags)
            )
        )

        val link1Url = "https://www.youtube.com/watch?v=gawaya_demo"
        val link1Title = "ملخص تنظيم الملاحظات الشخصية"
        val link1Domain = ArabicNormalizer.extractDomain(link1Url)
        val link1Tags = "فيديو, تعلم"
        itemDao.insert(
            SavedItemEntity(
                type = ItemType.LINK.name,
                title = link1Title,
                content = link1Url,
                url = link1Url,
                domain = link1Domain,
                tags = link1Tags,
                collectionId = readingColId,
                contentHash = ArabicNormalizer.sha256("seed_link1_${now}_$uniqueSuffix".toByteArray()),
                createdAt = now - 180_000L,
                updatedAt = now - 180_000L,
                titleNorm = ArabicNormalizer.normalize(link1Title),
                contentNorm = ArabicNormalizer.normalize(link1Url),
                domainNorm = ArabicNormalizer.normalize(link1Domain),
                tagsNorm = ArabicNormalizer.normalize(link1Tags)
            )
        )

        val link2Url = "https://example.org/guides/arabic-typography.pdf"
        val link2Title = "دليل الخط العربي والهوية البصرية"
        val link2Domain = ArabicNormalizer.extractDomain(link2Url)
        val link2Tags = "تصميم"
        itemDao.insert(
            SavedItemEntity(
                type = ItemType.LINK.name,
                title = link2Title,
                content = link2Url,
                url = link2Url,
                domain = link2Domain,
                tags = link2Tags,
                contentHash = ArabicNormalizer.sha256("seed_link2_${now}_$uniqueSuffix".toByteArray()),
                createdAt = now - 240_000L,
                updatedAt = now - 240_000L,
                titleNorm = ArabicNormalizer.normalize(link2Title),
                contentNorm = ArabicNormalizer.normalize(link2Url),
                domainNorm = ArabicNormalizer.normalize(link2Domain),
                tagsNorm = ArabicNormalizer.normalize(link2Tags)
            )
        )

        val bmp = Bitmap.createBitmap(640, 420, Bitmap.Config.ARGB_8888)
        val pngBytes = try {
            val canvas = Canvas(bmp)
            canvas.drawColor(0xFFFCFAF4.toInt())
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF3D4B2F.toInt()
            }
            canvas.drawRect(0f, 0f, 640f, 92f, headerPaint)
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFE3DDCE.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 4f
            }
            canvas.drawRect(2f, 2f, 638f, 418f, borderPaint)
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFCFAF4.toInt()
                textSize = 34f
            }
            canvas.drawText("Gawaya", 36f, 58f, titlePaint)
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF1F2118.toInt()
                textSize = 28f
            }
            canvas.drawText("صورة بطاقة مرجعية — 2026", 36f, 175f, bodyPaint)
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF5C604E.toInt()
                textSize = 22f
            }
            canvas.drawText("Offline private note & OCR sample", 36f, 235f, subPaint)
            ByteArrayOutputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                out.toByteArray()
            }
        } finally {
            bmp.recycle()
        }

        val storedImageName = mediaStorage.writeBytes(pngBytes)
        mediaStorage.ensureThumbnail(storedImageName)
        val imageTitle = "صورة بطاقة مرجعية"
        val imageContent = "صورة توضيحية محفوظة محليًا لتجربة العرض والتكبير والبحث."
        val imageOcr = "ملاحظة مصوّرة من جوايا\nمرجع سريع للقراءة — 2026"
        val imageTags = "صورة, مرجع"
        itemDao.insert(
            SavedItemEntity(
                type = ItemType.IMAGE.name,
                title = imageTitle,
                content = imageContent,
                fileName = "gawaya_sample_card.png",
                mediaPath = storedImageName,
                mimeType = "image/png",
                mediaSizeBytes = pngBytes.size.toLong(),
                tags = imageTags,
                ocrText = imageOcr,
                contentHash = ArabicNormalizer.sha256("seed_image_${now}_$uniqueSuffix".toByteArray()),
                createdAt = now - 300_000L,
                updatedAt = now - 300_000L,
                titleNorm = ArabicNormalizer.normalize(imageTitle),
                contentNorm = ArabicNormalizer.normalize(imageContent),
                fileNameNorm = ArabicNormalizer.normalize("gawaya_sample_card.png"),
                tagsNorm = ArabicNormalizer.normalize(imageTags),
                ocrTextNorm = ArabicNormalizer.normalize(imageOcr)
            )
        )
    }
}
