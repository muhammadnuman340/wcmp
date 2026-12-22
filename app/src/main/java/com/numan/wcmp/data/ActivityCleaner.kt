package com.numan.wcmp.data

import com.numan.wcmp.data.local.database.dao.WatchDao
import com.numan.wcmp.data.repository.SecurityRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/** Deletes activity older than the owner wants to keep it. */
class ActivityCleaner(
    private val security: SecurityRepository,
    private val deletePhoto: suspend (photoId: String) -> Unit,
    private val watches: WatchDao,
    private val now: () -> Long = System::currentTimeMillis
) {
    suspend fun clean() {
        val days = security.keepActivityDays.first()
        if (days <= 0) return
        val oldest = now() - TimeUnit.DAYS.toMillis(days.toLong())

        security.observeVaultEvidence().first()
            // A photo without a readable date is kept, not guessed at
            .filter { photo -> photo.timestamp.toLongOrNull()?.let { it < oldest } == true }
            .forEach { deletePhoto(it.id) }
        security.deleteSecurityEventsBefore(oldest)
        watches.deleteEndedBefore(oldest)
    }
}
