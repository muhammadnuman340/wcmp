package com.numan.wcmp.data.repository

import com.numan.wcmp.data.local.database.dao.ProtectedAppDao
import com.numan.wcmp.data.local.database.dao.SecurityEventDao
import com.numan.wcmp.data.local.database.dao.VaultEvidenceDao
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import com.numan.wcmp.data.mapper.toDomainModel
import com.numan.wcmp.data.mapper.toEntity
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.domain.protection.RelockDelay
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import com.numan.wcmp.feature.vault.model.VaultEvidence
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface SecurityRepository {
    fun observeSecurityEvents(): Flow<List<SecurityEventEntity>>
    fun observeRecentEvents(limit: Int): Flow<List<SecurityEventEntity>>
    fun getSecurityEvent(id: String): Flow<SecurityEventEntity?>
    suspend fun insertSecurityEvent(event: SecurityEventEntity)

    /** Adds to an entry that its photo is saved, or with [problem] why there is none. */
    suspend fun setPhotoResult(eventId: String, problem: PhotoProblem?)
    suspend fun markInterruptedPhotos(startedAt: Long)
    suspend fun countFailedTriesSince(time: Long): Int

    /** The time that apps are not being locked, if that is now. */
    suspend fun openProtectionGap(): SecurityEventEntity?
    suspend fun endProtectionGap(id: String, duration: Long)

    /** Errors that WCMP ran into, newest first. */
    fun observeProblems(): Flow<List<SecurityEventEntity>>
    suspend fun addProblem(place: String, detail: String, time: Long)
    suspend fun deleteSecurityEvent(id: String)
    suspend fun deleteAllSecurityEvents()
    suspend fun deleteSecurityEventsBefore(time: Long)

    fun observeVaultEvidence(): Flow<List<VaultEvidence>>
    fun getVaultEvidence(id: String): Flow<VaultEvidence?>
    suspend fun insertVaultEvidence(evidence: VaultEvidence)
    suspend fun deleteVaultEvidence(id: String)
    suspend fun deleteTestEvidence()

    fun observeProtectedApps(): Flow<List<ProtectedApp>>
    fun observeProtectedAppsOnly(): Flow<List<ProtectedApp>>
    suspend fun updateProtectedApp(app: ProtectedApp)

    val protectionMode: Flow<String>
    suspend fun setProtectionMode(mode: String)

    val autoProtectionEnabled: Flow<Boolean>
    suspend fun setAutoProtection(enabled: Boolean)

    val motionDetectionEnabled: Flow<Boolean>
    suspend fun setMotionDetection(enabled: Boolean)

    val notificationAlertsEnabled: Flow<Boolean>
    suspend fun setNotificationAlerts(enabled: Boolean)

    /** Whether the owner wants to hear about new tries. */
    val notifiesTries: Flow<Boolean>
    suspend fun setNotifiesTries(on: Boolean)

    /** Whether the owner wants to hear that apps are no longer being locked. */
    val notifiesProtection: Flow<Boolean>
    suspend fun setNotifiesProtection(on: Boolean)
    /** Whether the owner wants to be offered to lock an app that was just installed. */
    val notifiesNewApps: Flow<Boolean>
    suspend fun setNotifiesNewApps(on: Boolean)

    /** When apps were last known to be locked, or 0 when nothing is being protected. */
    val protectedAt: Flow<Long>
    suspend fun setProtectedAt(time: Long)

    /** After how many wrong tries a photo is taken, on a locked app and on the phone's own lock. */
    val photoAfter: Flow<Int>
    suspend fun setPhotoAfter(tries: Int)

    val relockDelay: Flow<RelockDelay>
    suspend fun setRelockDelay(delay: RelockDelay)

    val keepActivityDays: Flow<Int>
    suspend fun setKeepActivityDays(days: Int)

    val welcomeSeen: Flow<Boolean>
    suspend fun setWelcomeSeen(seen: Boolean = true)

    val activitySeenAt: Flow<Long>
    suspend fun setActivitySeenAt(time: Long)

    val theme: Flow<String>
    suspend fun setTheme(theme: String)

    val animationsEnabled: Flow<Boolean>
    suspend fun setAnimations(enabled: Boolean)

    val cameraEvidenceEnabled: Flow<Boolean>
    suspend fun setCameraEvidence(enabled: Boolean)

    val audioEvidenceEnabled: Flow<Boolean>
    suspend fun setAudioEvidence(enabled: Boolean)
}

class DefaultSecurityRepository(
    private val securityEventDao: SecurityEventDao,
    private val vaultEvidenceDao: VaultEvidenceDao,
    private val protectedAppDao: ProtectedAppDao,
    private val preferences: WcmpPreferences
) : SecurityRepository {
    // --- Security Events ---
    override fun observeSecurityEvents(): Flow<List<SecurityEventEntity>> = securityEventDao.observeAllEvents()
    override fun observeRecentEvents(limit: Int): Flow<List<SecurityEventEntity>> = securityEventDao.observeRecentEvents(limit)
    override fun getSecurityEvent(id: String): Flow<SecurityEventEntity?> = securityEventDao.observeEventById(id)

    override suspend fun insertSecurityEvent(event: SecurityEventEntity) {
        securityEventDao.insertEvent(event)
    }

    override suspend fun setPhotoResult(eventId: String, problem: PhotoProblem?) {
        securityEventDao.setPhotoResult(eventId, if (problem == null) 1 else 0, problem?.name)
    }

    override suspend fun markInterruptedPhotos(startedAt: Long) {
        securityEventDao.markInterruptedPhotos(startedAt)
    }

    override suspend fun countFailedTriesSince(time: Long): Int = securityEventDao.countFailedTriesSince(time)

    override suspend fun openProtectionGap(): SecurityEventEntity? = securityEventDao.openProtectionGap()

    override suspend fun endProtectionGap(id: String, duration: Long) {
        securityEventDao.endProtectionGap(id, duration)
    }

    override fun observeProblems(): Flow<List<SecurityEventEntity>> = securityEventDao.observeProblems()

    override suspend fun addProblem(place: String, detail: String, time: Long) {
        // The same thing going wrong over and over says no more than once an hour does
        val newest = securityEventDao.newestProblem()
        val isRepeat = newest != null && newest.title == place && newest.description == detail &&
            time - newest.timestamp in 0 until REPEAT_MILLIS
        if (isRepeat) return
        securityEventDao.insertEvent(
            SecurityEventEntity(
                id = UUID.randomUUID().toString(),
                type = "PROBLEM",
                severity = "INFO",
                title = place,
                description = detail,
                trigger = "WCMP",
                timestamp = time,
                evidenceCount = 0,
                duration = 0
            )
        )
        securityEventDao.keepNewestProblems(MAX_PROBLEMS)
    }
    
    override suspend fun deleteSecurityEvent(id: String) {
        securityEventDao.deleteEvent(id)
    }

    override suspend fun deleteAllSecurityEvents() {
        securityEventDao.deleteAllEvents()
    }

    override suspend fun deleteSecurityEventsBefore(time: Long) {
        securityEventDao.deleteEventsBefore(time)
    }

    // --- Vault Evidence ---
    override fun observeVaultEvidence(): Flow<List<VaultEvidence>> {
        return vaultEvidenceDao.observeAllEvidence().map { list ->
            list.map { it.toDomainModel() }
        }
    }
    
    override fun getVaultEvidence(id: String): Flow<VaultEvidence?> {
        return vaultEvidenceDao.observeEvidenceById(id).map { it?.toDomainModel() }
    }

    override suspend fun insertVaultEvidence(evidence: VaultEvidence) {
        vaultEvidenceDao.insertEvidence(evidence.toEntity())
    }

    override suspend fun deleteVaultEvidence(id: String) {
        vaultEvidenceDao.deleteEvidence(id)
    }

    override suspend fun deleteTestEvidence() {
        vaultEvidenceDao.deleteTestEvidence()
    }

    // --- Protected Apps ---
    override fun observeProtectedApps(): Flow<List<ProtectedApp>> {
        return protectedAppDao.observeAllProtectedApps().map { list ->
            list.map { it.toDomainModel() }
        }
    }
    
    override fun observeProtectedAppsOnly(): Flow<List<ProtectedApp>> {
        return protectedAppDao.observeProtectedAppsOnly().map { list ->
            list.map { it.toDomainModel() }
        }
    }

    override suspend fun updateProtectedApp(app: ProtectedApp) {
        protectedAppDao.insertApp(app.toEntity()) // Uses REPLACE conflict strategy
    }

    // --- Preferences ---
    override val protectionMode: Flow<String> = preferences.protectionMode
    override suspend fun setProtectionMode(mode: String) = preferences.setProtectionMode(mode)

    override val autoProtectionEnabled: Flow<Boolean> = preferences.autoProtectionEnabled
    override suspend fun setAutoProtection(enabled: Boolean) = preferences.setAutoProtection(enabled)

    override val motionDetectionEnabled: Flow<Boolean> = preferences.motionDetectionEnabled
    override suspend fun setMotionDetection(enabled: Boolean) = preferences.setMotionDetection(enabled)

    override val notificationAlertsEnabled: Flow<Boolean> = preferences.notificationAlertsEnabled
    override suspend fun setNotificationAlerts(enabled: Boolean) = preferences.setNotificationAlerts(enabled)

    override val notifiesTries: Flow<Boolean> = preferences.notifiesTries
    override suspend fun setNotifiesTries(on: Boolean) = preferences.setNotifiesTries(on)

    override val notifiesProtection: Flow<Boolean> = preferences.notifiesProtection
    override suspend fun setNotifiesProtection(on: Boolean) = preferences.setNotifiesProtection(on)
    override val notifiesNewApps: Flow<Boolean> = preferences.notifiesNewApps
    override suspend fun setNotifiesNewApps(on: Boolean) = preferences.setNotifiesNewApps(on)

    override val protectedAt: Flow<Long> = preferences.protectedAt
    override suspend fun setProtectedAt(time: Long) = preferences.setProtectedAt(time)

    override val photoAfter: Flow<Int> = preferences.photoAfter
    override suspend fun setPhotoAfter(tries: Int) = preferences.setPhotoAfter(tries)
    override val relockDelay: Flow<RelockDelay> = preferences.relockDelay
    override suspend fun setRelockDelay(delay: RelockDelay) = preferences.setRelockDelay(delay)

    override val keepActivityDays: Flow<Int> = preferences.keepActivityDays
    override suspend fun setKeepActivityDays(days: Int) = preferences.setKeepActivityDays(days)

    override val welcomeSeen: Flow<Boolean> = preferences.welcomeSeen
    override suspend fun setWelcomeSeen(seen: Boolean) = preferences.setWelcomeSeen(seen)

    override val activitySeenAt: Flow<Long> = preferences.activitySeenAt
    override suspend fun setActivitySeenAt(time: Long) = preferences.setActivitySeenAt(time)

    override val theme: Flow<String> = preferences.theme
    override suspend fun setTheme(theme: String) = preferences.setTheme(theme)

    override val animationsEnabled: Flow<Boolean> = preferences.animationsEnabled
    override suspend fun setAnimations(enabled: Boolean) = preferences.setAnimations(enabled)

    override val cameraEvidenceEnabled: Flow<Boolean> = preferences.cameraEvidenceEnabled
    override suspend fun setCameraEvidence(enabled: Boolean) = preferences.setCameraEvidence(enabled)

    override val audioEvidenceEnabled: Flow<Boolean> = preferences.audioEvidenceEnabled
    override suspend fun setAudioEvidence(enabled: Boolean) = preferences.setAudioEvidence(enabled)

    private companion object {
        const val REPEAT_MILLIS = 60 * 60 * 1000L
        const val MAX_PROBLEMS = 50
    }
}
