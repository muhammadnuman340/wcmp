package com.numan.wcmp.data.local.database.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** One stretch of time in which the owner had "Watch my phone" on. */
@Entity(tableName = "watches")
data class WatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    /** Null while it is still running. */
    val endedAt: Long? = null
)

@Entity(
    tableName = "watch_moments",
    foreignKeys = [
        ForeignKey(
            entity = WatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["watchId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("watchId")]
)
data class WatchMomentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val watchId: Long,
    /** Name of a [com.numan.wcmp.domain.watch.WatchMoment.Kind]. */
    val kind: String,
    val packageName: String? = null,
    val appName: String? = null,
    val startedAt: Long,
    /** Null for an unlock, and for an app whose end was missed because the phone restarted. */
    val endedAt: Long? = null
)

data class WatchWithMoments(
    @Embedded val watch: WatchEntity,
    @Relation(parentColumn = "id", entityColumn = "watchId") val moments: List<WatchMomentEntity>
)
