package com.example.gawaya.data

enum class ItemType {
    NOTE,
    LINK,
    IMAGE,
    VIDEO,
    FILE;

    companion object {
        fun fromString(value: String): ItemType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: NOTE
    }
}

enum class RepeatInterval {
    NONE,
    DAILY,
    WEEKLY,
    MONTHLY;

    companion object {
        fun fromString(value: String): RepeatInterval =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: NONE
    }
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK;

    companion object {
        fun fromString(value: String): ThemeMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

enum class AppLanguage(val code: String, val isRtl: Boolean) {
    AR("ar", true),
    EN("en", false);

    companion object {
        fun fromCode(code: String): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: AR
    }
}

enum class SearchPeriod(val millisBack: Long?) {
    ANY(null),
    WEEK(7L * 24 * 60 * 60 * 1000),
    MONTH(30L * 24 * 60 * 60 * 1000),
    YEAR(365L * 24 * 60 * 60 * 1000)
}

enum class SmartCollection {
    UNCATEGORIZED,
    LAST_WEEK,
    IMAGES,
    LINKS,
    ARCHIVE,
    TRASH
}

data class SearchFilter(
    val query: String = "",
    val type: ItemType? = null,
    val collectionId: Long? = null,
    val period: SearchPeriod = SearchPeriod.ANY,
    val includeVault: Boolean = false,
    val includeArchived: Boolean = true
)

data class StorageStats(
    val databaseBytes: Long = 0L,
    val mediaBytes: Long = 0L
) {
    val totalBytes: Long get() = databaseBytes + mediaBytes
}

data class ImportResult(
    val added: Int,
    val skippedDuplicates: Int
)

data class ImportPreview(
    val newCount: Int,
    val duplicateCount: Int,
    val collectionCount: Int,
    val mediaCount: Int
)

enum class DateBucket {
    PINNED,
    TODAY,
    YESTERDAY,
    LAST_WEEK,
    OLDER
}

/** How the saved list is ordered. Pinned items always stay on top. */
enum class SortOrder {
    NEWEST,
    OLDEST,
    TITLE;

    companion object {
        fun fromString(value: String?): SortOrder =
            entries.firstOrNull { it.name == value } ?: NEWEST
    }
}

enum class VaultLockDelay(val millis: Long) {
    IMMEDIATE(0L),
    THIRTY_SECONDS(30_000L),
    ONE_MINUTE(60_000L);

    companion object {
        fun fromString(value: String): VaultLockDelay =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: THIRTY_SECONDS
    }
}

enum class LinkKind {
    YOUTUBE,
    INSTAGRAM,
    PDF,
    WEBSITE
}

enum class CardType {
    BANK,
    TRANSIT,
    MEMBERSHIP,
    GIFT;

    companion object {
        fun fromString(value: String): CardType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: MEMBERSHIP
    }
}

enum class CardBarcodeFormat {
    CODE_128,
    QR_CODE;

    companion object {
        fun fromString(value: String): CardBarcodeFormat =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: QR_CODE
    }
}

enum class ReminderType {
    TIME,
    LOCATION,
    ON_APP_OPEN;

    companion object {
        fun fromString(value: String): ReminderType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: TIME
    }
}

