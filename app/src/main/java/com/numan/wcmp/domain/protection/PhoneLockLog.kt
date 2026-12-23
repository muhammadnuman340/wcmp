package com.numan.wcmp.domain.protection

import com.numan.wcmp.data.local.database.dao.SecurityEventDao
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.domain.evidence.EvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidenceCaptureRequest
import com.numan.wcmp.domain.evidence.EvidenceTrigger
import com.numan.wcmp.domain.evidence.EvidenceType
import com.numan.wcmp.domain.evidence.PhotoProblem
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Writes down wrong PINs, patterns and passwords on the phone's own lock. Several in a row are one entry
 * that says how many there were.
 *
 * A single slip followed by the right PIN is most likely the owner, so that isn't kept.
 */
class PhoneLockLog(
    private val events: SecurityEventDao,
    private val evidence: EvidenceCaptureCoordinator,
    /** At which wrong try in a row a photo is taken. */
    private val photoAfter: suspend () -> Int,
    /** Null when a photo can be taken, or else why not. */
    private val whyNoPhoto: suspend () -> PhotoProblem?,
    /** Opens the screen that calls [takePhoto] for this entry. */
    private val openPhotoScreen: (eventId: String) -> Unit,
    /** Called once there is a photo or a reason for none. */
    private val onFailedTry: suspend () -> Unit,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val mutex = Mutex()

    suspend fun onWrongTry() = mutex.withLock {
        val time = now()
        val open = events.openPhoneLockTries()
        if (open == null || time - open.lastTry !in 0..SERIES_MILLIS) {
            if (open != null) events.endPhoneLockTries(open.id, null)
            val entry = newEntry(time)
            events.insertEvent(entry)
            if (photoAfter() == 1) addPhoto(entry.id)
            return@withLock
        }
        val tries = open.tries + 1
        events.setPhoneLockTries(open.id, tries.toString(), time - open.timestamp)
        if (tries == photoAfter()) addPhoto(open.id)
    }

    /** The phone was unlocked, in whatever way. Safe to call more than once for the same time. */
    suspend fun onUnlocked() = mutex.withLock {
        val open = events.openPhoneLockTries() ?: return@withLock
        val time = now()
        when {
            // Unless the owner wants a photo of each one
            open.tries == 1 && open.photoProblem == null && open.evidenceCount == 0 &&
                time - open.timestamp in 0..SLIP_MILLIS -> events.deleteEvent(open.id)
            // Someone turned the clock back, so the time says nothing
            time < open.lastTry -> events.endPhoneLockTries(open.id, null)
            else -> events.endPhoneLockTries(open.id, time.toString())
        }
    }

    private suspend fun addPhoto(eventId: String) {
        val problem = whyNoPhoto()
        events.setPhotoResult(eventId, 0, (problem ?: PhotoProblem.PENDING).name)
        if (problem != null) return onFailedTry()
        scope.launch {
            // Android can refuse to open it, and says nothing
            delay(SCREEN_OPENS_MILLIS)
            if (eventId in started) return@launch
            events.setPhotoResult(eventId, 0, PhotoProblem.NO_SCREEN.name)
            onFailedTry()
        }
        openPhotoScreen(eventId)
    }

    /** Entries whose photo screen has opened. */
    private val started: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** For the screen that is showing. It has to stay until this finishes. */
    fun takePhoto(eventId: String): Job {
        started += eventId
        return scope.launch {
            val result = evidence.requestCapture(
                EvidenceCaptureRequest(
                    trigger = EvidenceTrigger.AUTHENTICATION_FAILED,
                    preferredType = EvidenceType.FRONT_CAMERA_PHOTO,
                    relatedEventId = eventId
                )
            )
            val problem = result.photoProblem()
            events.setPhotoResult(eventId, if (problem == null) 1 else 0, problem?.name)
            onFailedTry()
        }
    }

    private fun newEntry(time: Long) = SecurityEventEntity(
        id = UUID.randomUUID().toString(),
        type = EVENT_TYPE,
        severity = "HIGH",
        title = "Wrong try at the phone's lock",
        description = "",
        trigger = "Phone lock",
        timestamp = time,
        evidenceCount = 0,
        duration = 0,
        status = STATUS_OPEN,
        metadata = "1"
    )

    companion object {
        const val EVENT_TYPE = "PHONE_LOCK_FAILED"
        const val STATUS_OPEN = "OPEN"

        /** Tries further apart than this belong to another time. */
        private const val SERIES_MILLIS = 10 * 60_000L
        private const val SLIP_MILLIS = 60_000L
        private const val SCREEN_OPENS_MILLIS = 8_000L

        private val SecurityEventEntity.lastTry: Long get() = timestamp + duration
    }
}

/** How many wrong tries at the phone's lock this entry stands for. */
val SecurityEventEntity.tries: Int get() = metadata?.toIntOrNull() ?: 1

/** When the phone was unlocked after them, or null when WCMP didn't hear about that. */
val SecurityEventEntity.unlockedAfter: Long? get() = status?.toLongOrNull()
