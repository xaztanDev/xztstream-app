package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CatalogTitleEntity::class,
        WatchlistEntity::class,
        PlaybackProgressEntity::class,
        OfflineQueueEntity::class,
        ProviderEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class XztDatabase : RoomDatabase() {
    abstract fun xztDao(): XztDao

    companion object {
        @Volatile
        private var INSTANCE: XztDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `providers` (
                        `value` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `icon` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `disabled` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`value`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cached_catalog` ADD COLUMN `imdbId` TEXT")
            }
        }

        fun getInstance(context: Context): XztDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    XztDatabase::class.java,
                    "xztstream_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
