package com.numan.wcmp.data.local.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.numan.wcmp.data.local.database.entity.WatchEntity
import com.numan.wcmp.data.local.database.entity.WatchMomentEntity
import com.numan.wcmp.data.local.database.entity.WatchWithMoments
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchDao {

    @Transaction
    @Query("SELECT * FROM watches ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<WatchWithMoments>>

    @Query("SELECT id FROM watches WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    suspend fun runningId(): Long?

    @Insert
    suspend fun insert(watch: WatchEntity): Long

    @Insert
    suspend fun insert(moment: WatchMomentEntity): Long

    @Query("UPDATE watch_moments SET endedAt = :time WHERE id = :momentId")
    suspend fun endMoment(momentId: Long, time: Long): Int

    @Query("UPDATE watches SET endedAt = :time WHERE endedAt IS NULL")
    suspend fun endWatches(time: Long): Int

    @Query("DELETE FROM watches WHERE id = :id")
    suspend fun delete(id: Long): Int

    @Query("DELETE FROM watches WHERE endedAt IS NOT NULL AND endedAt < :time")
    suspend fun deleteEndedBefore(time: Long): Int

    @Query("DELETE FROM watches")
    suspend fun deleteAll(): Int
}
