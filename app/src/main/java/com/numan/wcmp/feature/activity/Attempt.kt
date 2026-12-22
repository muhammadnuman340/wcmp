package com.numan.wcmp.feature.activity

import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.domain.protection.GapCause
import com.numan.wcmp.domain.protection.ProtectionLog
import com.numan.wcmp.feature.vault.model.VaultEvidence
import com.numan.wcmp.feature.vault.model.VaultEvidenceType
import java.time.LocalDate

/** A time that locked apps were not being locked. */
data class ProtectionGap(
    /** Null when a newer version of WCMP wrote it down. */
    val cause: GapCause?,
    /** Null while it is still going on. */
    val endedAt: Long?
)

/** One time somebody tried to open a locked app, or that apps were not locked at all. */
data class Attempt(
    val id: String,
    val kind: Kind,
    val packageName: String?,
    /** Null when the app is not known any more. */
    val appName: String?,
    val time: Long,
    val photoId: String?,
    /** Why there is no photo. Null when there is one, or when WCMP doesn't know. */
    val photoProblem: PhotoProblem? = null,
    /** Only for [Kind.NOT_PROTECTED]. */
    val gap: ProtectionGap? = null
) {
    enum class Kind {
        /** The fingerprint, face or PIN did not match. */
        FAILED,

        /** They saw the lock screen and went back. */
        LEFT,
        UNLOCKED,

        /** The phone could not check who it was. */
        NOT_CHECKED,

        /** A photo the owner took from Settings. */
        TEST_PHOTO,

        /** Apps opened without a check for a while. */
        NOT_PROTECTED
    }

    /** True for the ones worth looking at: someone did not get in. */
    val isSuspicious: Boolean get() = kind == Kind.FAILED || kind == Kind.LEFT
}

private val kindByEventType = mapOf(
    "AUTHENTICATION_FAILED" to Attempt.Kind.FAILED,
    "AUTHENTICATION_CANCELLED" to Attempt.Kind.LEFT,
    "AUTHENTICATION_SUCCESS" to Attempt.Kind.UNLOCKED,
    "AUTHENTICATION_ERROR" to Attempt.Kind.NOT_CHECKED,
    ProtectionLog.EVENT_TYPE to Attempt.Kind.NOT_PROTECTED
)

/** How many people did not get in after [seenAt], when the owner last looked. */
fun List<Attempt>.countNew(seenAt: Long): Int = count { it.isSuspicious && it.time > seenAt }

data class DayTries(val day: LocalDate, val count: Int)

/** Failed tries on each of the last seven days, oldest first. */
fun List<Attempt>.lastSevenDays(today: LocalDate = LocalDate.now()): List<DayTries> {
    val countByDay = filter { it.isSuspicious }.groupingBy { it.day() }.eachCount()
    return (6L downTo 0L).map { daysAgo ->
        val day = today.minusDays(daysAgo)
        DayTries(day, countByDay[day] ?: 0)
    }
}

/** Joins the activity log with its photos, newest first. */
fun buildAttempts(
    events: List<SecurityEventEntity>,
    photos: List<VaultEvidence>,
    appNames: Map<String, String> = emptyMap()
): List<Attempt> {
    val photoByEvent = photos
        .filter { it.type == VaultEvidenceType.PHOTO }
        .associateBy { it.relatedEvent }
    val eventIds = events.mapTo(HashSet()) { it.id }

    val fromEvents = events.mapNotNull { event ->
        val kind = kindByEventType[event.type] ?: return@mapNotNull null
        Attempt(
            id = event.id,
            kind = kind,
            packageName = event.packageName,
            appName = event.applicationLabel ?: event.packageName?.let { appNames[it] },
            time = event.timestamp,
            photoId = photoByEvent[event.id]?.id,
            photoProblem = PhotoProblem.entries.find { it.name == event.photoProblem },
            gap = if (kind != Attempt.Kind.NOT_PROTECTED) null else ProtectionGap(
                cause = GapCause.entries.find { it.name == event.trigger },
                endedAt = if (event.status == ProtectionLog.STATUS_OPEN) null else event.timestamp + event.duration
            )
        )
    }
    // Test photos have no event. Neither does a photo saved just before the app was killed,
    // and that one must still be possible to see and delete.
    val photosAlone = photos
        .filter { it.type == VaultEvidenceType.PHOTO && it.relatedEvent !in eventIds }
        .map { photo ->
            Attempt(
                id = photo.id,
                kind = if (photo.relatedEvent.startsWith("MANUAL")) Attempt.Kind.TEST_PHOTO
                else Attempt.Kind.FAILED,
                packageName = null,
                appName = null,
                time = photo.timestamp.toLongOrNull() ?: 0L,
                photoId = photo.id
            )
        }
    return (fromEvents + photosAlone).sortedByDescending { it.time }
}
