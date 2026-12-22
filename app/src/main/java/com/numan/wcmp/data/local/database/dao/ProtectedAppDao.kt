package com.numan.wcmp.data.local.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.numan.wcmp.data.local.database.entity.ProtectedAppEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProtectedAppDao {

    @Query("SELECT * FROM protected_apps ORDER BY appName ASC")
    fun observeAllProtectedApps(): Flow<List<ProtectedAppEntity>>

    @Query("SELECT * FROM protected_apps WHERE isProtected = 1 ORDER BY appName ASC")
    fun observeProtectedAppsOnly(): Flow<List<ProtectedAppEntity>>

    @Query("SELECT * FROM protected_apps WHERE packageName = :packageName LIMIT 1")
    fun observeAppByPackageName(packageName: String): Flow<ProtectedAppEntity?>
    
    @Query("SELECT * FROM protected_apps WHERE packageName = :packageName LIMIT 1")
    suspend fun observeAppByPackageNameSync(packageName: String): ProtectedAppEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApp(app: ProtectedAppEntity): Long

    /**
     * Brings the list in line with what is installed, in one step. Reading and writing together
     * means a lock switched on while the list refreshes is never lost.
     */
    @Transaction
    suspend fun syncInstalled(installed: List<ProtectedAppEntity>) {
        val saved = allApps().associateBy { it.packageName }
        val installedNames = installed.mapTo(HashSet()) { it.packageName }

        insertApps(
            installed.mapNotNull { app ->
                val old = saved[app.packageName]
                val updated = old?.let {
                    app.copy(isProtected = it.isProtected, createdAt = it.createdAt, updatedAt = it.updatedAt)
                } ?: app
                updated.takeIf { it != old }
            }
        )
        // Keep a removed app only while it is locked, so it is still locked if it comes back
        saved.values
            .filter { it.packageName !in installedNames && !it.isProtected }
            .forEach { deleteApp(it.packageName) }
    }

    @Query("SELECT * FROM protected_apps")
    suspend fun allApps(): List<ProtectedAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApps(apps: List<ProtectedAppEntity>)

    /** One step, so it cannot be mixed up with a refresh running at the same time. */
    @Query("UPDATE protected_apps SET isProtected = :isProtected WHERE packageName = :packageName")
    suspend fun setProtected(packageName: String, isProtected: Boolean): Int

    @Update
    suspend fun updateApp(app: ProtectedAppEntity): Int

    @Query("DELETE FROM protected_apps WHERE packageName = :packageName")
    suspend fun deleteApp(packageName: String): Int

    @Query("DELETE FROM protected_apps")
    suspend fun deleteAllApps(): Int
}
