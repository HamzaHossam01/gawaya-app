package com.example.gawaya.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class CollectionWithCount(
    val id: Long,
    val name: String,
    val itemCount: Int
)

@Dao
interface CollectionDao {
    @Query(
        """
        SELECT c.id, c.name, COUNT(i.id) AS itemCount
        FROM collections c
        LEFT JOIN saved_items i
          ON i.collectionId = c.id
         AND i.deletedAt IS NULL
         AND i.isArchived = 0
         AND (:includeVault = 1 OR i.isVault = 0)
        GROUP BY c.id
        ORDER BY c.createdAt DESC
        """
    )
    fun observeCollectionsWithCount(includeVault: Boolean): Flow<List<CollectionWithCount>>

    @Query("SELECT * FROM collections ORDER BY name ASC")
    fun observeAll(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections ORDER BY createdAt ASC")
    suspend fun getAllOnce(): List<CollectionEntity>

    @Query("SELECT * FROM collections WHERE nameNorm = :nameNorm LIMIT 1")
    suspend fun findByNameNorm(nameNorm: String): CollectionEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(collection: CollectionEntity): Long

    @Query("UPDATE collections SET name = :name, nameNorm = :nameNorm WHERE id = :id")
    suspend fun rename(id: Long, name: String, nameNorm: String)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM collections")
    suspend fun deleteAll()
}

@Dao
interface SavedItemDao {

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL AND isArchived = 0 AND isVault = 0
        ORDER BY isPinned DESC, createdAt DESC
        """
    )
    fun observeMainFeed(): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL AND isVault = 1
        ORDER BY createdAt DESC
        """
    )
    fun observeVaultItems(): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL AND isArchived = 1 AND (:includeVault = 1 OR isVault = 0)
        ORDER BY updatedAt DESC
        """
    )
    fun observeArchivedItems(includeVault: Boolean): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NOT NULL
        ORDER BY deletedAt DESC
        """
    )
    fun observeTrashItems(): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL AND isArchived = 0 AND (:includeVault = 1 OR isVault = 0)
          AND collectionId IS NULL
        ORDER BY createdAt DESC
        """
    )
    fun observeUncategorized(includeVault: Boolean): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL AND isArchived = 0 AND (:includeVault = 1 OR isVault = 0)
          AND createdAt >= :sinceMillis
        ORDER BY createdAt DESC
        """
    )
    fun observeSince(sinceMillis: Long, includeVault: Boolean): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL AND isArchived = 0 AND (:includeVault = 1 OR isVault = 0)
          AND type = :type
        ORDER BY createdAt DESC
        """
    )
    fun observeByType(type: String, includeVault: Boolean): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL AND isArchived = 0 AND (:includeVault = 1 OR isVault = 0)
          AND collectionId = :collectionId
        ORDER BY createdAt DESC
        """
    )
    fun observeByCollection(collectionId: Long, includeVault: Boolean): Flow<List<SavedItemEntity>>

    @Query("SELECT * FROM saved_items WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<SavedItemEntity?>

    @Query("SELECT * FROM saved_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavedItemEntity?

    @Query("SELECT * FROM saved_items WHERE contentHash = :hash AND deletedAt IS NULL LIMIT 1")
    suspend fun findActiveByHash(hash: String): SavedItemEntity?

    @Query("SELECT contentHash FROM saved_items WHERE deletedAt IS NULL")
    suspend fun getAllActiveHashes(): List<String>

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NULL ORDER BY createdAt ASC")
    suspend fun getAllActiveOnce(): List<SavedItemEntity>

    @Query("SELECT * FROM saved_items WHERE reminderAt IS NOT NULL AND deletedAt IS NULL")
    suspend fun getItemsWithReminders(): List<SavedItemEntity>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL AND (
            (reminderType = 'TIME' AND reminderAt IS NOT NULL) OR
            (reminderType = 'LOCATION' AND reminderLat IS NOT NULL AND reminderLon IS NOT NULL AND reminderTriggered = 0) OR
            (reminderType = 'ON_APP_OPEN' AND reminderTriggered = 0)
        )
        ORDER BY updatedAt DESC
        """
    )
    fun observeItemsWithAnyReminder(): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL AND reminderType = 'LOCATION'
          AND reminderLat IS NOT NULL AND reminderLon IS NOT NULL
          AND reminderTriggered = 0
        """
    )
    suspend fun getActiveLocationReminders(): List<SavedItemEntity>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL AND reminderType = 'ON_APP_OPEN' AND reminderTriggered = 0
        ORDER BY updatedAt DESC
        """
    )
    suspend fun getActiveAppOpenReminders(): List<SavedItemEntity>

    @Query(
        """
        SELECT COUNT(*) FROM saved_items
        WHERE deletedAt IS NULL AND (
            (reminderType = 'TIME' AND reminderAt IS NOT NULL AND reminderAt > :now) OR
            (reminderType = 'LOCATION' AND reminderLat IS NOT NULL AND reminderLon IS NOT NULL AND reminderTriggered = 0) OR
            (reminderType = 'ON_APP_OPEN' AND reminderTriggered = 0)
        )
        """
    )
    fun observeActiveReminderCount(now: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND (:includeVault = 1 OR isVault = 0) AND collectionId IS NULL")
    fun observeUncategorizedCount(includeVault: Boolean): Flow<Int>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND (:includeVault = 1 OR isVault = 0) AND createdAt >= :sinceMillis")
    fun observeSinceCount(sinceMillis: Long, includeVault: Boolean): Flow<Int>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND (:includeVault = 1 OR isVault = 0) AND type = :type")
    fun observeTypeCount(type: String, includeVault: Boolean): Flow<Int>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND isArchived = 1 AND (:includeVault = 1 OR isVault = 0)")
    fun observeArchiveCount(includeVault: Boolean): Flow<Int>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NOT NULL")
    fun observeTrashCount(): Flow<Int>

    /**
     * Fast FTS4 prefix match query on pre-normalized Arabic columns.
     */
    @Query(
        """
        SELECT s.* FROM saved_items s
        JOIN saved_items_fts fts ON s.id = fts.rowid
        WHERE saved_items_fts MATCH :ftsQuery
          AND s.deletedAt IS NULL
          AND (:includeVault = 1 OR s.isVault = 0)
          AND (:includeArchived = 1 OR s.isArchived = 0)
          AND (:type IS NULL OR s.type = :type)
          AND (:collectionId IS NULL OR s.collectionId = :collectionId)
          AND (:sinceMillis IS NULL OR s.createdAt >= :sinceMillis)
        ORDER BY s.createdAt DESC
        LIMIT 300
        """
    )
    suspend fun searchFts(
        ftsQuery: String,
        includeVault: Boolean,
        includeArchived: Boolean,
        type: String?,
        collectionId: Long?,
        sinceMillis: Long?
    ): List<SavedItemEntity>

    /**
     * Substring fallback so searching the middle of an Arabic word (جزء من كلمة) also hits.
     */
    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL
          AND (:includeVault = 1 OR isVault = 0)
          AND (:includeArchived = 1 OR isArchived = 0)
          AND (:type IS NULL OR type = :type)
          AND (:collectionId IS NULL OR collectionId = :collectionId)
          AND (:sinceMillis IS NULL OR createdAt >= :sinceMillis)
          AND (
            titleNorm LIKE '%' || :normQuery || '%' OR
            contentNorm LIKE '%' || :normQuery || '%' OR
            fileNameNorm LIKE '%' || :normQuery || '%' OR
            domainNorm LIKE '%' || :normQuery || '%' OR
            tagsNorm LIKE '%' || :normQuery || '%' OR
            ocrTextNorm LIKE '%' || :normQuery || '%'
          )
        ORDER BY createdAt DESC
        LIMIT 300
        """
    )
    suspend fun searchSubstring(
        normQuery: String,
        includeVault: Boolean,
        includeArchived: Boolean,
        type: String?,
        collectionId: Long?,
        sinceMillis: Long?
    ): List<SavedItemEntity>

    @Query(
        """
        SELECT * FROM saved_items
        WHERE deletedAt IS NULL
          AND (:includeVault = 1 OR isVault = 0)
          AND (:includeArchived = 1 OR isArchived = 0)
          AND (:type IS NULL OR type = :type)
          AND (:collectionId IS NULL OR collectionId = :collectionId)
          AND (:sinceMillis IS NULL OR createdAt >= :sinceMillis)
        ORDER BY createdAt DESC
        LIMIT 500
        """
    )
    suspend fun filterWithoutQuery(
        includeVault: Boolean,
        includeArchived: Boolean,
        type: String?,
        collectionId: Long?,
        sinceMillis: Long?
    ): List<SavedItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: SavedItemEntity): Long

    @Update
    suspend fun update(item: SavedItemEntity)

    @Query("UPDATE saved_items SET ocrText = :ocrText, ocrTextNorm = :ocrTextNorm, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateOcr(id: Long, ocrText: String, ocrTextNorm: String, updatedAt: Long)

    @Query("UPDATE saved_items SET collectionId = NULL WHERE collectionId = :collectionId")
    suspend fun clearCollection(collectionId: Long)

    @Query("UPDATE saved_items SET collectionId = :collectionId, updatedAt = :now WHERE id IN (:ids)")
    suspend fun setCollectionForIds(ids: List<Long>, collectionId: Long?, now: Long)

    @Query("UPDATE saved_items SET isArchived = :archived, updatedAt = :now WHERE id IN (:ids)")
    suspend fun setArchivedForIds(ids: List<Long>, archived: Boolean, now: Long)

    @Query("UPDATE saved_items SET isVault = :isVault, updatedAt = :now WHERE id IN (:ids)")
    suspend fun setVaultForIds(ids: List<Long>, isVault: Boolean, now: Long)

    @Query("UPDATE saved_items SET isPinned = :pinned, updatedAt = :now WHERE id IN (:ids)")
    suspend fun setPinnedForIds(ids: List<Long>, pinned: Boolean, now: Long)

    @Query(
        """
        UPDATE saved_items
        SET deletedAt = :deletedAt,
            reminderAt = NULL,
            reminderType = 'TIME',
            reminderLat = NULL,
            reminderLon = NULL,
            reminderRadiusMeters = NULL,
            reminderLocationLabel = NULL,
            reminderTriggered = 0,
            updatedAt = :deletedAt
        WHERE id IN (:ids)
        """
    )
    suspend fun softDeleteIds(ids: List<Long>, deletedAt: Long)

    @Query("UPDATE saved_items SET deletedAt = NULL, updatedAt = :now WHERE id IN (:ids)")
    suspend fun restoreIds(ids: List<Long>, now: Long)

    @Query(
        """
        UPDATE saved_items
        SET reminderAt = :reminderAt,
            reminderRepeat = :repeat,
            reminderType = 'TIME',
            reminderLat = NULL,
            reminderLon = NULL,
            reminderRadiusMeters = NULL,
            reminderLocationLabel = NULL,
            reminderTriggered = 0,
            updatedAt = :now
        WHERE id = :id
        """
    )
    suspend fun setReminder(id: Long, reminderAt: Long?, repeat: String, now: Long)

    @Query(
        """
        UPDATE saved_items
        SET reminderAt = NULL,
            reminderRepeat = 'NONE',
            reminderType = 'LOCATION',
            reminderLat = :lat,
            reminderLon = :lon,
            reminderRadiusMeters = :radiusMeters,
            reminderLocationLabel = :label,
            reminderTriggered = 0,
            updatedAt = :now
        WHERE id = :id
        """
    )
    suspend fun setLocationReminder(
        id: Long,
        lat: Double,
        lon: Double,
        radiusMeters: Int,
        label: String,
        now: Long
    )

    @Query(
        """
        UPDATE saved_items
        SET reminderAt = NULL,
            reminderRepeat = 'NONE',
            reminderType = 'ON_APP_OPEN',
            reminderLat = NULL,
            reminderLon = NULL,
            reminderRadiusMeters = NULL,
            reminderLocationLabel = NULL,
            reminderTriggered = 0,
            updatedAt = :now
        WHERE id = :id
        """
    )
    suspend fun setAppOpenReminder(id: Long, now: Long)

    @Query(
        """
        UPDATE saved_items
        SET reminderAt = NULL,
            reminderRepeat = 'NONE',
            reminderType = 'TIME',
            reminderLat = NULL,
            reminderLon = NULL,
            reminderRadiusMeters = NULL,
            reminderLocationLabel = NULL,
            reminderTriggered = 0,
            updatedAt = :now
        WHERE id = :id
        """
    )
    suspend fun clearAllReminderFields(id: Long, now: Long)

    @Query("UPDATE saved_items SET reminderTriggered = :triggered, updatedAt = :now WHERE id = :id")
    suspend fun markReminderTriggered(id: Long, triggered: Boolean, now: Long)

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NOT NULL AND deletedAt <= :cutoff")
    suspend fun getExpiredTrash(cutoff: Long): List<SavedItemEntity>

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NOT NULL")
    suspend fun getAllTrashOnce(): List<SavedItemEntity>

    @Query("DELETE FROM saved_items WHERE id IN (:ids)")
    suspend fun hardDeleteIds(ids: List<Long>)

    @Query("DELETE FROM saved_items WHERE deletedAt IS NOT NULL")
    suspend fun emptyTrash()

    @Query("DELETE FROM saved_items")
    suspend fun deleteAll()
}

@Dao
interface CardDao {
    @Query("SELECT * FROM cards ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<CardEntity>>

    @Query("SELECT * FROM cards ORDER BY updatedAt DESC")
    suspend fun getAllOnce(): List<CardEntity>

    @Query("SELECT * FROM cards WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<CardEntity?>

    @Query("SELECT * FROM cards WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(card: CardEntity): Long

    @Update
    suspend fun update(card: CardEntity)

    @Query("DELETE FROM cards WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM cards")
    suspend fun deleteAll()
}

