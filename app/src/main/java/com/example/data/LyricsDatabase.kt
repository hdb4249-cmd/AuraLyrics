package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [UserSettingsEntity::class, CachedLyricEntity::class, FavoriteSongEntity::class],
    version = 15,
    exportSchema = false
)
abstract class LyricsDatabase : RoomDatabase() {
    abstract fun lyricsDao(): LyricsDao

    companion object {
        @Volatile
        private var INSTANCE: LyricsDatabase? = null

        private fun addColumnIfMissing(
            db: SupportSQLiteDatabase,
            tableName: String,
            columnName: String,
            columnDefinition: String
        ) {
            try {
                var exists = false
                db.query("PRAGMA table_info($tableName)").use { cursor ->
                    val nameIdx = cursor.getColumnIndex("name")
                    if (nameIdx >= 0) {
                        while (cursor.moveToNext()) {
                            if (cursor.getString(nameIdx).equals(columnName, ignoreCase = true)) {
                                exists = true
                                break
                            }
                        }
                    }
                }
                if (!exists) {
                    db.execSQL("ALTER TABLE $tableName ADD COLUMN $columnName $columnDefinition")
                }
            } catch (_: Exception) {
                // Ignored if schema already has the column or table will be recreated on validation
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "user_settings", "isGhostLockEnabled", "INTEGER NOT NULL DEFAULT 1")
                addColumnIfMissing(db, "user_settings", "overlayHexColor", "TEXT NOT NULL DEFAULT '#00E5FF'")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "user_settings", "aodBrightnessMode", "TEXT NOT NULL DEFAULT 'System Sync'")
                addColumnIfMissing(db, "user_settings", "aodManualBrightness", "REAL NOT NULL DEFAULT 0.15")
                addColumnIfMissing(db, "user_settings", "aodRespectBatterySaver", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "user_settings", "aodRespectSystemAod", "INTEGER NOT NULL DEFAULT 1")
                addColumnIfMissing(db, "user_settings", "aodForceWhenNoSystemAod", "INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "user_settings", "isAllCapsLyrics", "INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "user_settings", "showMeaning", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "user_settings", "showTranslationInAod", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "user_settings", "showMeaningInAod", "INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_9_11 = object : Migration(9, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_9_10.migrate(db)
                MIGRATION_10_11.migrate(db)
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "user_settings", "aodEffectsEnabled", "INTEGER NOT NULL DEFAULT 1")
                try {
                    db.execSQL("UPDATE user_settings SET panelBackgroundEffect = 'None' WHERE panelBackgroundEffect = 'Pulse'")
                    db.execSQL("UPDATE user_settings SET aodBackgroundEffect = 'Sync with In-App' WHERE aodBackgroundEffect = 'Pulse'")
                } catch (_: Exception) {
                }
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "user_settings", "aodOledPowerSaver", "INTEGER NOT NULL DEFAULT 0")
            }
        }

        private const val DB_NAME = "lyrics_sync_database"

        private fun verifyDatabaseIntegrity(db: SupportSQLiteDatabase): Boolean {
            return try {
                db.query("PRAGMA quick_check").use { cursor ->
                    cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
                }
            } catch (_: Throwable) {
                false
            }
        }

        private fun purgeDatabaseFiles(appCtx: Context) {
            try {
                appCtx.deleteDatabase(DB_NAME)
            } catch (_: Throwable) {}
            try {
                val base = appCtx.getDatabasePath(DB_NAME)
                listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
                    val f = java.io.File("${base.path}$suffix")
                    if (f.exists()) {
                        f.delete()
                    }
                }
            } catch (_: Throwable) {}
        }

        fun getDatabase(context: Context): LyricsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE?.let { return it }
                val appCtx = context.applicationContext
                var built: LyricsDatabase? = null
                val db = try {
                    built = Room.databaseBuilder(
                        appCtx,
                        LyricsDatabase::class.java,
                        DB_NAME
                    )
                        .addMigrations(
                            MIGRATION_9_10,
                            MIGRATION_10_11,
                            MIGRATION_11_12,
                            MIGRATION_12_13,
                            MIGRATION_13_14,
                            MIGRATION_14_15,
                            MIGRATION_9_11
                        )
                        .fallbackToDestructiveMigration(dropAllTables = true)
                        .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                        .build()
                    // Trigger migration/schema validation and fast SQLite page integrity check
                    val sqliteDb = built.openHelper.writableDatabase
                    if (!verifyDatabaseIntegrity(sqliteDb)) {
                        throw IllegalStateException("SQLite quick_check reported database corruption")
                    }
                    built
                } catch (_: Throwable) {
                    // Close open handles BEFORE deleting database files so WAL/SHM never persist corruption
                    try {
                        built?.close()
                    } catch (_: Throwable) {}
                    purgeDatabaseFiles(appCtx)
                    Room.databaseBuilder(
                        appCtx,
                        LyricsDatabase::class.java,
                        DB_NAME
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
