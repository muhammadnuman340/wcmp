package com.numan.wcmp.feature.activity

import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.feature.vault.model.VaultEvidence
import com.numan.wcmp.feature.vault.model.VaultEvidenceType

/** One time somebody tried to open a locked app. */
data class Attempt(
    val id: String,
    val kind: Kind,
    val packageName: String?,
    /** Null when the app is not known any more. */
    val appName: String?,
    val time: Long,
    val photoId: String?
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
        TEST_PHOTO
    }

    /** True for the ones worth looking at: someone did not get in. */
    val isSuspicious: Boolean get() = kind == Kind.FAILED || kind == Kind.LEFT
}

private val kindByEventType = mapOf(
    "AUTHENTICATION_FAILED" to Attempt.Kind.FAILED,
    "AUTHENTICATION_CANCELLED" to Attempt.Kind.LEFT,
    "AUTHENTICATION_SUCCESS" to Attempt.Kind.UNLOCKED,
    "AUTHENTICATION_ERROR" to Attempt.Kind.NOT_CHECKED
)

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
            photoId = photoByEvent[event.id]?.id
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
