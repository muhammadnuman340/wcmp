package com.numan.wcmp.data.repository

import com.numan.wcmp.data.local.apps.InstalledAppDataSource
import com.numan.wcmp.data.local.database.dao.ProtectedAppDao
import com.numan.wcmp.data.mapper.toDomainModel
import com.numan.wcmp.data.mapper.toEntity
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface ProtectedAppsRepository {
    fun observeInstalledApps(): Flow<List<ProtectedApp>>
    fun observeProtectedAppsOnly(): Flow<List<ProtectedApp>>
    suspend fun refreshInstalledApps()
    suspend fun setProtected(packageName: String, isProtected: Boolean)
    suspend fun setProtected(packageNames: List<String>, isProtected: Boolean)
}

class DefaultProtectedAppsRepository(
    private val appDataSource: InstalledAppDataSource,
    private val protectedAppDao: ProtectedAppDao
) : ProtectedAppsRepository {
    override fun observeInstalledApps(): Flow<List<ProtectedApp>> {
        return protectedAppDao.observeAllProtectedApps().map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    override fun observeProtectedAppsOnly(): Flow<List<ProtectedApp>> {
        return protectedAppDao.observeProtectedAppsOnly().map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    // One refresh at a time. Otherwise a slow one could finish last with an old list
    // and take out an app that has just been installed.
    private val refreshing = Mutex()

    override suspend fun refreshInstalledApps() = refreshing.withLock {
        protectedAppDao.syncInstalled(appDataSource.getInstalledApps().map { it.toEntity() })
    }

    override suspend fun setProtected(packageName: String, isProtected: Boolean) {
        protectedAppDao.setProtected(packageName, isProtected)
    }

    override suspend fun setProtected(packageNames: List<String>, isProtected: Boolean) {
        packageNames.forEach {
            setProtected(it, isProtected)
        }
    }
}
