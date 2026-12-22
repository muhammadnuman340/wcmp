package com.numan.wcmp.data.local.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.numan.wcmp.data.local.database.dao.ProtectedAppDao
import com.numan.wcmp.data.local.database.dao.SecurityEventDao
import com.numan.wcmp.data.local.database.dao.VaultEvidenceDao
import com.numan.wcmp.data.local.database.dao.WatchDao
import com.numan.wcmp.data.local.database.entity.ProtectedAppEntity
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.data.local.database.entity.VaultEvidenceEntity
import com.numan.wcmp.data.local.database.entity.WatchEntity
import com.numan.wcmp.data.local.database.entity.WatchMomentEntity

@Database(
    entities = [
        SecurityEventEntity::class,
        VaultEvidenceEntity::class,
        ProtectedAppEntity::class,
        WatchEntity::class,
        WatchMomentEntity::class
    ],
    version = 7,
    exportSchema = true
)
abstract class WcmpDatabase : RoomDatabase() {
    abstract fun securityEventDao(): SecurityEventDao
    abstract fun vaultEvidenceDao(): VaultEvidenceDao
    abstract fun protectedAppDao(): ProtectedAppDao
    abstract fun watchDao(): WatchDao
}
