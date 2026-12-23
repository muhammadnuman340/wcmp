package com.numan.wcmp.feature.activity

import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.domain.protection.GapCause
import com.numan.wcmp.domain.protection.PhoneLockLog
import com.numan.wcmp.domain.protection.ProtectionLog
import com.numan.wcmp.domain.protection.tries
import com.numan.wcmp.domain.protection.unlockedAfter
import com.numan.wcmp.feature.vault.model.VaultEvidence
import com.numan.wcmp.feature.vault.model.VaultEvidenceType
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** A time that locked apps were not being locked. */
data class ProtectionGap(
    /** Null when a newer version of WCMP wrote it down. */
    val cause: GapCause?,
    /** Null while it is still going on. */
    val endedAt: Long?
)

/** Wrong tries at the phone's own lock, shortly after each other. */
data class PhoneLockTries(
    val count: Int,
    val lastTry: Long,
    /** When the phone was unlocked after them. Null when WCMP didn't hear about that. */
    val unlockedAt: Long?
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
    val gap: ProtectionGap? = null,
    /** Only for [Kind.PHONE_LOCK]. */
    val phoneLock: PhoneLockTries? = null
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
        NOT_PROTECTED,

        /** A wrong PIN, pattern or password on the phone's own lock. */
        PHONE_LOCK
    }

    /** True for the ones worth looking at: someone did not get in. */
    val isSuspicious: Boolean get() = kind == Kind.FAILED || kind == Kind.LEFT || kind == Kind.PHONE_LOCK
}

private val kindByEventType = mapOf(
    "AUTHENTICATION_FAILED" to Attempt.Kind.FAILED,
    "AUTHENTICATION_CANCELLED" to Attempt.Kind.LEFT,
    "AUTHENTICATION_SUCCESS" to Attempt.Kind.UNLOCKED,
    "AUTHENTICATION_ERROR" to Attempt.Kind.NOT_CHECKED,
    ProtectionLog.EVENT_TYPE to Attempt.Kind.NOT_PROTECTED,
    PhoneLockLog.EVENT_TYPE to Attempt.Kind.PHONE_LOCK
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

private const val DAYS_IN_WEEK = 7L

/** With fewer earlier weeks than this, nobody knows what is usual. */
private const val FEWEST_WEEKS = 2L
private const val MOST_WEEKS = 4L

/** One or two are too few to speak of. */
private const val UNUSUAL_FROM = 3

/**
 * How many failed tries an earlier week had, when the last seven days have clearly more. Null when they
 * don't, or when the log doesn't go back far enough to say.
 */
fun List<Attempt>.usualWhenUnusual(today: LocalDate = LocalDate.now()): Int? {
    val firstDay = minOfOrNull { it.time }?.let(::dayOf) ?: return null
    val weekStart = today.minusDays(DAYS_IN_WEEK - 1)
    val weeks = (ChronoUnit.DAYS.between(firstDay, weekStart) / DAYS_IN_WEEK).coerceAtMost(MOST_WEEKS)
    if (weeks < FEWEST_WEEKS) return null

    val days = filter { it.isSuspicious }.map { it.day() }
    val now = days.count { it >= weekStart }
    val usual = days.count { it < weekStart && it >= weekStart.minusDays(weeks * DAYS_IN_WEEK) }.toDouble() / weeks
    return if (now >= UNUSUAL_FROM && now >= usual * 2) usual.roundToInt() else null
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
            ),
            phoneLock = if (kind != Attempt.Kind.PHONE_LOCK) null else PhoneLockTries(
                count = event.tries,
                lastTry = event.timestamp + event.duration,
                unlockedAt = event.unlockedAfter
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
