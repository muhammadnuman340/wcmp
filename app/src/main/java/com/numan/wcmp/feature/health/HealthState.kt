package com.numan.wcmp.feature.health

import com.numan.wcmp.core.health.PhoneReadings
import com.numan.wcmp.core.health.PhotoCheck
import com.numan.wcmp.core.health.SpecialApp
import com.numan.wcmp.feature.activity.Attempt
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What the health check looks at, in the order it is shown. */
enum class HealthTopic(val section: HealthSection) {
    ADVANCED_PROTECTION(HealthSection.LOCKING),
    SCREEN_LOCK(HealthSection.LOCKING),
    ACCESS(HealthSection.LOCKING),
    APP_LOCK(HealthSection.LOCKING),
    LOCKED_APPS(HealthSection.LOCKING),
    SETTINGS_APP(HealthSection.LOCKING),
    BACKGROUND(HealthSection.LOCKING),
    GAPS(HealthSection.LOCKING),
    CAMERA(HealthSection.RECORDS),
    SAVED_PHOTOS(HealthSection.RECORDS),
    NOTIFICATIONS(HealthSection.RECORDS),
    USB_DEBUGGING(HealthSection.PHONE),
    SECURITY_UPDATE(HealthSection.PHONE),
    SCREEN_READERS(HealthSection.OTHER_APPS),
    NOTIFICATION_READERS(HealthSection.OTHER_APPS),
    ADMINS(HealthSection.OTHER_APPS)
}

enum class HealthSection { LOCKING, RECORDS, PHONE, OTHER_APPS }

enum class HealthLevel {
    GOOD,

    /** Worth a look: something the owner most likely wants to change. */
    LOOK,

    /** A fact that only the owner can judge. */
    FACT
}

data class HealthState(
    val phone: PhoneReadings,
    /** Whether Android is running WCMP's access right now. */
    val isAccessRunning: Boolean = true,
    val isAppLockOn: Boolean = true,
    /** The owner paused locking, so App Lock is on without doing anything. */
    val isPaused: Boolean = false,
    /** Package names of the locked apps. */
    val lockedApps: Set<String> = emptySet(),
    val takesPhotos: Boolean = true,
    val wantsNotifications: Boolean = false,
    /** Times that apps were not being locked, newest first, in the last [gapDays] days. */
    val gaps: List<Attempt> = emptyList(),
    val gapDays: Int = GAP_DAYS,
    /** Every entry that has a photo, newest first. */
    val photos: List<Attempt> = emptyList(),
    val photoCheck: PhotoCheck = PhotoCheck.NotDone,
    val today: LocalDate = LocalDate.now()
) {
    /** The entries whose photo did not open, unless they were deleted since. */
    val brokenPhotos: List<Attempt>
        get() = (photoCheck as? PhotoCheck.Done)?.let { check -> photos.filter { it.photoId in check.faults } }.orEmpty()

    /** Whether the check covers every photo there is now. One can be added while this screen is open. */
    val hasCheckedAllPhotos: Boolean
        get() = (photoCheck as? PhotoCheck.Done)?.let { check -> photos.all { it.photoId in check.checked } } == true

    val isSettingsLocked: Boolean get() = phone.settingsPackage in lockedApps

    /** Null for what there is nothing to say about. */
    fun levelOf(topic: HealthTopic): HealthLevel? = when (topic) {
        // Without it there is nothing in the way, and nothing to say
        HealthTopic.ADVANCED_PROTECTION -> when {
            phone.hasAdvancedProtection != true -> null
            phone.androidVersion >= BLOCKS_ACCESS_SINCE -> HealthLevel.LOOK
            else -> HealthLevel.FACT
        }
        HealthTopic.SCREEN_LOCK -> goodIf(phone.hasScreenLock)
        HealthTopic.ACCESS -> goodIf(isAccessRunning)
        HealthTopic.APP_LOCK -> goodIf(isAppLockOn && !isPaused)
        HealthTopic.LOCKED_APPS -> goodIf(lockedApps.isNotEmpty())
        // With nothing locked, that comes first
        HealthTopic.SETTINGS_APP -> if (lockedApps.isEmpty()) null else goodIf(isSettingsLocked)
        HealthTopic.BACKGROUND -> phone.isBackgroundRestricted?.let { goodIf(!it) }
        HealthTopic.GAPS -> if (gaps.isEmpty()) HealthLevel.GOOD else HealthLevel.FACT
        HealthTopic.CAMERA -> if (takesPhotos) goodIf(phone.canUseCamera) else HealthLevel.FACT
        HealthTopic.SAVED_PHOTOS -> when {
            photos.isEmpty() -> null
            brokenPhotos.isNotEmpty() -> HealthLevel.LOOK
            hasCheckedAllPhotos -> HealthLevel.GOOD
            else -> HealthLevel.FACT
        }
        HealthTopic.NOTIFICATIONS -> if (wantsNotifications) goodIf(phone.canNotify) else HealthLevel.FACT
        HealthTopic.USB_DEBUGGING -> phone.hasUsbDebugging?.let { goodIf(!it) }
        HealthTopic.SECURITY_UPDATE -> phone.securityUpdate?.let {
            goodIf(ChronoUnit.MONTHS.between(it, today) < OLD_UPDATE_MONTHS)
        }
        HealthTopic.SCREEN_READERS -> noneIsGood(phone.screenReaders)
        HealthTopic.NOTIFICATION_READERS -> noneIsGood(phone.notificationReaders)
        HealthTopic.ADMINS -> noneIsGood(phone.admins)
    }

    fun toLookAt(): List<HealthTopic> = HealthTopic.entries.filter { levelOf(it) == HealthLevel.LOOK }

    /** The rest of a section. What needs a look is shown above all of them instead. */
    fun others(section: HealthSection): List<HealthTopic> = HealthTopic.entries.filter {
        it.section == section && levelOf(it).let { level -> level != null && level != HealthLevel.LOOK }
    }

    private fun goodIf(isGood: Boolean) = if (isGood) HealthLevel.GOOD else HealthLevel.LOOK

    /** A list that the phone doesn't give is not an empty one. */
    private fun noneIsGood(apps: List<SpecialApp>?) =
        if (apps?.isEmpty() == true) HealthLevel.GOOD else HealthLevel.FACT

    companion object {
        const val GAP_DAYS = 30

        /** Phones that still get security fixes get them every month or every three months. */
        const val OLD_UPDATE_MONTHS = 6L

        /** From Android 17, Advanced Protection only leaves Accessibility access to tools for disabled people. */
        const val BLOCKS_ACCESS_SINCE = 37
    }
}
