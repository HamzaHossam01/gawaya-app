package com.example.gawaya.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "collections",
    indices = [Index(value = ["nameNorm"], unique = true)]
)
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val nameNorm: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "saved_items",
    indices = [
        Index(value = ["contentHash"]),
        Index(value = ["collectionId"]),
        Index(value = ["type"]),
        Index(value = ["createdAt"]),
        Index(value = ["isVault"]),
        Index(value = ["isArchived"]),
        Index(value = ["deletedAt"])
    ]
)
data class SavedItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val type: String, // ItemType.name
    val title: String,
    val content: String,
    val url: String? = null,
    val domain: String = "",
    val fileName: String = "",
    val mediaPath: String? = null, // Encrypted/hashed filename inside filesDir/media/
    val mimeType: String? = null,
    val mediaSizeBytes: Long = 0L,
    val tags: String = "", // Comma-separated raw tags
    val ocrText: String = "",
    val collectionId: Long? = null,
    val isVault: Boolean = false,
    val isArchived: Boolean = false,
    val isPinned: Boolean = false,
    val reminderAt: Long? = null,
    val reminderRepeat: String = RepeatInterval.NONE.name,
    val reminderType: String = ReminderType.TIME.name,
    val reminderLat: Double? = null,
    val reminderLon: Double? = null,
    val reminderRadiusMeters: Int? = null,
    val reminderLocationLabel: String? = null,
    val reminderTriggered: Boolean = false,
    val contentHash: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    // Pre-normalized searchable columns for fast Arabic-insensitive FTS & substring fallback
    val titleNorm: String = "",
    val contentNorm: String = "",
    val fileNameNorm: String = "",
    val domainNorm: String = "",
    val tagsNorm: String = "",
    val ocrTextNorm: String = ""
)

@Fts4(contentEntity = SavedItemEntity::class)
@Entity(tableName = "saved_items_fts")
data class SavedItemFtsEntity(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val titleNorm: String,
    val contentNorm: String,
    val fileNameNorm: String,
    val domainNorm: String,
    val tagsNorm: String,
    val ocrTextNorm: String
)

@Entity(
    tableName = "cards",
    indices = [
        Index(value = ["cardType"]),
        Index(value = ["updatedAt"])
    ]
)
data class CardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val cardType: String = CardType.MEMBERSHIP.name,
    val codeText: String,
    val barcodeFormat: String = CardBarcodeFormat.QR_CODE.name,
    val frontImagePath: String? = null,
    val backImagePath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

