package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [UserSettingsEntity::class, CachedLyricEntity::class, FavoriteSongEntity::class],
    version = 13,
    exportSchema = false
)
abstract class LyricsDatabase : RoomDatabase() {
    abstract fun lyricsDao(): LyricsDao

    companion object {
        @Volatile
        private var INSTANCE: LyricsDatabase? = null

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                try {
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN isGhostLockEnabled INTEGER NOT NULL DEFAULT 1")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN overlayHexColor TEXT NOT NULL DEFAULT '#00E5FF'")
                } catch (_: Exception) {
                }
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                try {
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN aodBrightnessMode TEXT NOT NULL DEFAULT 'System Sync'")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN aodManualBrightness REAL NOT NULL DEFAULT 0.15")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN aodRespectBatterySaver INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN aodRespectSystemAod INTEGER NOT NULL DEFAULT 1")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN aodForceWhenNoSystemAod INTEGER NOT NULL DEFAULT 1")
                } catch (_: Exception) {
                }
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                try {
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN isAllCapsLyrics INTEGER NOT NULL DEFAULT 0")
                } catch (_: Exception) {
                }
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                try {
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN showMeaning INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN showTranslationInAod INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN showMeaningInAod INTEGER NOT NULL DEFAULT 0")
                } catch (_: Exception) {
                }
            }
        }

        val MIGRATION_9_11 = object : Migration(9, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                try {
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN isGhostLockEnabled INTEGER NOT NULL DEFAULT 1")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN overlayHexColor TEXT NOT NULL DEFAULT '#00E5FF'")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN aodBrightnessMode TEXT NOT NULL DEFAULT 'System Sync'")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN aodManualBrightness REAL NOT NULL DEFAULT 0.15")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN aodRespectBatterySaver INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN aodRespectSystemAod INTEGER NOT NULL DEFAULT 1")
                    db.execSQL("ALTER TABLE user_settings ADD COLUMN aodForceWhenNoSystemAod INTEGER NOT NULL DEFAULT 1")
                } catch (_: Exception) {
                }
            }
        }

        fun getDatabase(context: Context): LyricsDatabase {
            return INSTANCE ?: synchronized(this) {
                val appCtx = context.applicationContext
                val db = try {
                    val built = Room.databaseBuilder(
                        appCtx,
                        LyricsDatabase::class.java,
                        "lyrics_sync_database"
                    )
                    .addMigrations(MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_9_11)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    // Test writable database connection to trigger migration/schema validation safely
                    built.openHelper.writableDatabase
                    built
                } catch (_: Throwable) {
                    try {
                        appCtx.deleteDatabase("lyrics_sync_database")
                    } catch (_: Throwable) {}
                    Room.databaseBuilder(
                        appCtx,
                        LyricsDatabase::class.java,
                        "lyrics_sync_database"
                    )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                }
                INSTANCE = db
                db
            }
        }
    }
}
