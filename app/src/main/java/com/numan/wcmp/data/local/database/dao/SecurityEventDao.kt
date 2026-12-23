package com.numan.wcmp.data.local.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SecurityEventDao {

    @Query("SELECT * FROM security_events ORDER BY timestamp DESC")
    fun observeAllEvents(): Flow<List<SecurityEventEntity>>

    @Query("SELECT * FROM security_events ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentEvents(limit: Int): Flow<List<SecurityEventEntity>>

    @Query("SELECT * FROM security_events WHERE id = :id")
    fun observeEventById(id: String): Flow<SecurityEventEntity?>

    @Query("SELECT * FROM security_events WHERE sessionId = :sessionId ORDER BY timestamp DESC")
    fun observeEventsBySessionId(sessionId: String): Flow<List<SecurityEventEntity>>

    @Query("SELECT * FROM security_events WHERE packageName = :packageName ORDER BY timestamp DESC")
    fun observeEventsByPackage(packageName: String): Flow<List<SecurityEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: SecurityEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvents(events: List<SecurityEventEntity>): List<Long>

    @Query("UPDATE security_events SET evidenceCount = :photoCount, photoProblem = :photoProblem WHERE id = :id")
    suspend fun setPhotoResult(id: String, photoCount: Int, photoProblem: String?): Int

    /** For tries whose photo was still being taken when WCMP was last stopped. */
    @Query("UPDATE security_events SET photoProblem = 'INTERRUPTED' WHERE photoProblem = 'PENDING' AND timestamp < :startedAt")
    suspend fun markInterruptedPhotos(startedAt: Long): Int

    @Query("SELECT COUNT(*) FROM security_events WHERE type IN ('AUTHENTICATION_FAILED', 'AUTHENTICATION_CANCELLED', 'PHONE_LOCK_FAILED') AND timestamp > :time")
    suspend fun countFailedTriesSince(time: Long): Int

    @Query("SELECT * FROM security_events WHERE type = 'PROTECTION_OFF' AND status = 'OPEN' ORDER BY timestamp DESC LIMIT 1")
    suspend fun openProtectionGap(): SecurityEventEntity?

    @Query("UPDATE security_events SET status = 'ENDED', duration = :duration WHERE id = :id")
    suspend fun endProtectionGap(id: String, duration: Long): Int

    /** The wrong tries at the phone's own lock that may still get more. */
    @Query("SELECT * FROM security_events WHERE type = 'PHONE_LOCK_FAILED' AND status = 'OPEN' ORDER BY timestamp DESC LIMIT 1")
    suspend fun openPhoneLockTries(): SecurityEventEntity?

    @Query("UPDATE security_events SET metadata = :tries, duration = :duration WHERE id = :id")
    suspend fun setPhoneLockTries(id: String, tries: String, duration: Long): Int

    /** @param unlockedAt when the phone was unlocked after them, or null when that isn't known. */
    @Query("UPDATE security_events SET status = :unlockedAt WHERE id = :id")
    suspend fun endPhoneLockTries(id: String, unlockedAt: String?): Int

    @Query("SELECT * FROM security_events WHERE type = 'PROBLEM' ORDER BY timestamp DESC")
    fun observeProblems(): Flow<List<SecurityEventEntity>>

    @Query("SELECT * FROM security_events WHERE type = 'PROBLEM' ORDER BY timestamp DESC LIMIT 1")
    suspend fun newestProblem(): SecurityEventEntity?

    @Query("DELETE FROM security_events WHERE type = 'PROBLEM' AND id NOT IN (SELECT id FROM security_events WHERE type = 'PROBLEM' ORDER BY timestamp DESC LIMIT :count)")
    suspend fun keepNewestProblems(count: Int): Int

    @Query("DELETE FROM security_events WHERE id = :id")
    suspend fun deleteEvent(id: String): Int

    @Query("DELETE FROM security_events WHERE timestamp < :time")
    suspend fun deleteEventsBefore(time: Long): Int

    @Query("DELETE FROM security_events")
    suspend fun deleteAllEvents(): Int
}
