package com.example.gawaya.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SavedItemEntity::class,
        SavedItemFtsEntity::class,
        CollectionEntity::class,
        CardEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class GawayaDatabase : RoomDatabase() {
    abstract fun savedItemDao(): SavedItemDao
    abstract fun collectionDao(): CollectionDao
    abstract fun cardDao(): CardDao

    companion object {
        const val DB_NAME = "gawaya.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE saved_items ADD COLUMN reminderType TEXT NOT NULL DEFAULT 'TIME'"
                )
                db.execSQL(
                    "ALTER TABLE saved_items ADD COLUMN reminderLat REAL"
                )
                db.execSQL(
                    "ALTER TABLE saved_items ADD COLUMN reminderLon REAL"
                )
                db.execSQL(
                    "ALTER TABLE saved_items ADD COLUMN reminderRadiusMeters INTEGER"
                )
                db.execSQL(
                    "ALTER TABLE saved_items ADD COLUMN reminderLocationLabel TEXT"
                )
                db.execSQL(
                    "ALTER TABLE saved_items ADD COLUMN reminderTriggered INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cards` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `cardType` TEXT NOT NULL,
                        `codeText` TEXT NOT NULL,
                        `barcodeFormat` TEXT NOT NULL,
                        `frontImagePath` TEXT,
                        `backImagePath` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cards_cardType` ON `cards` (`cardType`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cards_updatedAt` ON `cards` (`updatedAt`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE saved_items ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        @Volatile
        private var instance: GawayaDatabase? = null

        fun getInstance(context: Context): GawayaDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GawayaDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
        }
    }
}

