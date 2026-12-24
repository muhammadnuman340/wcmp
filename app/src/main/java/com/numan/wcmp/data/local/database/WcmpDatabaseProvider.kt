package com.numan.wcmp.data.local.database

import android.content.Context
import androidx.room.Room

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object WcmpDatabaseProvider {
    @Volatile
    private var INSTANCE: WcmpDatabase? = null

    @Volatile
    private var EARLY_INSTANCE: WcmpDatabase? = null

    private const val EARLY_NAME = "wcmp_before_unlock"

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Drop old table and recreate since we are changing primary key and schema
            // We lose sample data but it was just fake data anyway.
            db.execSQL("DROP TABLE IF EXISTS `protected_apps`")
            db.execSQL("CREATE TABLE IF NOT EXISTS `protected_apps` (`packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, `isSystemApp` INTEGER NOT NULL, `category` TEXT NOT NULL, `isProtected` INTEGER NOT NULL, `versionName` TEXT, `versionCode` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`packageName`))")
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `vault_evidence` ADD COLUMN `latitude` REAL")
            db.execSQL("ALTER TABLE `vault_evidence` ADD COLUMN `longitude` REAL")
            db.execSQL("ALTER TABLE `vault_evidence` ADD COLUMN `accuracyMeters` REAL")
            db.execSQL("ALTER TABLE `vault_evidence` ADD COLUMN `altitude` REAL")
        }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `vault_evidence` ADD COLUMN `isEncrypted` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `vault_evidence` ADD COLUMN `encryptionVersion` INTEGER")
        }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `security_events` ADD COLUMN `sessionId` TEXT")
            db.execSQL("ALTER TABLE `security_events` ADD COLUMN `packageName` TEXT")
            db.execSQL("ALTER TABLE `security_events` ADD COLUMN `applicationLabel` TEXT")
            db.execSQL("ALTER TABLE `security_events` ADD COLUMN `status` TEXT")
            db.execSQL("ALTER TABLE `security_events` ADD COLUMN `metadata` TEXT")
            db.execSQL("ALTER TABLE `vault_evidence` ADD COLUMN `sessionId` TEXT")
        }
    }

    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_security_events_timestamp` ON `security_events` (`timestamp`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_security_events_sessionId` ON `security_events` (`sessionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_security_events_packageName` ON `security_events` (`packageName`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_evidence_timestamp` ON `vault_evidence` (`timestamp`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_evidence_sessionId` ON `vault_evidence` (`sessionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_evidence_relatedEventId` ON `vault_evidence` (`relatedEventId`)")
        }
    }

    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `watches` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `startedAt` INTEGER NOT NULL, `endedAt` INTEGER)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `watch_moments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `watchId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `packageName` TEXT, `appName` TEXT, `startedAt` INTEGER NOT NULL, `endedAt` INTEGER, FOREIGN KEY(`watchId`) REFERENCES `watches`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_moments_watchId` ON `watch_moments` (`watchId`)")
        }
    }

    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `security_events` ADD COLUMN `photoProblem` TEXT")
        }
    }

    val ALL_MIGRATIONS = arrayOf(
        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8
    )

    fun getDatabase(context: Context): WcmpDatabase {
        return INSTANCE ?: synchronized(this) {
            val instance = Room.databaseBuilder(
                context.applicationContext,
                WcmpDatabase::class.java,
                "wcmp_database"
            )
            .addMigrations(*ALL_MIGRATIONS)
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()
            INSTANCE = instance
            instance
        }
    }

    /** @param storage the part of the storage that is open before the phone is unlocked for the first time. */
    fun hasEarlyDatabase(storage: Context): Boolean =
        EARLY_INSTANCE != null || storage.getDatabasePath(EARLY_NAME).exists()

    /** Takes what has to be noted after a restart, while [getDatabase] can't be opened yet. */
    fun getEarlyDatabase(storage: Context): WcmpDatabase = EARLY_INSTANCE ?: synchronized(this) {
        EARLY_INSTANCE ?: Room.databaseBuilder(storage, WcmpDatabase::class.java, EARLY_NAME)
            .addMigrations(*ALL_MIGRATIONS)
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()
            .also { EARLY_INSTANCE = it }
    }
}
